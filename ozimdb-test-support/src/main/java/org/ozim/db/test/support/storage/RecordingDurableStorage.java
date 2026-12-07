package org.ozim.db.test.support.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * A durable-storage seam that records the exact order of the operations it
 * receives and optionally delegates them to another seam.
 *
 * <p>The crash-test matrix asserts both the durable-operation ordering and the
 * recovered state, so the recorder keeps one ordered log rather than per-kind
 * counters. With a delegate the artifact really changes on disk; without one the
 * recorder is a pure fake.</p>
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
        RELEASE_LOCK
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
        return List.copyOf(operations);
    }

    /**
     * Returns the exact bytes of every write, in order.
     *
     * @return a defensive copy of the written content
     */
    public List<byte[]> writtenContent() {
        return writtenContent.stream().map(byte[]::clone).toList();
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
        operations.clear();
        writtenContent.clear();
    }

    @Override
    public void write(Path artifact, byte[] content, long offset) throws IOException {
        Objects.requireNonNull(content, "Content cannot be null");
        operations.add(new Operation(Kind.WRITE, artifact, offset, (long) content.length, null));
        writtenContent.add(content.clone());
        if (delegate != null) {
            delegate.write(artifact, content, offset);
        }
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        operations.add(new Operation(Kind.TRUNCATE, artifact, null, length, null));
        if (delegate != null) {
            delegate.truncate(artifact, length);
        }
    }

    @Override
    public void force(Path artifact) throws IOException {
        operations.add(new Operation(Kind.FORCE, artifact, null, null, null));
        if (delegate != null) {
            delegate.force(artifact);
        }
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        operations.add(new Operation(Kind.ATOMIC_MOVE, target, null, null, null));
        if (delegate != null) {
            delegate.atomicMove(source, target);
        }
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        operations.add(new Operation(Kind.SYNC_DIRECTORY, directory, null, null, null));
        if (delegate != null) {
            delegate.syncDirectory(directory);
        }
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        operations.add(new Operation(Kind.PUBLISH_COMMIT, artifact, null, null, sequence));
        if (delegate != null) {
            delegate.publishCommit(artifact, sequence);
        }
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        operations.add(new Operation(Kind.RELEASE_LOCK, artifact, null, null, null));
        if (delegate != null) {
            delegate.releaseLock(artifact);
        }
    }
}
