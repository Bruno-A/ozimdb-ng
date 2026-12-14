package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;

/**
 * Example 1: basic CRUD with explicit transactions.
 *
 * <p>The write transaction is committed explicitly, and the read transaction
 * is closed before the session. A commit is never implicit.</p>
 */
public final class BasicCrudExample {

    private BasicCrudExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the database directory
     */
    public static void main(String[] args) {
        Path directory = Path.of(args[0]);

        try (Database database = Database.open(directory)) {
            try (Session session = database.session()) {
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(Account.class)
                            .field(Account::owner)
                            .field(Account::balance)
                            .build());

                    Oid oid = transaction.persist(new Account("alice", 100));
                    transaction.commit();
                    System.out.println("persisted=" + oid.value());
                    try (ReadTransaction read = session.read()) {
                        Account loaded = read.get(oid, Account.class);
                        System.out.println("loaded=" + loaded.owner() + "|" + loaded.balance());
                        if (!loaded.equals(new Account("alice", 100))) {
                            throw new IllegalStateException("Unexpected loaded account: " + loaded);
                        }
                    }
                }
            }
        }
    }
}
