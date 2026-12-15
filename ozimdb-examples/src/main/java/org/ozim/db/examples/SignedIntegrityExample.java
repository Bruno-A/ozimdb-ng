package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.integrity.IntegrityConfig;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;
import org.ozim.db.examples.model.ExampleKeyProviders;

/**
 * Example 5: signed integrity configuration.
 *
 * <p>A signed database requires exactly one active Ed25519 signer, and a
 * signed open requires at least one trusted verification key. The private
 * key never enters the database directory. After the signed database is
 * closed, the same trusted public key verifies its complete history offline
 * and the report carries verified authenticity.</p>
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
            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                transaction.schemas().register(SchemaDefinition.builder(Account.class)
                        .field(Account::owner)
                        .field(Account::balance)
                        .build());
                Oid oid = transaction.persist(new Account("alice", 100));
                transaction.commit();
                System.out.println("persisted=" + oid.value());
            }
            System.out.println("signed-database=" + directory);
        }

        try (OfflineHistory history = OfflineHistory.open(directory,
                OfflineOptions.builder().verificationKeys(keys).build())) {
            VerificationReport report = history.verificationReport();
            System.out.println("verification=" + report.status());
            System.out.println("authenticity=" + report.authenticity());
            if (report.status() != org.ozim.db.api.integrity.VerificationStatus.VALID) {
                throw new IllegalStateException("Unexpected verification report: " + report.status());
            }
        }
    }
}
