package org.ozim.db.internal.storage.log;

import java.util.zip.CRC32C;

/**
 * CRC32C coverage of the version-1 framing.
 *
 * <p>CRCs cover the length field through the payload of a frame, and the header
 * CRC of a segment covers every preceding header byte. The castagnoli polynomial
 * is provided by {@link java.util.zip.CRC32C} in {@code java.base}.</p>
 */
final class Crc32c {

    private static final int LENGTH = 4;

    private Crc32c() {
    }

    /**
     * Computes the CRC32C of a byte range.
     *
     * @param bytes the covered bytes
     * @param offset the first covered byte
     * @param length the covered length
     * @return the 32-bit CRC
     */
    static int of(byte[] bytes, int offset, int length) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, offset, length);
        return (int) crc.getValue();
    }

    /**
     * Appends a big-endian CRC32C to a writer.
     *
     * @param writer the destination writer
     * @param bytes the covered bytes
     */
    static void append(Writer writer, byte[] bytes) {
        writer.u32(Integer.toUnsignedLong(of(bytes, 0, bytes.length)));
    }

    /**
     * Reads the big-endian CRC32C that terminates a range.
     *
     * @param bytes the buffer
     * @param end the exclusive end of the covered range and the CRC
     * @return the stored CRC
     */
    static int trailing(byte[] bytes, int end) {
        int offset = end - LENGTH;
        return (int) (((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF));
    }
}
