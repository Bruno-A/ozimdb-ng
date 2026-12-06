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
     * One recorded operation.
     *
     * @param kind the operation name
     * @param artifact the addressed artifact
     * @param offset the write offset, or {@code null} when the operation has none
     * @param length the write or truncation length, or {@code null}
     * @param sequence the committed sequence of a publication, or {@code null}
     */
    public record Operation(String kind, Path artifact, Long offset, Long length, Long sequence) {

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
     * Returns the operation names in order.
     *
     * @return the immutable operation-name list
     */
    public List<String> kinds() {
        return operations.stream().map(Operation::kind).toList();
    }

    /**
     * Returns the operations of one kind.
     *
     * @param kind the operation name
     * @return the matching operations
     */
    public List<Operation> of(String kind) {
        return operations.stream().filter(operation -> operation.kind().equals(kind)).toList();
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
        operations.add(new Operation("write", artifact, offset, (long) content.length, null));
        writtenContent.add(content.clone());
        if (delegate != null) {
            delegate.write(artifact, content, offset);
        }
    }

    @Override
    public void truncate(Path artifact, long length) throws IOException {
        operations.add(new Operation("truncate", artifact, null, length, null));
        if (delegate != null) {
            delegate.truncate(artifact, length);
        }
    }

    @Override
    public void force(Path artifact) throws IOException {
        operations.add(new Operation("force", artifact, null, null, null));
        if (delegate != null) {
            delegate.force(artifact);
        }
    }

    @Override
    public void atomicMove(Path source, Path target) throws IOException {
        operations.add(new Operation("atomicMove", target, null, null, null));
        if (delegate != null) {
            delegate.atomicMove(source, target);
        }
    }

    @Override
    public void syncDirectory(Path directory) throws IOException {
        operations.add(new Operation("syncDirectory", directory, null, null, null));
        if (delegate != null) {
            delegate.syncDirectory(directory);
        }
    }

    @Override
    public void publishCommit(Path artifact, long sequence) throws IOException {
        operations.add(new Operation("publishCommit", artifact, null, null, sequence));
        if (delegate != null) {
            delegate.publishCommit(artifact, sequence);
        }
    }

    @Override
    public void releaseLock(Path artifact) throws IOException {
        operations.add(new Operation("releaseLock", artifact, null, null, null));
        if (delegate != null) {
            delegate.releaseLock(artifact);
        }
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
}
