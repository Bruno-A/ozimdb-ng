package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A decoded version-1 checkpoint, read without the production codec.
 *
 * <p>{@link #parse} enforces only the structural rules the Storage Format
 * Contract fixes; a test still asserts the individual fields so a wrong value
 * fails at the field, not inside this decoder.</p>
 */
final class CheckpointView {

    static final int HEADER_LENGTH = 112;
    static final int BLOCK_FRAME_HEADER_LENGTH = 8;
    static final int BLOCK_CRC_LENGTH = 4;
    static final int DIGEST_LENGTH = 32;
    static final int MODE_NONE = 0;
    static final int MODE_HASH_CHAIN = 1;
    static final int MODE_SIGNED_HASH_CHAIN = 2;

    private static final byte[] MAGIC = {
        0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A
    };

    record Block(int type, int flags, byte[] payload, byte[] raw) {

        int length() {
            return raw.length;
        }
    }

    private final byte[] bytes;
    private final int contentLength;
    private final int signatureLength;
    private final List<Block> blocks;

    private CheckpointView(byte[] bytes) {
        this.bytes = bytes.clone();
        assertTrue(this.bytes.length >= HEADER_LENGTH, "A checkpoint carries the 112-byte header");
        assertArrayEquals(MAGIC, LogBytes.slice(this.bytes, 0, MAGIC.length), "magic OZIMDB\\r\\n");
        assertEquals(1, LogBytes.u8(this.bytes, 8), "major");
        assertEquals(0, LogBytes.u8(this.bytes, 9), "minor");
        assertEquals(0, LogBytes.u16(this.bytes, 10), "flags");
        assertEquals(HEADER_LENGTH, LogBytes.u32(this.bytes, 12), "header_length");
        this.contentLength = (int) LogBytes.u64(this.bytes, 100);
        assertTrue(contentLength >= 0 && HEADER_LENGTH + contentLength <= this.bytes.length,
                "content_length fits the artifact");
        int trailer = HEADER_LENGTH + contentLength;
        assertTrue(trailer + DIGEST_LENGTH + 4 <= this.bytes.length, "The trailer is present");
        this.signatureLength = (int) LogBytes.u32(this.bytes, trailer + DIGEST_LENGTH);
        assertTrue(signatureLength >= 0 && trailer + DIGEST_LENGTH + 4 + signatureLength == this.bytes.length,
                "The trailer signature consumes the artifact exactly");
        this.blocks = parseBlocks(this.bytes, HEADER_LENGTH, contentLength);
    }

    static CheckpointView parse(byte[] bytes) {
        return new CheckpointView(bytes);
    }

    static int crcOfHeader(byte[] bytes) {
        return LogBytes.crc32c(bytes, 0, HEADER_LENGTH - 4);
    }

    byte[] bytes() {
        return bytes.clone();
    }

    byte[] header() {
        return LogBytes.slice(bytes, 0, HEADER_LENGTH);
    }

    int major() {
        return LogBytes.u8(bytes, 8);
    }

    int minor() {
        return LogBytes.u8(bytes, 9);
    }

    int flags() {
        return LogBytes.u16(bytes, 10);
    }

    long declaredHeaderLength() {
        return LogBytes.u32(bytes, 12);
    }

    UUID databaseUuid() {
        return new UUID(LogBytes.u64(bytes, 16), LogBytes.u64(bytes, 24));
    }

    long sequence() {
        return LogBytes.u64(bytes, 32);
    }

    long transactionId() {
        return LogBytes.u64(bytes, 40);
    }

    Instant capturedAt() {
        return Instant.ofEpochSecond(LogBytes.u64(bytes, 48), LogBytes.u32(bytes, 56));
    }

    int integrityMode() {
        return LogBytes.u8(bytes, 60);
    }

    byte[] reserved() {
        return LogBytes.slice(bytes, 61, 3);
    }

    long schemaCount() {
        return LogBytes.u32(bytes, 64);
    }

    long indexCount() {
        return LogBytes.u32(bytes, 68);
    }

    long objectCount() {
        return LogBytes.u32(bytes, 72);
    }

    long oidHighWater() {
        return LogBytes.u64(bytes, 76);
    }

    long indexHighWater() {
        return LogBytes.u64(bytes, 84);
    }

    long transactionHighWater() {
        return LogBytes.u64(bytes, 92);
    }

    long contentLength() {
        return contentLength;
    }

    int headerCrc() {
        return (int) LogBytes.u32(bytes, HEADER_LENGTH - 4);
    }

    byte[] content() {
        return LogBytes.slice(bytes, HEADER_LENGTH, contentLength);
    }

    List<Block> blocks() {
        return blocks;
    }

    byte[] digest() {
        return LogBytes.slice(bytes, HEADER_LENGTH + contentLength, DIGEST_LENGTH);
    }

    byte[] signature() {
        return LogBytes.slice(
                bytes, HEADER_LENGTH + contentLength + DIGEST_LENGTH + 4, signatureLength);
    }

    int signatureLength() {
        return signatureLength;
    }

    int encodedLength() {
        return bytes.length;
    }

    private static List<Block> parseBlocks(byte[] bytes, int offset, int length) {
        List<Block> blocks = new ArrayList<>();
        int position = offset;
        int end = offset + length;
        while (position < end) {
            assertTrue(position + 12 <= end, "A block is at least 12 bytes");
            int type = LogBytes.u16(bytes, position);
            int flags = LogBytes.u16(bytes, position + 2);
            int blockLength = (int) LogBytes.u32(bytes, position + 4);
            assertTrue(blockLength >= 12 && position + blockLength <= end, "block_length fits the content");
            byte[] raw = LogBytes.slice(bytes, position, blockLength);
            int expected = LogBytes.crc32c(raw, 0, blockLength - 4);
            int actual = (int) LogBytes.u32(raw, blockLength - 4);
            assertEquals(expected, actual, "A block CRC covers type through payload");
            blocks.add(new Block(type, flags, LogBytes.slice(raw, 8, blockLength - 12), raw));
            position += blockLength;
        }
        assertEquals(end, position, "The blocks cover content_length exactly");
        return blocks;
    }
}
