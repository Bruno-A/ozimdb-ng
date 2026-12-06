package org.ozim.db.examples.model;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.Collection;
import java.util.List;
import org.ozim.db.api.integrity.KeyId;
import org.ozim.db.api.integrity.SigningKey;
import org.ozim.db.api.integrity.SigningKeyProvider;
import org.ozim.db.api.integrity.VerificationKey;
import org.ozim.db.api.integrity.VerificationKeyProvider;

/**
 * The example key providers of the signed integrity example.
 *
 * <p>A private key never enters the database directory. The example generates
 * its key pair in memory and keeps the private key in the provider only.</p>
 */
public final class ExampleKeyProviders implements SigningKeyProvider, VerificationKeyProvider {

    private final KeyId keyId;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    private ExampleKeyProviders(KeyId keyId, PrivateKey privateKey, PublicKey publicKey) {
        this.keyId = keyId;
        this.privateKey = privateKey;
        this.publicKey = publicKey;
    }

    /**
     * Generates an example key pair.
     *
     * @return the providers that hold the generated key material
     * @throws Exception if the key pair cannot be generated
     */
    public static ExampleKeyProviders generate() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        return new ExampleKeyProviders(
                KeyId.of("example-key"),
                keyPair.getPrivate(),
                keyPair.getPublic());
    }

    @Override
    public SigningKey activeKey() {
        return new SigningKey(keyId, privateKey, publicKey);
    }

    @Override
    public Collection<VerificationKey> trustedKeys() {
        return List.of(new VerificationKey(keyId, publicKey));
    }
}
