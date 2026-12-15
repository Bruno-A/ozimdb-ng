package org.ozim.db.examples;

import java.nio.file.Path;
import java.util.List;
import org.ozim.db.api.Database;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;

/**
 * Example 7: a modular application.
 *
 * <p>The application module requires only {@code ozimdb}. It never names an
 * internal implementation module and it never uses a JVM opening flag. The
 * callsite package that holds the inline accessor is qualified-open to
 * {@code ozimdb.api} in the application descriptor, and the model package
 * that holds the persisted state is declared through the module-opening
 * policy. Registration, persistence, and query binding therefore run through
 * the public API alone in a real named module.</p>
 */
public final class ModularApplicationExample {

    private ModularApplicationExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the database directory
     */
    public static void main(String[] args) {
        Path directory = Path.of(args[0]);

        ModuleOpeningPolicy policy = ModuleOpeningPolicy.builder()
                .open(Account.class.getModule(), "org.ozim.db.examples.model")
                .build();

        try (Database database = Database.builder(directory).moduleOpening(policy).open()) {
            try (Session session = database.session()) {
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(Account.class)
                            .field(Account::owner)
                            .field(Account::balance)
                            .build());
                    transaction.persist(new Account("alice", 100));
                    transaction.commit();
                }

                try (ReadTransaction read = session.read()) {
                    Query<Account> query = read.query(Account.class)
                            .where(FieldRef.field(Account::owner).eq("alice"));
                    List<Account> accounts = query.list();
                    if (accounts.size() != 1 || !accounts.get(0).equals(new Account("alice", 100))) {
                        throw new IllegalStateException("Unexpected modular query result: " + accounts);
                    }
                    Account matched = accounts.get(0);
                    System.out.println("modular=" + matched.owner() + "|" + matched.balance());
                }
            }
        }
    }
}
