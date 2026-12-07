package org.ozim.db.internal.storage.publication;

import java.util.zip.CRC32C;

/**
 * CRC32C coverage of the checkpoint and Manifest framing.
 *
 * <p>The checkpoint header CRC covers every preceding header byte, a block CRC
 * covers its type, flags, length, and payload, and the manifest header CRC
 * covers the fixed fields through {@code chain_head}. The Castagnoli polynomial
 * is provided by {@link java.util.zip.CRC32C} in {@code java.base}.</p>
 */
final class Crc32c {

    private static final int LENGTH = 4;

    private Crc32c() {
    }

    static int of(byte[] bytes, int offset, int length) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, offset, length);
        return (int) crc.getValue();
    }

    static int trailing(byte[] bytes, int end) {
        int offset = end - LENGTH;
        return (int) (((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF));
    }
}
