package org.ozim.db.examples;

import java.nio.file.Path;
import java.util.Map;
import org.ozim.db.api.Database;
import org.ozim.db.api.Session;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.HydrationOptions;
import org.ozim.db.api.history.MaterializedHistory;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.history.OfflineOptions;
import org.ozim.db.api.history.RestoreOptions;
import org.ozim.db.api.history.RestoreResult;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaBindings;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;

/**
 * Example 6: offline verification, reconstruction, export, and State Restore.
 *
 * <p>The example first creates and closes a small source database, then
 * audits it read-only through the shared offline API: full-history
 * verification, class-independent reconstruction, explicit-binding
 * materialization, deterministic export, and OID-preserving State Restore
 * into a new database identity. The read-only operations stay available on
 * every platform; export and restore publish durable output and therefore
 * fail on a platform without strict durable publication.</p>
 */
public final class OfflineHistoryExample {

    private static final ClassId ACCOUNT_CLASS = ClassId.of(101);

    private OfflineHistoryExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the source directory to create, the export path, and the restore path
     */
    public static void main(String[] args) {
        Path source = Path.of(args[0]);
        Path export = Path.of(args[1]);
        Path restore = Path.of(args[2]);

        try (Database database = Database.open(source)) {
            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                transaction.schemas().register(SchemaDefinition.builder(Account.class)
                        .classId(ACCOUNT_CLASS)
                        .field(Account::owner)
                        .field(Account::balance)
                        .build());
                transaction.persist(new Account("alice", 100));
                transaction.commit();
            }
        }

        HistoryTarget target = HistoryTarget.atTransaction(TransactionId.of(1));
        try (OfflineHistory history = OfflineHistory.open(source, OfflineOptions.builder().build())) {
            VerificationReport report = history.verificationReport();
            System.out.println("verification=" + report.status());

            HistoricalState reconstructed = history.reconstruct(target);
            System.out.println("reconstructed=" + reconstructed.objects().size());

            org.ozim.db.api.query.FieldAccessor<Account, String> owner = Account::owner;
            org.ozim.db.api.query.FieldAccessor<Account, Long> balance = Account::balance;
            SchemaBindings bindings = SchemaBindings.builder()
                    .bind(Account.class, ACCOUNT_CLASS, 1)
                    .field(FieldId.of(1), owner)
                    .field(FieldId.of(2), balance)
                    .build();
            MaterializedHistory materialized = history.materialize(
                    target, HydrationOptions.builder().schemaBindings(bindings).build());
            System.out.println("materialized=" + materialized.objects().size());
            Map.Entry<org.ozim.db.api.Oid, Object> only =
                    materialized.objects().entrySet().iterator().next();
            Account account = (Account) only.getValue();
            System.out.println("account=" + account.owner() + "|" + account.balance());
            if (!account.equals(new Account("alice", 100))) {
                throw new IllegalStateException("Unexpected materialized account: " + account);
            }

            history.export(export, target);

            RestoreResult result = history.restore(restore, target, RestoreOptions.builder().build());
            System.out.println("restored=" + result.counts().objects());
        }
    }
}
