package org.ozim.db.examples;

import java.lang.reflect.Field;
import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.examples.model.Node;

/**
 * Example 4: supported cyclic graph persistence and managed identity.
 *
 * <p>The cycle contains a POJO shell with no persisted final field, which is
 * the supported shape. Structural containers are transparent graph nodes and
 * carry no container identity, so an aliased list is encoded independently.</p>
 */
public final class CyclicGraphExample {

    private CyclicGraphExample() {
    }

    /**
     * Runs the example.
     *
     * @param args the database directory
     * @throws NoSuchFieldException if the model fields are missing
     */
    public static void main(String[] args) throws NoSuchFieldException {
        Path directory = Path.of(args[0]);
        Field labelField = Node.class.getDeclaredField("label");
        Field nextField = Node.class.getDeclaredField("next");

        try (Database database = Database.open(directory)) {
            try (Session session = database.session()) {
                try (WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(SchemaDefinition.builder(Node.class)
                            .field(labelField, Node::label)
                            .field(nextField, Node::next)
                            .build());

                    Node first = new Node("first");
                    Node second = new Node("second");
                    first.setNext(second);
                    second.setNext(first);

                    Oid root = transaction.persist(first);
                    transaction.commit();
                    System.out.println("root=" + root.value());
                }
            }
        }
    }
}
