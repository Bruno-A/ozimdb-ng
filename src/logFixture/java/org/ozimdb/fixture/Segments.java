package org.ozimdb.fixture;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.ozim.db.internal.storage.log.SegmentLayout;

/**
 * Raw segment-file access for the mutation-log acceptance fixture.
 *
 * <p>The fixture reads and rewrites segment files directly so the acceptance
 * tests can assert exact golden bytes and build corrupt artifacts. This is the
 * durable storage contract being observed, not an internal shortcut.</p>
 */
final class Segments {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private Segments() {
    }

    static List<Path> files(Path mutationsDirectory) throws IOException {
        if (!Files.isDirectory(mutationsDirectory)) {
            return List.of();
        }
        try (Stream<Path> entries = Files.list(mutationsDirectory)) {
            return entries.filter(Files::isRegularFile)
                    .filter(path -> SegmentLayout.sequenceOf(path).isPresent())
                    .sorted(Comparator.comparingLong(path -> SegmentLayout.sequenceOf(path).orElseThrow()))
                    .toList();
        }
    }

    static byte[] read(Path file) throws IOException {
        return Files.readAllBytes(file);
    }

    static void write(Path file, byte[] content) throws IOException {
        Files.write(file, content);
    }

    static long frameLength(byte[] content, int offset) {
        return readU32(content, offset);
    }

    static List<Integer> frameOffsets(byte[] content) {
        List<Integer> offsets = new ArrayList<>();
        int position = 56;
        while (position + 4 <= content.length) {
            int length = (int) readU32(content, position);
            if (length < 20 || position + length > content.length) {
                break;
            }
            offsets.add(position);
            position += length;
        }
        return offsets;
    }

    static String hex(byte[] bytes) {
        return hex(bytes, 0, bytes.length);
    }

    static String hex(byte[] bytes, int offset, int length) {
        StringBuilder text = new StringBuilder(length * 2);
        for (int index = 0; index < length; index++) {
            int value = bytes[offset + index] & 0xFF;
            text.append(HEX[value >>> 4]).append(HEX[value & 0x0F]);
        }
        return text.toString();
    }

    static byte[] unhex(String text) {
        if (text.length() % 2 != 0) {
            throw new IllegalArgumentException("Hex text has an even length");
        }
        byte[] bytes = new byte[text.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(text.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
    }

    static int crc(byte[] bytes, int offset, int length) {
        java.util.zip.CRC32C crc = new java.util.zip.CRC32C();
        crc.update(bytes, offset, length);
        return (int) crc.getValue();
    }

    static void setU16(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >>> 8);
        bytes[offset + 1] = (byte) value;
    }

    static void setU32(byte[] bytes, int offset, long value) {
        bytes[offset] = (byte) (value >>> 24);
        bytes[offset + 1] = (byte) (value >>> 16);
        bytes[offset + 2] = (byte) (value >>> 8);
        bytes[offset + 3] = (byte) value;
    }

    static void setU64(byte[] bytes, int offset, long value) {
        for (int index = 0; index < 8; index++) {
            bytes[offset + index] = (byte) (value >>> (56 - 8 * index));
        }
    }

    static void refreshHeaderCrc(byte[] content) {
        setU32(content, 52, Integer.toUnsignedLong(crc(content, 0, 52)));
    }

    static void refreshFrameCrc(byte[] content, int offset, int length) {
        setU32(content, offset + length - 4, Integer.toUnsignedLong(crc(content, offset, length - 4)));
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

    static byte[] slice(byte[] bytes, int offset, int length) {
        return java.util.Arrays.copyOfRange(bytes, offset, offset + length);
    }

    static int readU16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 8) | (bytes[offset + 1] & 0xFF);
    }

    static long readU32(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    static long readU64(byte[] bytes, int offset) {
        long value = 0;
        for (int index = 0; index < 8; index++) {
            value = (value << 8) | (bytes[offset + index] & 0xFFL);
        }
        return value;
    }
}
