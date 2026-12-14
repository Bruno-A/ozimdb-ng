package org.ozim.db.internal.engine;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.ozim.db.api.Database;
import org.ozim.db.api.Session;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.api.exception.TransactionException;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.publication.Manifest;
import org.ozim.db.internal.storage.seam.CheckpointControlInjection;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The database handle of the Durable Core tracer.
 *
 * <p>It owns the mutation log, the immutable committed state, and the single
 * serialized writer slot. A reader captures one committed state and never sees a
 * partial transaction; a writer stages its work privately and publishes the new
 * state only after the durable commit record.</p>
 */
final class EngineDatabase implements Database {

    enum State {
        OPEN,
        POISONED,
        FAILED,
        CLOSING,
        CLOSED
    }

    private final Path directory;
    private final UUID databaseUuid;
    private final DurableStorage storage;
    private final DirectoryLease lease;
    private final MutationLog log;
    private final IntegrityKeys integrityKeys;
    private final DurabilityProfile durabilityProfile;
    private final Duration writerTimeout;
    private final ReentrantLock lifecycleLock = new ReentrantLock();
    private final Semaphore writerGate = new Semaphore(1, true);
    private final AtomicInteger activeTransactions = new AtomicInteger();
    private final ReentrantLock closeLock = new ReentrantLock();
    private final CheckpointPublisher checkpoints;
    private final AttachmentRegistry attachments = new AttachmentRegistry();
    private final java.util.Map<org.ozim.db.api.index.TokenizerId, org.ozim.db.api.index.Tokenizer> tokenizers;

    private volatile DatabaseState state;
    private volatile State lifecycle = State.OPEN;
    private volatile Thread writerOwner;
    private volatile boolean poisoned;
    private volatile RuntimeException poisonCause;
    private volatile RuntimeException failureCause;
    private boolean failureCleanup;

    EngineDatabase(
            Path directory,
            UUID databaseUuid,
            DurableStorage storage,
            DirectoryLease lease,
            MutationLog log,
            DatabaseState state,
            IntegrityKeys integrityKeys,
            DurabilityProfile durabilityProfile,
            Duration writerTimeout,
            Manifest initialManifest,
            java.util.Map<org.ozim.db.api.index.TokenizerId, org.ozim.db.api.index.Tokenizer> tokenizers) {
        this.directory = directory;
        this.databaseUuid = databaseUuid;
        this.storage = storage;
        this.lease = lease;
        this.log = log;
        this.state = state;
        this.integrityKeys = integrityKeys;
        this.durabilityProfile = durabilityProfile;
        this.writerTimeout = writerTimeout;
        this.checkpoints = new CheckpointPublisher(this, initialManifest, CheckpointControlInjection.current());
        this.tokenizers = java.util.Map.copyOf(tokenizers);
    }

    @Override
    public Session session() {
        if (lifecycle == State.CLOSING || lifecycle == State.CLOSED) {
            throw EngineFailures.databaseClosed(directory, databaseUuid, lifecycle.name());
        }
        if (poisoned) {
            throw poisoned(null);
        }
        if (lifecycle == State.FAILED) {
            throw failed();
        }
        if (lifecycle != State.OPEN) {
            throw EngineFailures.databaseClosed(directory, databaseUuid, lifecycle.name());
        }
        return new EngineSession(this);
    }

    @Override
    public void close() {
        closeLock.lock();
        try {
            if (lifecycle == State.CLOSED) {
                return;
            }
            boolean failedHandle = failureCleanup || poisoned || lifecycle == State.FAILED;
            if (lifecycle != State.CLOSING) {
                lifecycleLock.lock();
                try {
                    if (lifecycle == State.CLOSED) {
                        return;
                    }
                    int active = activeTransactions.get();
                    if (active > 0) {
                        throw EngineFailures.activeTransactions(directory, databaseUuid, active, lifecycle.name());
                    }
                    failedHandle = failureCleanup || poisoned || lifecycle == State.FAILED;
                    failureCleanup = failedHandle;
                    lifecycle = State.CLOSING;
                } finally {
                    lifecycleLock.unlock();
                }
            }
            RuntimeException logFailure = null;
            checkpoints.close();
            try {
                if (failedHandle) {
                    log.closeAfterFailure();
                } else {
                    log.close();
                }
            } catch (RuntimeException exception) {
                logFailure = exception;
            }
            java.io.IOException releaseFailure = null;
            try {
                storage.releaseLock(lease.lockPath());
            } catch (java.io.IOException exception) {
                releaseFailure = exception;
            }
            if (!lease.isReleased()) {
                throw EngineFailures.closeFailed(
                        directory,
                        databaseUuid,
                        "The Directory Lease release could not be proved complete",
                        lease.observations(),
                        releaseFailure);
            }
            if (logFailure != null) {
                throw EngineFailures.closeFailed(
                        directory,
                        databaseUuid,
                        "The mutation log could not be released cleanly",
                        "log close reported " + logFailure.getMessage(),
                        logFailure);
            }
            lifecycle = State.CLOSED;
        } finally {
            closeLock.unlock();
        }
    }

    Path directory() {
        return directory;
    }

    UUID databaseUuid() {
        return databaseUuid;
    }

    DurabilityProfile durabilityProfile() {
        return durabilityProfile;
    }

    Duration writerTimeout() {
        return writerTimeout;
    }

    IntegrityKeys integrityKeys() {
        return integrityKeys;
    }

    AttachmentRegistry attachments() {
        return attachments;
    }

    java.util.Map<org.ozim.db.api.index.TokenizerId, org.ozim.db.api.index.Tokenizer> tokenizers() {
        return tokenizers;
    }

    MutationLog log() {
        return log;
    }

    DurableStorage storage() {
        return storage;
    }

    void afterCommit() {
        checkpoints.afterCommit();
    }

    DatabaseState state() {
        return state;
    }

    void publish(DatabaseState next) {
        state = next;
    }

    boolean isOpen() {
        return lifecycle == State.OPEN;
    }

    boolean isClosedOrClosing() {
        return lifecycle == State.CLOSING || lifecycle == State.CLOSED;
    }

    String stateName() {
        return lifecycle.name();
    }

    boolean tryAcquireWriter() throws InterruptedException {
        long millis = writerTimeout.toMillis();
        boolean acquired = millis <= 0
                ? writerGate.tryAcquire()
                : writerGate.tryAcquire(millis, TimeUnit.MILLISECONDS);
        if (acquired) {
            writerOwner = Thread.currentThread();
        }
        return acquired;
    }

    boolean writerIsOwnedByCurrentThread() {
        return writerOwner == Thread.currentThread();
    }

    void releaseWriter() {
        if (writerOwner != Thread.currentThread()) {
            throw new IllegalStateException(
                    "Only the thread holding the serialized writer position may release it");
        }
        writerOwner = null;
        writerGate.release();
    }

    boolean acquireTransactionSlot() {
        lifecycleLock.lock();
        try {
            if (poisoned) {
                throw poisoned(null);
            }
            if (lifecycle != State.OPEN) {
                return false;
            }
            activeTransactions.incrementAndGet();
            return true;
        } finally {
            lifecycleLock.unlock();
        }
    }

    void poison(RuntimeException cause) {
        lifecycleLock.lock();
        try {
            poisoned = true;
            if (poisonCause == null) {
                poisonCause = cause;
            }
            if (lifecycle == State.OPEN || lifecycle == State.FAILED) {
                lifecycle = State.POISONED;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    void fail(RuntimeException cause) {
        lifecycleLock.lock();
        try {
            if (lifecycle == State.OPEN) {
                failureCause = cause;
                lifecycle = State.FAILED;
            }
        } finally {
            lifecycleLock.unlock();
        }
    }

    void durableFailure(RuntimeException cause) {
        if (log.isPoisoned()) {
            poison(cause);
        } else {
            fail(cause);
        }
    }

    TransactionException poisoned(TransactionId transactionId) {
        return EngineFailures.transactionPoisoned(directory, databaseUuid, transactionId, stateName(), poisonCause);
    }

    RuntimeException failed() {
        RuntimeException cause = failureCause;
        if (cause == null) {
            return EngineFailures.databaseClosed(directory, databaseUuid, stateName());
        }
        return EngineFailures.failed(directory, databaseUuid, cause);
    }

    void requireDurableWork(TransactionId transactionId) {
        if (poisoned) {
            throw poisoned(transactionId);
        }
        if (lifecycle == State.FAILED) {
            throw failed();
        }
    }

    boolean isPoisoned() {
        return poisoned;
    }

    boolean isFailed() {
        return lifecycle == State.FAILED;
    }

    void transactionFinished() {
        activeTransactions.decrementAndGet();
    }
}
