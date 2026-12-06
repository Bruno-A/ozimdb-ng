package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;
import org.ozim.db.examples.model.AccountUpcaster;

/**
 * Example 3: schema evolution with an Upcaster.
 *
 * <p>The migration path names the executable step between two schema versions.
 * The Upcaster is pure: it transforms the final post-migration values and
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
        MigrationPath path = MigrationPath
                .builder(AccountUpcaster.ACCOUNT_CLASS_ID, 1, 2)
                .step(new AccountUpcaster())
                .build();

        try (Database database = Database.open(directory)) {
            try (Session session = database.session()) {
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(Account.class)
                            .field(Account::owner)
                            .field(Account::balance)
                            .migration(path)
                            .build());
                    transaction.commit();
                }
            }
        }
    }
}
