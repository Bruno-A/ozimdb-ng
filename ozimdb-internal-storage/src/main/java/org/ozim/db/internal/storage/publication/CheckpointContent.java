package org.ozim.db.internal.storage.publication;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Deterministic greedy chunking of canonical checkpoint entries.
 *
 * <p>The chunking rule belongs to <em>Version 1 Storage Format Contract</em>:
 * blocks are greedily packed in canonical order while the complete block length
 * stays within {@code 0xFFFFFFFF}, an entry is never split, and a type with no
 * entries emits exactly one empty block.</p>
 */
public final class CheckpointContent {

    private static final long MAXIMUM_BLOCK_LENGTH = 0xFFFF_FFFFL;
    private static final int PAYLOAD_PREFIX_LENGTH = 8;

    private CheckpointContent() {
    }

    /**
     * Packs entries in their supplied canonical order.
     *
     * <p>A non-empty block payload is {@code PV1 || entryCount || entries}. An
     * empty type emits the contract's 12-byte empty block. Entries are never
     * split, and an entry whose sole block exceeds {@code 0xFFFFFFFF} fails
     * before a partial block is returned.</p>
     *
     * @param type the checkpoint block type
     * @param entries the complete encoded entries in canonical order
     * @return the ordered immutable block frames
     * @throws IllegalArgumentException when an entry is null
     * @throws PublicationException with {@code INVALID_FIELD} when one entry alone exceeds the block limit
     */
    public static List<CheckpointBlock.Frame> chunk(int type, List<byte[]> entries) {
        return chunk(type, entries, MAXIMUM_BLOCK_LENGTH);
    }

    /**
     * Packs entries against an explicit bound, allowing small deterministic
     * boundary vectors to exercise the same arithmetic as the version-1 limit.
     *
     * @param type the checkpoint block type
     * @param entries the complete encoded entries in canonical order
     * @param maximumBlockLength the maximum complete block length, 20..0xFFFFFFFF
     * @return the ordered immutable block frames
     * @throws IllegalArgumentException when the limit is outside its range or an entry is null
     * @throws PublicationException with {@code INVALID_FIELD} when one entry alone exceeds the block limit
     */
    public static List<CheckpointBlock.Frame> chunk(
            int type, List<byte[]> entries, long maximumBlockLength) {
        Objects.requireNonNull(entries, "Checkpoint entries cannot be null");
        if (maximumBlockLength < 20 || maximumBlockLength > MAXIMUM_BLOCK_LENGTH) {
            throw new IllegalArgumentException("A non-empty checkpoint block limit is in 20..4294967295");
        }
        if (entries.isEmpty()) {
            return List.of(CheckpointBlock.Frame.empty(type));
        }
        List<CheckpointBlock.Frame> frames = new ArrayList<>();
        List<byte[]> blockEntries = new ArrayList<>();
        long payloadLength = PAYLOAD_PREFIX_LENGTH;
        for (byte[] entry : entries) {
            Objects.requireNonNull(entry, "A checkpoint entry cannot be null");
            long singleBlockLength = (long) CheckpointBlock.MINIMUM_LENGTH + PAYLOAD_PREFIX_LENGTH + entry.length;
            if (singleBlockLength > maximumBlockLength) {
                throw new PublicationException(
                        PublicationFailure.INVALID_FIELD,
                        "A single checkpoint entry exceeds the maximum complete block length",
                        new PublicationDetail(
                                null, null, null, "<= " + maximumBlockLength, Long.toString(singleBlockLength)));
            }
            long candidateLength = CheckpointBlock.MINIMUM_LENGTH + payloadLength + entry.length;
            if (!blockEntries.isEmpty() && candidateLength > maximumBlockLength) {
                frames.add(frame(type, blockEntries));
                blockEntries = new ArrayList<>();
                payloadLength = PAYLOAD_PREFIX_LENGTH;
            }
            blockEntries.add(entry.clone());
            payloadLength += entry.length;
        }
        if (!blockEntries.isEmpty()) {
            frames.add(frame(type, blockEntries));
        }
        return List.copyOf(frames);
    }

    private static CheckpointBlock.Frame frame(int type, List<byte[]> entries) {
        ByteWriter payload = new ByteWriter(PAYLOAD_PREFIX_LENGTH)
                .u8(1)
                .u8(0)
                .u16(0)
                .u32(entries.size());
        for (byte[] entry : entries) {
            payload.raw(entry);
        }
        return new CheckpointBlock.Frame(type, 0, payload.toByteArray());
    }
}
