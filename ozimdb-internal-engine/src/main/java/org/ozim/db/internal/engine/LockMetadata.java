package org.ozim.db.internal.engine;

import java.util.UUID;
import java.util.zip.CRC32C;

/**
 * The diagnostic metadata of the {@code LOCK} file.
 *
 * <pre>
 * magic[8]
 * major u8
 * minor u8
 * database_uuid[16]
 * crc32c u32
 * </pre>
 *
 * <p>Thirty bytes. The live OS lease, never this metadata, is the ownership
 * signal, so an inconsistent or undecodable file is retained and ignored.</p>
 */
final class LockMetadata {

    static final int LENGTH = 30;

    private static final byte[] MAGIC = {0x4F, 0x5A, 0x49, 0x4D, 0x44, 0x42, 0x0D, 0x0A};
    private static final int MAJOR = 1;
    private static final int MINOR = 0;
    private static final int UUID_OFFSET = 10;
    private static final int CRC_OFFSET = 26;

    private LockMetadata() {
    }

    static byte[] encode(UUID databaseUuid) {
        if (databaseUuid == null) {
            throw new IllegalArgumentException("A database UUID is required");
        }
        byte[] bytes = new byte[LENGTH];
        System.arraycopy(MAGIC, 0, bytes, 0, MAGIC.length);
        bytes[8] = MAJOR;
        bytes[9] = MINOR;
        putLong(bytes, UUID_OFFSET, databaseUuid.getMostSignificantBits());
        putLong(bytes, UUID_OFFSET + 8, databaseUuid.getLeastSignificantBits());
        int crc = crc32c(bytes, CRC_OFFSET);
        putInt(bytes, CRC_OFFSET, crc);
        return bytes;
    }

    private static void putLong(byte[] bytes, int offset, long value) {
        for (int index = 0; index < 8; index++) {
            bytes[offset + index] = (byte) (value >>> (56 - index * 8));
        }
    }

    private static void putInt(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >>> 24);
        bytes[offset + 1] = (byte) (value >>> 16);
        bytes[offset + 2] = (byte) (value >>> 8);
        bytes[offset + 3] = (byte) value;
    }

    private static int crc32c(byte[] bytes, int length) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, 0, length);
        return (int) crc.getValue();
    }
}
