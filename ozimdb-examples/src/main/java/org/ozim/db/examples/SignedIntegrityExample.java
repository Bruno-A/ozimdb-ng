package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.examples.model.ExampleKeyProviders;

/**
 * Example 5: signed integrity configuration.
 *
 * <p>A signed database requires exactly one active signer, and a signed open
 * requires at least one trusted verification key. The private key never enters
 * the database directory.</p>
 */
public final class SignedIntegrityExample {

    private SignedIntegrityExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the database directory
     * @throws Exception if the key material cannot be generated
     */
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        ExampleKeyProviders keys = ExampleKeyProviders.generate();

        IntegrityConfig integrity = IntegrityConfig.builder()
                .mode(IntegrityMode.SIGNED_HASH_CHAIN)
                .signer(keys)
                .verifier(keys)
                .build();

        try (Database database = Database.builder(directory).integrity(integrity).open()) {
            System.out.println("signed-database=" + directory);
        }
    }
}
