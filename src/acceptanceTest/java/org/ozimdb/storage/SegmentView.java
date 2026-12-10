package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A decoded view of one durable mutation segment.
 *
 * <p>The view validates the version-1 structure itself: header composition,
 * header CRC, frame boundaries, and frame CRCs. Every acceptance assertion is
 * made against these bytes, so the tests observe the storage contract rather
 * than the code that produced it.</p>
 */
final class SegmentView {

    /** The exact version-1 segment header length. */
    static final int HEADER_LENGTH = 56;

    /** The minimum complete frame length. */
    static final int MIN_FRAME_LENGTH = 20;

    private static final byte[] MAGIC = {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A};

    /**
     * One framed record.
     *
     * @param offset the absolute byte offset of the frame
     * @param length the declared total frame length
     * @param typeId the record type identifier
     * @param flags the record flags
     * @param transactionId the carried transaction identity
     * @param payload the payload bytes after the frame header
     * @param raw the complete encoded frame
     */
    record Frame(
            int offset, int length, int typeId, int flags, long transactionId, byte[] payload, byte[] raw) {

        boolean skippableOptional() {
            return (flags & 1) != 0;
        }

        boolean isBegin() {
            return typeId == 8;
        }

        boolean isCommit() {
            return typeId == 7;
        }

        boolean isAbort() {
            return typeId == 6;
        }

        boolean isTerminal() {
            return isCommit() || isAbort();
        }
    }

    /**
     * One complete transaction of a single-segment log.
     *
     * @param transactionId the reserved identity
     * @param mutations the net mutation frames between the reservation and the terminal
     * @param terminal the commit or abort frame
     */
    record Transaction(long transactionId, List<Frame> mutations, Frame terminal) {
    }

    private final byte[] content;
    private final List<Frame> frames;
    private final boolean partialTail;

    private SegmentView(byte[] content, List<Frame> frames, boolean partialTail) {
        this.content = content;
        this.frames = frames;
        this.partialTail = partialTail;
    }

    static SegmentView parse(byte[] content) {
        SegmentView view = parseFrames(content, false);
        assertFalse(view.partialTail, "A complete segment holds no incomplete frame");
        return view;
    }

    /**
     * Decodes a segment that may end with an incomplete frame.
     *
     * <p>The crash matrix needs the exact frame boundary of a segment whose last
     * frame was cut short, so this parse stops at the incomplete frame instead
     * of failing on it and reports the cut.</p>
     *
     * @param content the segment bytes
     * @return the decoded view
     */
    static SegmentView parseLenient(byte[] content) {
        return parseFrames(content, true);
    }

    private static SegmentView parseFrames(byte[] content, boolean lenient) {
        assertTrue(content.length >= HEADER_LENGTH, "A segment is at least its header");
        assertArrayEquals(MAGIC, LogBytes.slice(content, 0, 8), "A segment starts with the version-1 magic");
        assertEquals(HEADER_LENGTH, (int) LogBytes.u32(content, 12), "The declared header length is 56");
        assertEquals(
                LogBytes.crc32c(content, 0, HEADER_LENGTH - 4),
                (int) LogBytes.u32(content, HEADER_LENGTH - 4),
                "The segment header CRC covers every preceding header byte");

        List<Frame> frames = new ArrayList<>();
        boolean partialTail = false;
        int position = HEADER_LENGTH;
        while (position < content.length) {
            if (position + MIN_FRAME_LENGTH > content.length) {
                partialTail = true;
                break;
            }
            int length = (int) LogBytes.u32(content, position);
            if (length < MIN_FRAME_LENGTH || position + length > content.length) {
                partialTail = true;
                break;
            }
            if (!lenient) {
                assertEquals(
                        LogBytes.crc32c(content, position, length - 4),
                        (int) LogBytes.u32(content, position + length - 4),
                        "a frame CRC covers its length field through its payload");
            }
            frames.add(new Frame(
                    position,
                    length,
                    LogBytes.u16(content, position + 4),
                    LogBytes.u16(content, position + 6),
                    LogBytes.u64(content, position + 8),
                    LogBytes.slice(content, position + 16, length - 20),
                    LogBytes.slice(content, position, length)));
            position += length;
        }
        return new SegmentView(content, List.copyOf(frames), partialTail);
    }

    /**
     * Tells whether the segment ends with an incomplete frame.
     *
     * @return {@code true} when the last frame was cut short
     */
    boolean partialTail() {
        return partialTail;
    }

    byte[] content() {
        return content.clone();
    }

    int length() {
        return content.length;
    }

    byte[] header() {
        return LogBytes.slice(content, 0, HEADER_LENGTH);
    }

    int major() {
        return LogBytes.u8(content, 8);
    }

    int minor() {
        return LogBytes.u8(content, 9);
    }

    int flags() {
        return LogBytes.u16(content, 10);
    }

    long declaredHeaderLength() {
        return LogBytes.u32(content, 12);
    }

    UUID databaseUuid() {
        return new UUID(LogBytes.u64(content, 16), LogBytes.u64(content, 24));
    }

    int integrityMode() {
        return LogBytes.u8(content, 32);
    }

    byte[] reserved() {
        return LogBytes.slice(content, 33, 3);
    }

    long sequence() {
        return LogBytes.u64(content, 36);
    }

    long previousSequence() {
        return LogBytes.u64(content, 44);
    }

    long headerCrc() {
        return LogBytes.u32(content, 52);
    }

    List<Frame> frames() {
        return frames;
    }

    List<Frame> framesOfType(int typeId) {
        return frames.stream().filter(frame -> frame.typeId() == typeId).toList();
    }

    /**
     * Groups the frames of a single-segment log into complete transactions.
     *
     * @return the transactions in traversal order
     */
    List<Transaction> transactions() {
        List<Transaction> transactions = new ArrayList<>();
        boolean open = false;
        long current = -1;
        List<Frame> mutations = new ArrayList<>();
        for (Frame frame : frames) {
            if (frame.isBegin()) {
                assertFalse(open, "A reservation is never nested");
                open = true;
                current = frame.transactionId();
                mutations = new ArrayList<>();
            } else if (frame.isTerminal()) {
                assertTrue(open, "Every terminal follows a reservation");
                assertEquals(current, frame.transactionId(), "A terminal carries the reserved identity");
                transactions.add(new Transaction(current, List.copyOf(mutations), frame));
                open = false;
            } else {
                assertTrue(open, "Every mutation belongs to an open reservation");
                assertEquals(current, frame.transactionId(), "A mutation carries the reserved identity");
                mutations.add(frame);
            }
        }
        assertFalse(open, "The log ends on a terminal boundary");
        return transactions;
    }

    /**
     * Returns the SHA-256 digest over the exact ordered mutation frames.
     *
     * @param mutations the mutation frames
     * @return the digest
     */
    static byte[] mutationDigest(List<Frame> mutations) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            for (Frame frame : mutations) {
                digest.update(frame.raw());
            }
            return digest.digest();
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    /**
     * Asserts a payload starts with the exact {@code PV1} version prefix.
     *
     * @param payload the payload
     */
    static void assertPayloadPrefix(byte[] payload) {
        assertTrue(payload.length >= 4, "A typed payload carries a version prefix");
        assertArrayEquals(new byte[] {0x01, 0x00, 0x00, 0x00}, LogBytes.slice(payload, 0, 4),
                "A typed payload starts with PV1 1.0 and zero reserved bytes");
    }
}
