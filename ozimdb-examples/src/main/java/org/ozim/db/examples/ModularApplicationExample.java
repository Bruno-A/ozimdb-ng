package org.ozim.db.examples;

import java.nio.file.Path;
import org.ozim.db.api.Database;
import org.ozim.db.api.config.ModuleOpeningPolicy;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.query.Predicate;
import org.ozim.db.examples.model.Account;

/**
 * Example 7: a modular application.
 *
 * <p>The application module requires only {@code ozimdb}. It never names an
 * internal implementation module and it never uses a JVM opening flag. The
 * callsite package that holds the inline accessor is qualified-open to
 * {@code ozimdb.api}, and the model package that holds the private state is
 * declared through the module-opening policy.</p>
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
            Predicate<Account> owner = FieldRef.field(Account::owner).eq("alice");
            System.out.println("callsite=" + owner);
        }
    }
}
