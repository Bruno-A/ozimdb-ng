package org.ozim.db.examples;

import java.nio.file.Path;
import java.util.List;
import org.ozim.db.api.Database;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Query;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Account;

/**
 * Example 2: query and index use.
 *
 * <p>The index definition binds inside the defining write transaction. The
 * query is bound to the snapshot of the read transaction that built it.</p>
 */
public final class QueryAndIndexExample {

    private QueryAndIndexExample() {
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
                    transaction.indexes().define(IndexDefinition.builder(Account.class)
                            .singleField(Account::owner)
                            .build());
                    transaction.commit();
                }

                try (ReadTransaction read = session.read()) {
                    Query<Account> query = read.query(Account.class)
                            .where(FieldRef.field(Account::owner).eq("alice"));
                    List<Account> accounts = query.list();
                    System.out.println("matched=" + accounts.size());
                }
            }
        }
    }
}
