package org.ozim.db.test.support.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageOperationException;

/**
 * A durable-storage seam that records the exact order of the operations it
 * receives and optionally delegates them to another seam.
 *
 * <p>The crash-test matrix asserts both the durable-operation ordering and the
 * recovered state, so the recorder keeps one ordered log rather than per-kind
 * counters. With a delegate the artifact really changes on disk; without one the
 * recorder is a pure fake.</p>
 *
 * <p>Reads are the exception to the log: a read changes no durable state, so
 * it is never recorded as one of the ordered durable operations, although a
 * pause or an injected failure can still be armed on it.</p>
 *
 * <p>This class is not compatibility API. It is test infrastructure.</p>
 */
public final class RecordingDurableStorage implements DurableStorage {

    /**
     * The durable operations a seam can record.
     */
    public enum Kind {
        WRITE,
        TRUNCATE,
        FORCE,
        ATOMIC_MOVE,
        SYNC_DIRECTORY,
        PUBLISH_COMMIT,
        RELEASE_LOCK,

        /** A verification read. Injectable, but never recorded in the durable-operation log. */
        READ
    }

    /**
     * One recorded operation.
     *
     * @param kind the recorded operation
     * @param artifact the addressed artifact
     * @param offset the write offset, or {@code null} when the operation has none
     * @param length the write or truncation length, or {@code null}
     * @param sequence the committed sequence of a publication, or {@code null}
     */
    public record Operation(Kind kind, Path artifact, Long offset, Long length, Long sequence) {

        /**
         * Returns the artifact file name.
         *
         * @return the file name
         */
        public String artifactName() {
            return artifact == null || artifact.getFileName() == null
                    ? ""
                    : artifact.getFileName().toString();
        }
    }

    private final DurableStorage delegate;
    private final List<Operation> operations = new ArrayList<>();
    private final List<byte[]> writtenContent = new ArrayList<>();
    private final Object operationLock = new Object();
    private final Object pauseLock = new Object();
    private Pause requestedPause;
    private Pause activePause;
    private Kind failureKind;
    private String failureArtifactFragment;
    private int failuresRemaining;
    private boolean failureAfter;

    /**
     * Creates a recording seam that performs no filesystem operation.
     */
    public RecordingDurableStorage() {
        this(null);
    }

    /**
     * Creates a recording seam over a delegate.
     *
     * @param delegate the seam that performs the real operation, or {@code null}
     *     to record only
     */
    public RecordingDurableStorage(DurableStorage delegate) {
        this.delegate = delegate;
    }

    /**
     * Creates a recording seam that also performs the real filesystem operation.
     *
     * @param delegate the seam that performs the real operation
     * @return the recording seam
     */
    public static RecordingDurableStorage delegatingTo(DurableStorage delegate) {
        return new RecordingDurableStorage(Objects.requireNonNull(delegate, "Delegate cannot be null"));
    }

    /**
     * Returns the ordered operations since the last reset.
     *
     * @return the immutable operation log
     */
    public List<Operation> operations() {
        synchronized (operationLock) {
            return List.copyOf(operations);
        }
    }

    /**
     * Returns the exact bytes of every write, in order.
     *
     * @return a defensive copy of the written content
     */
    public List<byte[]> writtenContent() {
        synchronized (operationLock) {
            return writtenContent.stream().map(byte[]::clone).toList();
        }
    }

    /**
     * Returns the recorded operation kinds in order.
     *
     * @return the immutable kind list
     */
    public List<Kind> kinds() {
        return operations.stream().map(Operation::kind).toList();
    }

    /**
     * Returns the operations of one kind.
     *
     * @param kind the recorded operation
     * @return the matching operations
     */
    public List<Operation> of(Kind kind) {
        return operations.stream().filter(operation -> operation.kind() == kind).toList();
    }

    /**
     * Clears the recorded operations.
     */
    public void reset() {
        synchronized (operationLock) {
            operations.clear();
            writtenContent.clear();
        }
    }

    /** Pauses the next matching operation before its delegate runs. */
    public void pauseNext(Kind kind, String artifactFragment) {
        Objects.requireNonNull(kind, "A pause kind is required");
        Objects.requireNonNull(artifactFragment, "An artifact fragment is required");
        synchronized (pauseLock) {
            if (requestedPause != null || activePause != null && !activePause.released) {
                throw new IllegalStateException("A durable-operation pause is already armed");
            }
            requestedPause = new Pause(kind, artifactFragment);
            activePause = null;
        }
    }

    /** Waits until the armed operation has been reached. */
    public void awaitPaused() throws InterruptedException {
        synchronized (pauseLock) {
            while (activePause == null || !activePause.entered) {
                pauseLock.wait();
            }
        }
    }

    /** Releases the paused operation. */
    public void resumePaused() {
        synchronized (pauseLock) {
            if (activePause == null || !activePause.entered) {
                throw new IllegalStateException("No durable operation is paused");
            }
            activePause.released = true;
            pauseLock.notifyAll();
        }
    }

    /** Fails matching operations before their delegate, proving no durable effect. */
    public void failBeforeNext(Kind kind, String artifactFragment, int occurrences) {
        Objects.requireNonNull(kind, "A failure kind is required");
        Objects.requireNonNull(artifactFragment, "An artifact fragment is required");
        if (occurrences < 1) {
            throw new IllegalArgumentException("At least one failure is required");
        }
        synchronized (pauseLock) {
            if (failuresRemaining != 0) {
                throw new IllegalStateException("A durable-operation failure is already armed");
            }
            failureKind = kind;
            failureArtifactFragment = artifactFragment;
            failuresRemaining = occurrences;
            failureAfter = false;
        }
    }

    /** Fails matching operations after their delegate, making the effect ambiguous. */
    public void failAfterNext(Kind kind, String artifactFragment, int occurrences) {
        Objects.requireNonNull(kind, "A failure kind is required");
        Objects.requireNonNull(artifactFragment, "An artifact fragment is required");
        if (occurrences < 1) {
            throw new IllegalArgumentException("At least one failure is required");
        }
        synchronized (pauseLock) {
            if (failuresRemaining != 0) {
                throw new IllegalStateException("A durable-operation failure is already armed");
            }
            failureKind = kind;
            failureArtifactFragment = artifactFragment;
            failuresRemaining = occurrences;
            failureAfter = true;
        }
    }

    @Override
    public byte[] read(Path artifact) throws IOException {
        pauseIfNeeded(Kind.READ, artifact);
        byte[] content = delegate != null ? delegate.read(artifact) : new byte[0];
        afterIfNeeded(Kind.READ, artifact);
        return content;
    }

    private void record(Operation operation, byte[] content) {
        synchronized (operationLock) {
            operations.add(operation);
            if (content != null) {
                writtenContent.add(content.clone());
            }
        }
    }

    private void pauseIfNeeded(Kind kind, Path artifact) throws IOException {
        synchronized (pauseLock) {
            if (!failureAfter
                    && failuresRemaining > 0
                    && failureKind == kind
                    && artifact.toString().contains(failureArtifactFragment)) {
                failuresRemaining--;
                throw DurableStorageOperationException.knownNoEffect(
                        "Injected known pre-effect failure at " + kind + " " + artifact);
            }
            if (requestedPause == null
                    || requestedPause.kind != kind
                    || !artifact.toString().contains(requestedPause.artifactFragment)) {
                return;
            }
            activePause = requestedPause;
            requestedPause = null;
            activePause.entered = true;
            pauseLock.notifyAll();
            while (!activePause.released) {
                try {
                    pauseLock.wait();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted while paused at a durable operation", exception);
                }
            }
        }
    }

    private void afterIfNeeded(Kind kind, Path artifact) throws IOException {
        synchronized (pauseLock) {
            if (failureAfter
                    && failuresRemaining > 0
                    && failureKind == kind
                    && artifact.toString().contains(failureArtifactFragment)) {
                failuresRemaining--;
                throw new IOException("Injected ambiguous post-effect failure at " + kind + " " + artifact);
            }
        }
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        Objects.requireNonNull(content, "Content cannot be null");
        record(new Operation(Kind.WRITE, artifact, offset, (long) content.length, null), content);
        pauseIfNeeded(Kind.WRITE, artifact);
        if (delegate != null) {
            delegate.write(artifact, content, offset);
        }
        afterIfNeeded(Kind.WRITE, artifact);
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        record(new Operation(Kind.TRUNCATE, artifact, null, length, null), null);
        pauseIfNeeded(Kind.TRUNCATE, artifact);
        if (delegate != null) {
            delegate.truncate(artifact, length);
        }
        afterIfNeeded(Kind.TRUNCATE, artifact);
    }

    @Override
    public void force(Path artifact) throws IOException {
        record(new Operation(Kind.FORCE, artifact, null, null, null), null);
        pauseIfNeeded(Kind.FORCE, artifact);
        if (delegate != null) {
            delegate.force(artifact);
        }
        afterIfNeeded(Kind.FORCE, artifact);
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        record(new Operation(Kind.ATOMIC_MOVE, target, null, null, null), null);
        pauseIfNeeded(Kind.ATOMIC_MOVE, target);
        if (delegate != null) {
            delegate.atomicMove(source, target);
        }
        afterIfNeeded(Kind.ATOMIC_MOVE, target);
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        record(new Operation(Kind.SYNC_DIRECTORY, directory, null, null, null), null);
        pauseIfNeeded(Kind.SYNC_DIRECTORY, directory);
        if (delegate != null) {
            delegate.syncDirectory(directory);
        }
        afterIfNeeded(Kind.SYNC_DIRECTORY, directory);
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        record(new Operation(Kind.PUBLISH_COMMIT, artifact, null, null, sequence), null);
        pauseIfNeeded(Kind.PUBLISH_COMMIT, artifact);
        if (delegate != null) {
            delegate.publishCommit(artifact, sequence);
        }
        afterIfNeeded(Kind.PUBLISH_COMMIT, artifact);
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        record(new Operation(Kind.RELEASE_LOCK, artifact, null, null, null), null);
        pauseIfNeeded(Kind.RELEASE_LOCK, artifact);
        if (delegate != null) {
            delegate.releaseLock(artifact);
        }
        afterIfNeeded(Kind.RELEASE_LOCK, artifact);
    }

    private static final class Pause {

        private final Kind kind;
        private final String artifactFragment;
        private boolean entered;
        private boolean released;

        private Pause(Kind kind, String artifactFragment) {
            this.kind = kind;
            this.artifactFragment = artifactFragment;
        }
    }
}
