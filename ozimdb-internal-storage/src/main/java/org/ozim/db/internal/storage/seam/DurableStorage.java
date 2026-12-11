package org.ozim.db.internal.storage.seam;

import java.io.IOException;
import java.nio.file.Path;

/**
 * The narrow durable-storage seam the storage engine performs every durable
 * operation through.
 *
 * <p>A successful write is not a durability barrier, and a successful atomic
 * move provides atomic visibility rather than power-loss durability. Callers
 * therefore force explicitly and synchronize the directory entry before
 * anything depends on the new name.</p>
 *
 * <p>Seven operations are durable operations. The eighth, {@link #read}, is
 * not: it changes no durable state, and its failure is a definitive
 * environmental failure. It exists on the seam so the strictly read-only
 * verification path (the mutation-log scan and the authoritative-pair load)
 * reports its read failures through the same injectable boundary instead of
 * reading artifacts outside it. An implementation that owns a dedicated
 * channel for an artifact must read that artifact through it, never through
 * a second descriptor.</p>
 */
public interface DurableStorage {

    /**
     * Writes content at an offset of an artifact, creating it when absent.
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
     * Atomically moves an artifact, replacing an existing target.
     *
     * <p>Whether a platform can atomically replace an existing target is
     * implementation-specific, so the creation capability probe verifies it
     * before any publication depends on it.</p>
     *
     * @param source the moved artifact
     * @param target the new artifact, replaced when present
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
     * <p>A seam implementation that owns no current state may legitimately
     * treat this as a no-op; the boundary still exists so the crash matrix can
     * inject a fault between the durable commit and its publication.</p>
     *
     * @param artifact the published artifact
     * @param sequence the published sequence
     * @throws IOException if the publication fails
     */
    void publishCommit(Path artifact, long sequence) throws IOException;

    /**
     * Releases an acquired lease.
     *
     * <p>A seam implementation that owns no lease may legitimately treat this as
     * a no-op; the directory-lease owner overrides it.</p>
     *
     * @param artifact the retained lease artifact
     * @throws IOException if the release fails
     */
    void releaseLock(Path artifact) throws IOException;

    /**
     * Reads the exact content of an artifact.
     *
     * <p>The read creates and changes nothing. A failure therefore proves no
     * effect: it is an environmental failure, never evidence that the
     * artifact is corrupt, and callers must not report it as one.</p>
     *
     * @param artifact the read artifact
     * @return the exact bytes of the artifact
     * @throws IOException if the read fails
     */
    byte[] read(Path artifact) throws IOException;
}
