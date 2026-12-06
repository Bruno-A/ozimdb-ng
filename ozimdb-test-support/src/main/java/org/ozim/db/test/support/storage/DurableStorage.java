package org.ozim.db.test.support.storage;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The narrow durable-storage seam that the fault driver decorates.
 *
 * <p>The seam exposes exactly the platform mechanics that the durability
 * contract constrains: an explicit file force, a directory synchronization, an
 * atomic move, a lease operation, and a publication step. It exposes no storage
 * layout, no record format, and no engine type.</p>
 *
 * <p>The production storage layer owns its own seam. The Durable Core
 * milestone wires that seam to this contract so that the deterministic driver
 * can decorate it without the public API ever exposing storage internals.</p>
 *
 * <p>This interface is not compatibility API. It is test infrastructure.</p>
 */
public interface DurableStorage {

    /**
     * Writes content at an offset of an artifact.
     *
     * @param artifact the affected artifact
     * @param content the bytes to write
     * @param offset the byte offset
     * @throws IOException if the write fails
     */
    void write(Path artifact, byte[] content, long offset) throws IOException;

    /**
     * Truncates an artifact to a length.
     *
     * @param artifact the affected artifact
     * @param length the retained length
     * @throws IOException if the truncation fails
     */
    void truncate(Path artifact, long length) throws IOException;

    /**
     * Forces an artifact to its durable state.
     *
     * @param artifact the affected artifact
     * @throws IOException if the force fails
     */
    void force(Path artifact) throws IOException;

    /**
     * Atomically moves an artifact.
     *
     * @param source the moved artifact
     * @param target the new artifact
     * @throws IOException if the move fails
     */
    void atomicMove(Path source, Path target) throws IOException;

    /**
     * Synchronizes a directory entry.
     *
     * @param directory the synchronized directory
     * @throws IOException if the synchronization fails
     */
    void syncDirectory(Path directory) throws IOException;

    /**
     * Publishes a committed transaction to the current state.
     *
     * @param artifact the published artifact
     * @param sequence the published sequence
     * @throws IOException if the publication fails
     */
    void publishCommit(Path artifact, long sequence) throws IOException;

    /**
     * Releases an acquired lease.
     *
     * @param artifact the retained lease artifact
     * @throws IOException if the release fails
     */
    void releaseLock(Path artifact) throws IOException;
}
