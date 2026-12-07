package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.util.UUID;

/**
 * A decoded version-1 {@code MANIFEST}, read without the production codec.
 *
 * <p>{@link #parse} enforces the structural rules the Storage Format Contract
 * fixes; a test still asserts the individual fields.</p>
 */
final class ManifestView {

    static final int HEADER_LENGTH = 152;
    static final int SIGNED_PREFIX_LENGTH = 148;
    static final int DIGEST_LENGTH = 32;
    static final int MODE_NONE = 0;
    static final int MODE_HASH_CHAIN = 1;
    static final int MODE_SIGNED_HASH_CHAIN = 2;

    private static final byte[] MAGIC = {
        0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A
    };

    private final byte[] bytes;
    private final int signatureLength;

    private ManifestView(byte[] bytes) {
        this.bytes = bytes.clone();
        assertTrue(this.bytes.length >= HEADER_LENGTH + 4, "A manifest carries the 152-byte layout");
        assertArrayEquals(MAGIC, LogBytes.slice(this.bytes, 0, MAGIC.length), "magic OZIMDB\\r\\n");
        assertEquals(1, LogBytes.u8(this.bytes, 8), "major");
        assertEquals(0, LogBytes.u8(this.bytes, 9), "minor");
        assertEquals(0, LogBytes.u16(this.bytes, 10), "flags");
        assertEquals(HEADER_LENGTH, LogBytes.u32(this.bytes, 12), "header_length");
        this.signatureLength = (int) LogBytes.u32(this.bytes, HEADER_LENGTH);
        assertTrue(signatureLength >= 0 && HEADER_LENGTH + 4 + signatureLength == this.bytes.length,
                "The signature consumes the manifest exactly");
    }

    static ManifestView parse(byte[] bytes) {
        return new ManifestView(bytes);
    }

    byte[] bytes() {
        return bytes.clone();
    }

    byte[] signedPrefix() {
        return LogBytes.slice(bytes, 0, SIGNED_PREFIX_LENGTH);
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

    int integrityMode() {
        return LogBytes.u8(bytes, 32);
    }

    byte[] reserved() {
        return LogBytes.slice(bytes, 33, 3);
    }

    Instant createdAt() {
        return Instant.ofEpochSecond(LogBytes.u64(bytes, 36), LogBytes.u32(bytes, 44));
    }

    long checkpointSequence() {
        return LogBytes.u64(bytes, 48);
    }

    long transactionId() {
        return LogBytes.u64(bytes, 56);
    }

    Instant checkpointCapturedAt() {
        return Instant.ofEpochSecond(LogBytes.u64(bytes, 64), LogBytes.u32(bytes, 72));
    }

    long checkpointLength() {
        return LogBytes.u64(bytes, 76);
    }

    byte[] checkpointSha256() {
        return LogBytes.slice(bytes, 84, DIGEST_LENGTH);
    }

    byte[] chainHead() {
        return LogBytes.slice(bytes, 116, DIGEST_LENGTH);
    }

    int headerCrc() {
        return (int) LogBytes.u32(bytes, SIGNED_PREFIX_LENGTH);
    }

    byte[] signature() {
        return LogBytes.slice(bytes, HEADER_LENGTH + 4, signatureLength);
    }

    int signatureLength() {
        return signatureLength;
    }

    int encodedLength() {
        return bytes.length;
    }
}
