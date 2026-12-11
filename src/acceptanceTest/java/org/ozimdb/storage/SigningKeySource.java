package org.ozimdb.storage;

/**
 * The signing key the class-path application fixtures use.
 *
 * <p>Each fixture compiles as its own module from its own inline sources, so
 * the fixtures cannot share a class through the test class path. They share
 * this one source file instead, and every fixture that signs therefore signs
 * with the same fixed key.</p>
 */
final class SigningKeySource {

    /** The file the fixture module compiles. */
    static final String FILE = "org/ozimdb/test/key/FixtureSigningKey.java";

    private SigningKeySource() {
    }

    /**
     * Returns the source of the shared signing key.
     *
     * @return the fixture source file
     */
    static String content() {
        return """
                package org.ozimdb.test.key;

                import java.security.KeyFactory;
                import java.security.KeyPair;
                import java.security.PrivateKey;
                import java.security.PublicKey;
                import java.security.spec.PKCS8EncodedKeySpec;

                public final class FixtureSigningKey {

                    private FixtureSigningKey() {
                    }

                    // The signing key is fixed, never generated, so a later open of
                    // the same directory verifies the genesis it signed and the
                    // retained evidence stays byte-for-byte reproducible.
                    public static KeyPair pair() throws Exception {
                        byte[] seed = unhex(
                                "9d61b19deffd5a60ba844af492ec2cc44449c5697b326919703bac031cae7f60");
                        byte[] encoded = new byte[seed.length + 16];
                        System.arraycopy(
                                unhex("302e020100300506032b657004220420"), 0, encoded, 0, 16);
                        System.arraycopy(seed, 0, encoded, 16, seed.length);
                        KeyFactory factory = KeyFactory.getInstance("Ed25519");
                        PrivateKey privateKey = factory.generatePrivate(new PKCS8EncodedKeySpec(encoded));
                        PublicKey publicKey = factory.generatePublic(
                                new java.security.spec.X509EncodedKeySpec(unhex(
                                        "302a300506032b6570032100"
                                                + "d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")));
                        return new KeyPair(publicKey, privateKey);
                    }

                    private static byte[] unhex(String text) {
                        byte[] bytes = new byte[text.length() / 2];
                        for (int index = 0; index < bytes.length; index++) {
                            bytes[index] = (byte) Integer.parseInt(
                                    text.substring(index * 2, index * 2 + 2), 16);
                        }
                        return bytes;
                    }
                }
                """;
    }
}
