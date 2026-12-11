package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The Directory Lease: one in-process fair lock plus one dedicated OS file lock
 * over {@code LOCK}.
 *
 * <p>Lock-file existence and metadata are diagnostic only. The live OS lock is
 * the ownership signal. The fair lock is acquired first so a second owner inside
 * one JVM is normalized to the public busy outcome instead of an overlapping-lock
 * failure, and it is released last.</p>
 *
 * <p>The lease owns the seam instance the engine decorates: its
 * {@code releaseLock} operation performs the real unlock and channel close, so a
 * fault injected at that boundary models the operation that actually releases
 * the lease.</p>
 */
final class DirectoryLease {

    private static final long POLL_MILLIS = 1L;

    private final Path directory;
    private final Path key;
    private final Path lockPath;
    private final FairDirectoryLocks.Entry fairLock;
    private final FileChannel channel;
    private final FileLock fileLock;
    private boolean released;

    private DirectoryLease(
            Path directory,
            Path key,
            Path lockPath,
            FairDirectoryLocks.Entry fairLock,
            FileChannel channel,
            FileLock fileLock) {
        this.directory = directory;
        this.key = key;
        this.lockPath = lockPath;
        this.fairLock = fairLock;
        this.channel = channel;
        this.fileLock = fileLock;
    }

    /**
     * Acquires the fair lock and the live OS lease.
     *
     * @param directory the database directory
     * @param key the normalized path that keys the fair lock
     * @param timeout the combined lease timeout
     * @return the held lease
     * @throws org.ozim.db.api.exception.LifecycleException with {@code DATABASE_BUSY} on contention or timeout
     * @throws org.ozim.db.api.exception.DurabilityException with {@code IO_ERROR} when the channel cannot open
     */
    static DirectoryLease acquire(Path directory, Path key, Duration timeout) {
        FairDirectoryLocks.Entry entry = FairDirectoryLocks.retain(key);
        long timeoutNanos = saturatedNanos(timeout);
        boolean fairLocked;
        try {
            fairLocked = entry.permit().tryAcquire(timeoutNanos, TimeUnit.NANOSECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            FairDirectoryLocks.discard(key);
            throw EngineFailures.databaseBusy(
                    directory, "Interrupted while waiting for the in-process database lock", exception);
        }
        if (!fairLocked) {
            FairDirectoryLocks.discard(key);
            throw EngineFailures.databaseBusy(
                    directory, "Timed out waiting for the in-process database lock", null);
        }
        FileChannel channel = null;
        try {
            Path lockPath = directory.resolve(PublicationNames.LOCK);
            channel = FileChannel.open(
                    lockPath, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE);
            FileLock fileLock = acquireOsLock(channel, timeoutNanos, directory);
            return new DirectoryLease(directory, key, lockPath, entry, channel, fileLock);
        } catch (IOException exception) {
            closeQuietly(channel);
            entry.permit().release();
            FairDirectoryLocks.discard(key);
            throw EngineFailures.ioError(
                    org.ozim.db.api.config.DurabilityProfile.strictLocal(),
                    directory,
                    "The lock channel could not be opened",
                    exception);
        } catch (RuntimeException exception) {
            closeQuietly(channel);
            entry.permit().release();
            FairDirectoryLocks.discard(key);
            throw exception;
        }
    }

    Path lockPath() {
        return lockPath;
    }

    /**
     * Tells whether the given artifact is the lock artifact this lease owns.
     *
     * <p>The lock artifact is touched only through the dedicated lock channel,
     * because a POSIX advisory lock is dropped when the process closes any
     * other descriptor of the same file. A second descriptor would silently
     * release the lease while the database keeps using it.</p>
     *
     * @param artifact the addressed artifact
     * @return {@code true} when the artifact is the lock artifact
     */
    boolean owns(Path artifact) {
        if (artifact == null) {
            return false;
        }
        return lockPath.toAbsolutePath().normalize().equals(artifact.toAbsolutePath().normalize());
    }

    /**
     * Writes the lock metadata through the dedicated lock channel.
     *
     * @param content the bytes to write
     * @param offset the byte offset
     * @throws IOException when the write fails
     */
    void write(byte[] content, long offset) throws IOException {
        channel.position(offset);
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.wrap(content);
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
    }

    /**
     * Truncates the lock artifact through the dedicated lock channel.
     *
     * @param length the retained length
     * @throws IOException when the truncation fails
     */
    void truncate(long length) throws IOException {
        channel.truncate(length);
    }

    /**
     * Forces the lock artifact through the dedicated lock channel.
     *
     * @throws IOException when the force fails
     */
    void force() throws IOException {
        channel.force(true);
    }

    /**
     * Reads the lock artifact through the dedicated lock channel.
     *
     * <p>The read is positional, so it leaves the channel position the write
     * path owns untouched, and it never opens a second descriptor.</p>
     *
     * @return the exact lock metadata bytes
     * @throws IOException when the read fails
     */
    byte[] read() throws IOException {
        long size = channel.size();
        if (size > Integer.MAX_VALUE) {
            throw new IOException("The lock artifact exceeds the addressable range: " + size);
        }
        java.nio.ByteBuffer buffer = java.nio.ByteBuffer.allocate((int) size);
        long position = 0;
        while (buffer.hasRemaining()) {
            int read = channel.read(buffer, position);
            if (read < 0) {
                break;
            }
            position += read;
        }
        if (buffer.hasRemaining()) {
            throw new IOException(
                    "The lock artifact ended after " + position + " of " + size + " bytes");
        }
        return buffer.array();
    }

    boolean isReleased() {
        return released;
    }

    String observations() {
        return "channelOpen=" + channel.isOpen() + ",lockValid=" + fileLock.isValid();
    }

    synchronized boolean release() {
        if (released) {
            return true;
        }
        IOException failure = null;
        try {
            if (channel.isOpen() && fileLock.isValid()) {
                fileLock.release();
            }
        } catch (IOException exception) {
            failure = exception;
        }
        try {
            channel.close();
        } catch (IOException exception) {
            if (failure == null) {
                failure = exception;
            }
        }
        if (channel.isOpen() || fileLock.isValid()) {
            return false;
        }
        released = true;
        fairLock.permit().release();
        FairDirectoryLocks.discard(key);
        return true;
    }

    /**
     * Writes diagnostic lease metadata for a database being created.
     *
     * @param databaseUuid the fixed database identity
     * @param storage the durably decorated seam
     * @param profile the durability profile
     * @throws org.ozim.db.api.exception.DurabilityException when the metadata cannot be proved durable
     */
    void writeMetadata(
            UUID databaseUuid,
            DurableStorage storage,
            org.ozim.db.api.config.DurabilityProfile profile) {
        byte[] metadata = LockMetadata.encode(databaseUuid);
        try {
            storage.write(lockPath, metadata, 0L);
            storage.truncate(lockPath, metadata.length);
            storage.force(lockPath);
        } catch (IOException exception) {
            throw EngineFailures.ambiguous(
                    profile, lockPath, "The LOCK metadata could not be proved durable", exception);
        }
    }

    private static FileLock acquireOsLock(FileChannel channel, long timeoutNanos, Path directory)
            throws IOException {
        long start = System.nanoTime();
        while (true) {
            try {
                FileLock lock = channel.tryLock();
                if (lock != null) {
                    return lock;
                }
            } catch (OverlappingFileLockException exception) {
                // The same JVM already holds the lease through another channel.
            }
            if (System.nanoTime() - start >= timeoutNanos) {
                throw EngineFailures.databaseBusy(
                        directory, "Timed out waiting for the OS Directory Lease", null);
            }
            try {
                Thread.sleep(POLL_MILLIS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw EngineFailures.databaseBusy(
                        directory, "Interrupted while waiting for the OS Directory Lease", exception);
            }
        }
    }

    private static long saturatedNanos(Duration timeout) {
        try {
            return Math.max(timeout.toNanos(), 0L);
        } catch (ArithmeticException exception) {
            return Long.MAX_VALUE;
        }
    }

    private static void closeQuietly(FileChannel channel) {
        if (channel == null) {
            return;
        }
        try {
            channel.close();
        } catch (IOException ignored) {
            // The caller is already failing; a cleanup exception adds nothing.
        }
    }

}
