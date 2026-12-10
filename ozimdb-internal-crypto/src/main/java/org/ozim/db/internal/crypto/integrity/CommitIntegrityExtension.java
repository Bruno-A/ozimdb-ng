package org.ozim.db.internal.crypto.integrity;

import java.util.Arrays;
import org.ozim.db.api.integrity.IntegrityMode;

/**
 * The commit record's mode-specific integrity extension.
 *
 * <p>{@code NONE} carries no bytes. {@code HASH_CHAIN} carries the 70-byte
 * chain block. {@code SIGNED_HASH_CHAIN} carries the same block followed by the
 * 108-byte-plus-Key-ID signature envelope, so exactly
 * {@code 178 + key_id_length} bytes.</p>
 */
public final class CommitIntegrityExtension {

    /** The accepted extension major version. */
    public static final int EXTENSION_MAJOR = 1;

    /** The accepted extension minor version. */
    public static final int EXTENSION_MINOR = 0;

    /** The accepted chain algorithm identifier. */
    public static final int CHAIN_ALGORITHM_ID = 1;

    /** The chained-mode extension length in bytes. */
    public static final int CHAINED_LENGTH = 70;

    /** The signed-mode extension length excluding the Key ID bytes. */
    public static final int SIGNED_FIXED_LENGTH = CHAINED_LENGTH + SignatureEnvelope.FIXED_LENGTH;

    private static final byte[] NONE = new byte[0];

    private CommitIntegrityExtension() {
    }

    /**
     * Returns the empty {@code NONE}-mode extension.
     *
     * @return a fresh empty array
     */
    public static byte[] none() {
        return NONE.clone();
    }

    /**
     * Encodes the chained-mode extension.
     *
     * @param previousChainHead the head before this commit
     * @param chainHead the head after this commit
     * @return the 70-byte extension
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] chained(byte[] previousChainHead, byte[] chainHead) {
        return chainBlock(previousChainHead, chainHead);
    }

    /**
     * Encodes the signed-mode extension.
     *
     * @param previousChainHead the head before this commit
     * @param chainHead the head after this commit
     * @param envelope the signature envelope
     * @return the {@code 178 + key_id_length}-byte extension
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static byte[] signed(byte[] previousChainHead, byte[] chainHead, SignatureEnvelope envelope) {
        if (envelope == null) {
            throw new IllegalArgumentException("Signature envelope cannot be null");
        }
        return new ByteWriter()
                .raw(chainBlock(previousChainHead, chainHead))
                .raw(envelope.encode())
                .toByteArray();
    }

    /**
     * Decodes an extension strictly for its declared mode.
     *
     * @param mode the database integrity mode
     * @param bytes the recorded extension bytes
     * @return the decoded extension
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     * @throws CryptoException when the runtime cannot provide the algorithm or the material is invalid
     */
    public static Decoded decode(IntegrityMode mode, byte[] bytes) {
        if (mode == null) {
            throw new IllegalArgumentException("Integrity mode cannot be null");
        }
        if (bytes == null) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "An integrity extension cannot be null");
        }
        if (mode == IntegrityMode.NONE) {
            if (bytes.length != 0) {
                throw new CryptoException(
                        CryptoFailure.MALFORMED_ENVELOPE,
                        "NONE mode forbids integrity extension bytes but found " + bytes.length);
            }
            return new Decoded(null, null, null);
        }
        int minimum = mode == IntegrityMode.HASH_CHAIN ? CHAINED_LENGTH : SIGNED_FIXED_LENGTH + 1;
        if (bytes.length < minimum) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    mode + " extension is at least " + minimum + " bytes but was " + bytes.length);
        }
        if (mode == IntegrityMode.HASH_CHAIN && bytes.length != CHAINED_LENGTH) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "HASH_CHAIN extension is exactly " + CHAINED_LENGTH + " bytes but was " + bytes.length);
        }
        ByteReader reader = new ByteReader(bytes);
        int major = reader.u8();
        int minor = reader.u8();
        if (major != EXTENSION_MAJOR || minor != EXTENSION_MINOR) {
            throw new CryptoException(
                    CryptoFailure.UNSUPPORTED_VERSION, "Unsupported integrity extension version " + major + "." + minor);
        }
        int algorithm = reader.u16();
        if (algorithm != CHAIN_ALGORITHM_ID) {
            throw new CryptoException(
                    CryptoFailure.UNSUPPORTED_ALGORITHM, "Unsupported chain algorithm identifier " + algorithm);
        }
        int flags = reader.u16();
        if (flags != 0) {
            throw new CryptoException(CryptoFailure.MALFORMED_ENVELOPE, "Integrity extension flags are zero");
        }
        byte[] previousChainHead = reader.raw(HashChain.HEAD_LENGTH);
        byte[] chainHead = reader.raw(HashChain.HEAD_LENGTH);
        if (mode == IntegrityMode.HASH_CHAIN) {
            requireExhausted(reader);
            return new Decoded(previousChainHead, chainHead, null);
        }
        SignatureEnvelope envelope = SignatureEnvelope.decode(reader);
        requireExhausted(reader);
        return new Decoded(previousChainHead, chainHead, envelope);
    }

    /**
     * Returns the exact signed-mode extension length for a Key ID.
     *
     * @param keyIdLength the Key ID length in bytes
     * @return {@code 178 + keyIdLength}
     * @throws IllegalArgumentException when an argument is null, a length is wrong, or a value is out of range
     */
    public static int signedLength(int keyIdLength) {
        if (keyIdLength < 1 || keyIdLength > SignatureEnvelope.MAX_KEY_ID_LENGTH) {
            throw new IllegalArgumentException("A Key ID is 1.." + SignatureEnvelope.MAX_KEY_ID_LENGTH + " bytes");
        }
        return (int) (SIGNED_FIXED_LENGTH + (long) keyIdLength);
    }

    private static byte[] chainBlock(byte[] previousChainHead, byte[] chainHead) {
        requireHead(previousChainHead, "Previous chain head");
        requireHead(chainHead, "Chain head");
        return new ByteWriter()
                .u8(EXTENSION_MAJOR)
                .u8(EXTENSION_MINOR)
                .u16(CHAIN_ALGORITHM_ID)
                .u16(0)
                .raw(previousChainHead)
                .raw(chainHead)
                .toByteArray();
    }

    private static void requireHead(byte[] head, String name) {
        if (head == null || head.length != HashChain.HEAD_LENGTH) {
            throw new IllegalArgumentException(name + " is exactly " + HashChain.HEAD_LENGTH + " bytes");
        }
    }

    private static void requireExhausted(ByteReader reader) {
        if (reader.hasRemaining()) {
            throw new CryptoException(
                    CryptoFailure.MALFORMED_ENVELOPE,
                    "An integrity extension has " + reader.remaining() + " trailing bytes");
        }
    }

    /**
     * One decoded integrity extension.
     *
     * @param previousChainHead the head before the commit, or {@code null} in
     *     {@code NONE}
     * @param chainHead the head after the commit, or {@code null} in {@code NONE}
     * @param envelope the signature envelope, or {@code null} outside signed mode
     */
    public record Decoded(byte[] previousChainHead, byte[] chainHead, SignatureEnvelope envelope) {

        /**
         * Creates a defensive copy of the decoded values.
         */
        public Decoded {
            previousChainHead = previousChainHead == null ? null : previousChainHead.clone();
            chainHead = chainHead == null ? null : chainHead.clone();
        }

        /**
         * Returns a defensive copy of the previous chain head.
         *
         * @return the previous head, or {@code null}
         */
        @Override
        public byte[] previousChainHead() {
            return previousChainHead == null ? null : previousChainHead.clone();
        }

        /**
         * Returns a defensive copy of the chain head.
         *
         * @return the chain head, or {@code null}
         */
        @Override
        public byte[] chainHead() {
            return chainHead == null ? null : chainHead.clone();
        }

        /**
         * Tells whether two decoded extensions carry identical bytes.
         *
         * @param other the other value
         * @return {@code true} when equal
         */
        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            return other instanceof Decoded decoded
                    && Arrays.equals(previousChainHead, decoded.previousChainHead)
                    && Arrays.equals(chainHead, decoded.chainHead);
        }

        /**
         * Returns a hash consistent with {@link #equals(Object)}.
         *
         * @return the hash
         */
        @Override
        public int hashCode() {
            return 31 * Arrays.hashCode(previousChainHead) + Arrays.hashCode(chainHead);
        }
    }
}
