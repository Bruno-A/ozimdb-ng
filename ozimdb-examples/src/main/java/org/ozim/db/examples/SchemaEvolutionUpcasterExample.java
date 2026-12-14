package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;
import org.ozim.db.examples.model.AccountUpcaster;
import org.ozim.db.examples.model.AccountV2;

/**
 * Example 3: schema evolution with an Upcaster.
 *
 * <p>Version 1 of the account persists the balance as a {@code long}. Version 2
 * narrows it to an {@code int}, which is a migration-required change: the
 * version 2 registration supplies an explicit {@link MigrationPath} whose step
 * narrows each stored balance exactly. The stored version 1 object is never
 * rewritten; reading it after the version 2 commit migrates it lazily through
 * the path and returns the version 2 shape.</p>
 *
 * <p>The Upcaster is pure: it transforms the final post-migration values and
 * performs no I/O.</p>
 */
public final class SchemaEvolutionUpcasterExample {

    private SchemaEvolutionUpcasterExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the database directory
     */
    public static void main(String[] args) {
        Path directory = Path.of(args[0]);
        ClassId accountClass = AccountUpcaster.ACCOUNT_CLASS_ID;
        MigrationPath path = MigrationPath
                .builder(accountClass, 1, 2)
                .step(new AccountUpcaster())
                .build();

        try (Database database = Database.open(directory)) {
            try (Session session = database.session()) {
                Oid oid;
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(Account.class)
                            .classId(accountClass)
                            .field(Account::owner)
                            .field(Account::balance)
                            .build());
                    oid = transaction.persist(new Account("alice", 100L));
                    transaction.commit();
                }
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(AccountV2.class)
                            .classId(accountClass)
                            .field(AccountV2::owner)
                            .field(AccountV2::balance)
                            .migration(path)
                            .build());
                    transaction.commit();
                }
                try (ReadTransaction read = session.read()) {
                    AccountV2 loaded = read.get(oid, AccountV2.class);
                    System.out.println("migrated=" + loaded.owner() + "|" + loaded.balance());
                    if (!loaded.equals(new AccountV2("alice", 100))) {
                        throw new IllegalStateException("Unexpected migrated account: " + loaded);
                    }
                }
            }
        }
    }
}
