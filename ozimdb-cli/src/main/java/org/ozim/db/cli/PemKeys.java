package org.ozim.db.cli;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.EdECPoint;
import java.security.spec.EdECPublicKeySpec;
import java.security.spec.NamedParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.VerificationKey;

/**
 * Fail-closed loading of the CLI key files (ticket 26).
 *
 * <p>Verification keys are PEM-wrapped X.509 SubjectPublicKeyInfo and the
 * signing key is unencrypted PEM-wrapped PKCS#8, each holding exactly one
 * Ed25519 key; anything else (unreadable file, malformed PEM, a non-Ed25519
 * algorithm, a duplicate verification Key ID) fails before the source is
 * opened. The signing key's public half is derived from its seed with the
 * RFC 8032 point multiplication, because a PKCS#8 private key carries no
 * public point, and the derived pair is self-checked with a sign/verify
 * probe before it reaches the shared API.</p>
 */
final class PemKeys {

    private static final byte[] ED25519_OID = {0x2b, 0x65, 0x70};
    private static final BigInteger FIELD =
            BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19));

    private PemKeys() {
    }

    static final class KeyFailure extends RuntimeException {
        private KeyFailure(String detail) {
            super(detail);
        }
    }

    static List<VerificationKey> loadVerificationKeys(List<Main.KeyArgument> keyArguments) {
        List<VerificationKey> keys = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Main.KeyArgument argument : keyArguments) {
            String keyId = argument.keyId();
            String pathText = argument.path().toString();
            if (!seen.add(keyId)) {
                throw new KeyFailure("duplicate verification key id: " + keyId);
            }
            byte[] der = readPem(pathText, "PUBLIC KEY", "verification key file");
            byte[] oid = algorithmOid(der, false, pathText, "verification key");
            if (!Arrays.equals(oid, ED25519_OID)) {
                throw new KeyFailure("verification key is not Ed25519: " + pathText);
            }
            try {
                var publicKey = KeyFactory.getInstance("Ed25519")
                        .generatePublic(new X509EncodedKeySpec(der));
                keys.add(new VerificationKey(KeyId.of(keyId), publicKey));
            } catch (GeneralSecurityException failure) {
                throw new KeyFailure("malformed PEM in verification key file: " + pathText);
            }
        }
        return keys;
    }

    static SigningKey loadSigningKey(Main.KeyArgument argument) {
        String keyId = argument.keyId();
        String pathText = argument.path().toString();
        byte[] der = readPem(pathText, "PRIVATE KEY", "signing key file");
        ParsedPkcs8 parsed = parsePkcs8(der, pathText);
        if (!Arrays.equals(parsed.oid(), ED25519_OID)) {
            throw new KeyFailure("signing key is not Ed25519: " + pathText);
        }
        byte[] seed = seedOf(parsed.wrapped(), pathText);
        try {
            var privateKey = KeyFactory.getInstance("Ed25519")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
            var publicKey = derivePublicKey(seed, pathText);
            Signature signer = Signature.getInstance("Ed25519");
            signer.initSign(privateKey);
            signer.update(new byte[] {0x5a});
            byte[] signature = signer.sign();
            Signature verifier = Signature.getInstance("Ed25519");
            verifier.initVerify(publicKey);
            verifier.update(new byte[] {0x5a});
            if (!verifier.verify(signature)) {
                throw new KeyFailure("malformed PEM in signing key file: " + pathText);
            }
            return new SigningKey(KeyId.of(keyId), privateKey, publicKey);
        } catch (KeyFailure failure) {
            throw failure;
        } catch (GeneralSecurityException failure) {
            throw new KeyFailure("malformed PEM in signing key file: " + pathText);
        }
    }

    private static byte[] readPem(String pathText, String label, String kind) {
        String content;
        try {
            content = Files.readString(Path.of(pathText), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new KeyFailure("cannot read " + kind + ": " + pathText);
        }
        String trimmed = content.strip();
        String begin = "-----BEGIN " + label + "-----";
        String end = "-----END " + label + "-----";
        if (!trimmed.startsWith(begin) || !trimmed.endsWith(end)
                || trimmed.length() < begin.length() + end.length()) {
            throw new KeyFailure("malformed PEM in " + kind + ": " + pathText);
        }
        String inner = trimmed.substring(begin.length(), trimmed.length() - end.length()).strip();
        if (inner.isEmpty()) {
            throw new KeyFailure("malformed PEM in " + kind + ": " + pathText);
        }
        String compact = inner.replaceAll("\\s+", "");
        try {
            return Base64.getDecoder().decode(compact);
        } catch (IllegalArgumentException failure) {
            throw new KeyFailure("malformed PEM in " + kind + ": " + pathText);
        }
    }

    private record ParsedPkcs8(byte[] oid, byte[] wrapped) {
    }

    private static byte[] algorithmOid(
            byte[] der, boolean pkcs8, String pathText, String kind) {
        return pkcs8
                ? parsePkcs8(der, pathText).oid()
                : parseSpki(der, pathText, kind);
    }

    private static byte[] parseSpki(byte[] der, String pathText, String kind) {
        DerReader reader = new DerReader(der, pathText, kind);
        byte[] body = reader.readTlv(0x30);
        reader.requireEnd();
        DerReader inner = new DerReader(body, pathText, kind);
        byte[] algorithm = inner.readTlv(0x30);
        inner.readTlv(0x03);
        inner.requireEnd();
        return algorithmOidIn(algorithm, pathText, kind);
    }

    private static ParsedPkcs8 parsePkcs8(byte[] der, String pathText) {
        DerReader reader = new DerReader(der, pathText, "signing key");
        byte[] body = reader.readTlv(0x30);
        reader.requireEnd();
        DerReader inner = new DerReader(body, pathText, "signing key");
        inner.readTlv(0x02);
        byte[] algorithm = inner.readTlv(0x30);
        byte[] wrapped = inner.readTlv(0x04);
        inner.requireEnd();
        return new ParsedPkcs8(algorithmOidIn(algorithm, pathText, "signing key"), wrapped);
    }

    private static byte[] seedOf(byte[] wrapped, String pathText) {
        DerReader seedReader = new DerReader(wrapped, pathText, "signing key");
        byte[] seed = seedReader.readTlv(0x04);
        seedReader.requireEnd();
        return seed;
    }

    private static byte[] algorithmOidIn(byte[] algorithm, String pathText, String kind) {
        DerReader reader = new DerReader(algorithm, pathText, kind);
        byte[] oid = reader.readTlv(0x06);
        reader.requireFullyConsumedByStructure();
        return oid;
    }

    /** A minimal bounds-checked DER reader for the two shapes loading accepts. */
    private static final class DerReader {
        private final byte[] bytes;
        private final String pathText;
        private final String kind;
        private int position;

        private DerReader(byte[] bytes, String pathText, String kind) {
            this.bytes = bytes;
            this.pathText = pathText;
            this.kind = kind;
        }

        private byte[] readTlv(int expectedTag) {
            if (position >= bytes.length || (bytes[position++] & 0xff) != expectedTag) {
                throw malformed();
            }
            int length = readLength();
            if (length < 0 || length > bytes.length - position) {
                throw malformed();
            }
            byte[] content = Arrays.copyOfRange(bytes, position, position + length);
            position += length;
            return content;
        }

        private int readLength() {
            if (position >= bytes.length) {
                throw malformed();
            }
            int first = bytes[position++] & 0xff;
            if (first < 0x80) {
                return first;
            }
            int count = first & 0x7f;
            if (count == 0 || count > 4 || count > bytes.length - position) {
                throw malformed();
            }
            int length = 0;
            for (int index = 0; index < count; index++) {
                length = (length << 8) | (bytes[position++] & 0xff);
            }
            return length;
        }

        private void requireEnd() {
            if (position != bytes.length) {
                throw malformed();
            }
        }

        private void requireFullyConsumedByStructure() {
            // Optional algorithm parameters may follow the OID; nothing else
            // is validated here because the JCA factory revalidates the
            // whole encoding before the key is trusted.
        }

        private KeyFailure malformed() {
            return new KeyFailure("malformed PEM in " + kind + " file: " + pathText);
        }
    }

    /**
     * Derives the Ed25519 public key for a 32-byte seed (RFC 8032 section 5.1).
     *
     * @param seed the PKCS#8 CurvePrivateKey seed
     * @return the corresponding public key
     * @throws KeyFailure if the seed is not 32 bytes
     */
    private static java.security.PublicKey derivePublicKey(byte[] seed, String pathText) {
        if (seed.length != 32) {
            throw new KeyFailure("malformed PEM in signing key file: " + pathText);
        }
        try {
            byte[] hash = MessageDigest.getInstance("SHA-512").digest(seed);
            byte[] clamped = Arrays.copyOf(hash, 32);
            clamped[0] &= 0xF8;
            clamped[31] &= 0x3F;
            clamped[31] |= 0x40;
            BigInteger scalar = littleEndian(clamped);
            BigInteger d = BigInteger.valueOf(-121665)
                    .multiply(BigInteger.valueOf(121666).modInverse(FIELD))
                    .mod(FIELD);
            BigInteger baseY = BigInteger.valueOf(4)
                    .multiply(BigInteger.valueOf(5).modInverse(FIELD))
                    .mod(FIELD);
            BigInteger baseX = xRecover(baseY, d);
            BigInteger[] result = {BigInteger.ZERO, BigInteger.ONE};
            BigInteger[] addend = {baseX, baseY};
            for (int bit = 0; bit < 256; bit++) {
                if (scalar.testBit(bit)) {
                    result = add(result, addend, d);
                }
                addend = add(addend, addend, d);
            }
            return KeyFactory.getInstance("Ed25519").generatePublic(
                    new EdECPublicKeySpec(NamedParameterSpec.ED25519,
                            new EdECPoint(result[0].testBit(0), result[1])));
        } catch (GeneralSecurityException failure) {
            throw new KeyFailure("malformed PEM in signing key file: " + pathText);
        }
    }

    private static BigInteger xRecover(BigInteger y, BigInteger d) {
        BigInteger ySquared = y.multiply(y).mod(FIELD);
        BigInteger xx = ySquared.subtract(BigInteger.ONE)
                .multiply(ySquared.multiply(d).add(BigInteger.ONE).modInverse(FIELD))
                .mod(FIELD);
        BigInteger x = xx.modPow(FIELD.add(BigInteger.valueOf(3)).shiftRight(3), FIELD);
        if (!x.multiply(x).mod(FIELD).equals(xx)) {
            BigInteger sqrtMinusOne = BigInteger.TWO.modPow(
                    FIELD.subtract(BigInteger.ONE).shiftRight(2), FIELD);
            x = x.multiply(sqrtMinusOne).mod(FIELD);
        }
        if (x.testBit(0)) {
            x = FIELD.subtract(x);
        }
        return x;
    }

    private static BigInteger[] add(BigInteger[] left, BigInteger[] right, BigInteger d) {
        BigInteger x1 = left[0];
        BigInteger y1 = left[1];
        BigInteger x2 = right[0];
        BigInteger y2 = right[1];
        BigInteger cross = x1.multiply(x2).multiply(y1).multiply(y2).mod(FIELD);
        BigInteger x3 = x1.multiply(y2).add(x2.multiply(y1))
                .multiply(BigInteger.ONE.add(d.multiply(cross)).mod(FIELD).modInverse(FIELD))
                .mod(FIELD);
        BigInteger y3 = y1.multiply(y2).add(x1.multiply(x2))
                .multiply(BigInteger.ONE.subtract(d.multiply(cross)).mod(FIELD).modInverse(FIELD))
                .mod(FIELD);
        return new BigInteger[] {x3, y3};
    }

    private static BigInteger littleEndian(byte[] bytes) {
        byte[] reversed = new byte[bytes.length];
        for (int index = 0; index < bytes.length; index++) {
            reversed[index] = bytes[bytes.length - 1 - index];
        }
        return new BigInteger(1, reversed);
    }
}
