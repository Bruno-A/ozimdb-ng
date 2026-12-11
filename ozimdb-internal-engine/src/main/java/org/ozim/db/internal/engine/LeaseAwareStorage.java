package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.Path;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.NioDurableStorage;

/**
 * The durable-storage seam whose lease release is the real release.
 *
 * <p>The engine builds this seam once, so the parent-directory synchronization
 * before the lease is decorated and observable too, and attaches the acquired
 * lease afterwards. Every operation except the lease release delegates to the
 * plain local seam.</p>
 *
 * <p>The lock artifact is the exception: it is written, truncated, forced,
 * and read through the lease's own dedicated channel, because a POSIX
 * advisory lock is dropped when the process closes any other descriptor of
 * the same file. A second descriptor on the lock artifact would silently
 * release the lease while the database still believes it owns the
 * directory.</p>
 */
final class LeaseAwareStorage implements DurableStorage {

    private final DurableStorage delegate = new NioDurableStorage();
    private volatile DirectoryLease lease;

    void attach(DirectoryLease lease) {
        this.lease = lease;
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        DirectoryLease current = lease;
        if (current != null && current.owns(artifact)) {
            current.write(content, offset);
            return;
        }
        delegate.write(artifact, content, offset);
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        DirectoryLease current = lease;
        if (current != null && current.owns(artifact)) {
            current.truncate(length);
            return;
        }
        delegate.truncate(artifact, length);
    }

    @Override
    public void force(Path artifact) throws IOException {
        DirectoryLease current = lease;
        if (current != null && current.owns(artifact)) {
            current.force();
            return;
        }
        delegate.force(artifact);
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        delegate.atomicMove(source, target);
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        delegate.syncDirectory(directory);
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        delegate.publishCommit(artifact, sequence);
    }

    @Override
    public byte[] read(Path artifact) throws IOException {
        DirectoryLease current = lease;
        if (current != null && current.owns(artifact)) {
            return current.read();
        }
        return delegate.read(artifact);
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        DirectoryLease current = lease;
        if (current == null) {
            throw new IOException("The Directory Lease is not attached to the storage seam");
        }
        if (!current.release()) {
            throw new IOException(
                    "The Directory Lease release could not be proved complete: " + current.observations());
        }
    }
}
