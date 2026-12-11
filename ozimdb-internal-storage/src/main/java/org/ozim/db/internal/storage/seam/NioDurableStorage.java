package org.ozim.db.internal.storage.seam;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/**
 * The default local-filesystem durable-storage seam.
 *
 * <p>Every operation is explicit and fails closed: when the filesystem cannot
 * perform a required barrier the call throws {@link IOException} rather than
 * returning after a weaker effect.</p>
 *
 * <p>{@link #publishCommit} and {@link #releaseLock} have no filesystem effect
 * at this layer. Publication is the engine's transition of Current State, and
 * lease release belongs to the Directory Lease; both are overridden by the
 * engine that owns them. They stay on the seam because the crash-test matrix
 * injects faults at those two boundaries.</p>
 */
public final class NioDurableStorage implements DurableStorage {

    /**
     * Creates the default seam.
     */
    public NioDurableStorage() {
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        Objects.requireNonNull(content, "Content cannot be null");
        if (offset < 0) {
            throw new IllegalArgumentException("A write offset cannot be negative");
        }
        try (FileChannel channel = FileChannel.open(
                artifact, StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
            channel.position(offset);
            ByteBuffer buffer = ByteBuffer.wrap(content);
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
        }
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        if (length < 0) {
            throw new IllegalArgumentException("A truncation length cannot be negative");
        }
        try (FileChannel channel = FileChannel.open(artifact, StandardOpenOption.WRITE)) {
            channel.truncate(length);
        }
    }

    @Override
    public void force(Path artifact) throws IOException {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        try (FileChannel channel = FileChannel.open(artifact, StandardOpenOption.WRITE)) {
            channel.force(true);
        }
    }

    /**
     * Atomically moves an artifact, replacing an existing target.
     *
     * @param source the moved artifact
     * @param target the new artifact, replaced when present
     * @throws IOException if the move fails
     */
    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        Objects.requireNonNull(source, "Source cannot be null");
        Objects.requireNonNull(target, "Target cannot be null");
        Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        Objects.requireNonNull(directory, "Directory cannot be null");
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        }
    }

    /**
     * Records the publication boundary without a filesystem effect.
     *
     * <p>The engine that owns Current State overrides this operation; at the
     * plain filesystem layer there is nothing to publish.</p>
     *
     * @param artifact the published artifact
     * @param sequence the published sequence, positive
     * @throws NullPointerException if {@code artifact} is null
     * @throws IllegalArgumentException if {@code sequence} is not positive
     */
    @Override
    public void publishCommit(Path artifact, long sequence) {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        if (sequence < 1) {
            throw new IllegalArgumentException("A published segment sequence is positive");
        }
    }

    /**
     * Records the lease-release boundary without a filesystem effect.
     *
     * <p>The Directory Lease owner overrides this operation; at the plain
     * filesystem layer there is no held lease to release.</p>
     *
     * @param artifact the retained lease artifact
     * @throws NullPointerException if {@code artifact} is null
     */
    @Override
    public void releaseLock(Path artifact) {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
    }

    @Override
    public byte[] read(Path artifact) throws IOException {
        Objects.requireNonNull(artifact, "Artifact cannot be null");
        return Files.readAllBytes(artifact);
    }
}