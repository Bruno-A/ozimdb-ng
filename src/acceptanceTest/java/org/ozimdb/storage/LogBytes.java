package org.ozimdb.storage;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32C;

/**
 * Bytes-level helpers that let the acceptance tests read the version-1 storage
 * contract without reusing the production codec.
 *
 * <p>The expected values these tests assert against come from the accepted
 * contract and published vectors; these helpers only decode what the fixture
 * printed.</p>
 */
final class LogBytes {

    private LogBytes() {
    }

    static byte[] unhex(String hex) {
        if (hex == null || hex.length() % 2 != 0) {
            throw new IllegalArgumentException("Hex text has an even length");
        }
        byte[] bytes = new byte[hex.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }

    static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            text.append(Character.forDigit((value >>> 4) & 0x0F, 16));
            text.append(Character.forDigit(value & 0x0F, 16));
        }
        return text.toString();
    }

    static int u8(byte[] bytes, int offset) {
        return bytes[offset] & 0xFF;
    }

    static int u16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    static long u32(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    static long u64(byte[] bytes, int offset) {
        long value = 0;
        for (int index = 0; index < 8; index++) {
            value = (value << 8) | (bytes[offset + index] & 0xFFL);
        }
        return value;
    }

    static int crc32c(byte[] bytes, int offset, int length) {
        CRC32C crc = new CRC32C();
        crc.update(bytes, offset, length);
        return (int) crc.getValue();
    }

    static byte[] slice(byte[] bytes, int offset, int length) {
        return Arrays.copyOfRange(bytes, offset, offset + length);
    }

    static byte[] concat(byte[]... parts) {
        int total = 0;
        for (byte[] part : parts) {
            total += part.length;
        }
        byte[] result = new byte[total];
        int offset = 0;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }

    static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    static byte[] be16(int value) {
        return new byte[] {(byte) (value >>> 8), (byte) value};
    }

    static byte[] be32(long value) {
        return new byte[] {
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    static byte[] be64(long value) {
        return new byte[] {
                (byte) (value >>> 56), (byte) (value >>> 48), (byte) (value >>> 40), (byte) (value >>> 32),
                (byte) (value >>> 24), (byte) (value >>> 16), (byte) (value >>> 8), (byte) value};
    }

    static byte[] sha256(byte[]... parts) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            for (byte[] part : parts) {
                digest.update(part);
            }
            return digest.digest();
        } catch (java.security.NoSuchAlgorithmException exception) {
            throw new AssertionError(exception);
        }
    }

    /**
     * Builds a domain-separated preimage: the ASCII literal followed by one
     * {@code 00} byte.
     *
     * @param literal the literal
     * @return the preimage prefix
     */
    static byte[] domain(String literal) {
        byte[] text = ascii(literal);
        byte[] terminated = Arrays.copyOf(text, text.length + 1);
        terminated[text.length] = 0;
        return terminated;
    }

    /**
     * Returns the 16-byte network-order form of a UUID.
     *
     * @param uuid the UUID
     * @return the bytes
     */
    static byte[] uuidBytes(java.util.UUID uuid) {
        return new byte[] {
                (byte) (uuid.getMostSignificantBits() >>> 56),
                (byte) (uuid.getMostSignificantBits() >>> 48),
                (byte) (uuid.getMostSignificantBits() >>> 40),
                (byte) (uuid.getMostSignificantBits() >>> 32),
                (byte) (uuid.getMostSignificantBits() >>> 24),
                (byte) (uuid.getMostSignificantBits() >>> 16),
                (byte) (uuid.getMostSignificantBits() >>> 8),
                (byte) uuid.getMostSignificantBits(),
                (byte) (uuid.getLeastSignificantBits() >>> 56),
                (byte) (uuid.getLeastSignificantBits() >>> 48),
                (byte) (uuid.getLeastSignificantBits() >>> 40),
                (byte) (uuid.getLeastSignificantBits() >>> 32),
                (byte) (uuid.getLeastSignificantBits() >>> 24),
                (byte) (uuid.getLeastSignificantBits() >>> 16),
                (byte) (uuid.getLeastSignificantBits() >>> 8),
                (byte) uuid.getLeastSignificantBits()};
    }
}
