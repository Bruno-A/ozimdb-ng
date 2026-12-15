package org.ozimdb.benchmarks;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.ozim.db.api.Database;
import org.ozim.db.api.Oid;
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.IRObject;
import org.ozim.db.api.schema.IRValue;
import org.ozim.db.api.schema.MigrationPath;
import org.ozim.db.api.schema.SchemaDefinition;
import org.ozim.db.api.schema.Upcaster;
import org.ozim.db.api.schema.UpcasterId;

/**
 * The schema-registration and evolution family.
 *
 * <p>The trial database persists ten objects at schema version 1, then evolves
 * the class through a narrowed version 2 and a text version 3 with both a
 * direct {@code 1->3} path and the composed {@code 1->2->3} paths published.
 * Hydration measures lazy migration of a stored version 1 object to version 3
 * through the direct path; the fresh-database operation measures the whole
 * registration ladder (version 1 create, narrowed version 2 with its path,
 * composed version 3) plus migrated reads of all ten objects. Both validate
 * their logical digests in setup or in the measured body; no performance
 * value is asserted.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class SchemaEvolutionBenchmark {

    private static final ClassId ACCOUNT = ClassId.of(771);
    private static final int OBJECTS = 10;

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;
    private final List<Oid> oids = new ArrayList<>();
    private int counter;

    /** Version 1 of the benchmark account: a {@code long} balance. */
    public static final class AccountV1 {

        private long balance;

        public AccountV1() {
        }

        public long getBalance() {
            return balance;
        }

        public void setBalance(long balance) {
            this.balance = balance;
        }
    }

    /** Version 2 of the benchmark account: an {@code int} balance. */
    public static final class AccountV2 {

        private int balance;

        public AccountV2() {
        }

        public int getBalance() {
            return balance;
        }

        public void setBalance(int balance) {
            this.balance = balance;
        }
    }

    /** Version 3 of the benchmark account: a text balance. */
    public static final class AccountV3 {

        private String balance;

        public AccountV3() {
        }

        public String getBalance() {
            return balance;
        }

        public void setBalance(String balance) {
            this.balance = balance;
        }
    }

    /** Narrows the balance from version 1 to version 2 exactly. */
    public static final class NarrowUpcaster implements Upcaster {

        @Override
        public UpcasterId id() {
            return UpcasterId.of("bench-narrow-1-2");
        }

        @Override
        public ClassId classId() {
            return ACCOUNT;
        }

        @Override
        public int fromVersion() {
            return 1;
        }

        @Override
        public int toVersion() {
            return 2;
        }

        @Override
        public IRObject upgrade(IRObject source) {
            long balance = ((IRValue.IntegralValue) source.fields().get(FieldId.of(1))).value();
            return new IRObject(ACCOUNT, 2, Map.of(FieldId.of(1),
                    new IRValue.IntegralValue(IRValue.IntegralWidth.INT, Math.toIntExact(balance))));
        }
    }

    /** Renders the balance from version 2 to version 3 as text. */
    public static final class TextUpcaster implements Upcaster {

        @Override
        public UpcasterId id() {
            return UpcasterId.of("bench-text-2-3");
        }

        @Override
        public ClassId classId() {
            return ACCOUNT;
        }

        @Override
        public int fromVersion() {
            return 2;
        }

        @Override
        public int toVersion() {
            return 3;
        }

        @Override
        public IRObject upgrade(IRObject source) {
            long balance = ((IRValue.IntegralValue) source.fields().get(FieldId.of(1))).value();
            return new IRObject(ACCOUNT, 3, Map.of(FieldId.of(1),
                    new IRValue.StringValue(String.valueOf(balance))));
        }
    }

    /** Renders the balance directly from version 1 to version 3 as text. */
    public static final class DirectTextUpcaster implements Upcaster {

        @Override
        public UpcasterId id() {
            return UpcasterId.of("bench-direct-1-3");
        }

        @Override
        public ClassId classId() {
            return ACCOUNT;
        }

        @Override
        public int fromVersion() {
            return 1;
        }

        @Override
        public int toVersion() {
            return 3;
        }

        @Override
        public IRObject upgrade(IRObject source) {
            long balance = ((IRValue.IntegralValue) source.fields().get(FieldId.of(1))).value();
            return new IRObject(ACCOUNT, 3, Map.of(FieldId.of(1),
                    new IRValue.StringValue(String.valueOf(balance))));
        }
    }

    /**
     * Creates the migrated trial database and verifies the migrated digest.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("schema-evolution");
        database = BenchmarkFixture.open(directory, integrityMode);
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(accountV1Definition());
            for (int index = 0; index < OBJECTS; index++) {
                AccountV1 account = new AccountV1();
                account.setBalance(100L + index);
                oids.add(transaction.persist(account));
            }
            transaction.commit();
        }
        registerOnly(accountV2Definition());
        registerOnly(accountV3WithDirectAndComposedPaths());
        try (Session session = database.session(); ReadTransaction read = session.read()) {
            String migrated = read.get(oids.get(0), AccountV3.class).getBalance();
            if (!"100".equals(migrated)) {
                throw new IllegalStateException("Unexpected migrated digest: " + migrated);
            }
        }
    }

    /**
     * Closes and removes the trial database.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        database.close();
        BenchmarkFixture.delete(directory);
    }

    /**
     * Hydrates one stored version 1 object lazily migrated to version 3.
     *
     * @return the migrated text balance
     */
    @Benchmark
    public String hydrateMigratedObject() {
        Oid oid = oids.get(counter++ % OBJECTS);
        try (Session session = database.session(); ReadTransaction read = session.read()) {
            return read.get(oid, AccountV3.class).getBalance();
        }
    }

    /**
     * Registers the version ladder on a fresh database and reads every object
     * back migrated through the composed paths.
     *
     * @return the number of migrated objects verified
     */
    @Benchmark
    public int registerLadderAndMigrate() {
        Path fresh = BenchmarkFixture.createDirectory("schema-evolution-fresh");
        try {
            int verified = 0;
            try (Database freshDatabase = BenchmarkFixture.open(fresh, integrityMode)) {
                List<Oid> freshOids = new ArrayList<>();
                try (Session session = freshDatabase.session();
                        WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(accountV1Definition());
                    for (int index = 0; index < OBJECTS; index++) {
                        AccountV1 account = new AccountV1();
                        account.setBalance(100L + index);
                        freshOids.add(transaction.persist(account));
                    }
                    transaction.commit();
                }
                try (Session session = freshDatabase.session();
                        WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(accountV2Definition());
                    transaction.commit();
                }
                try (Session session = freshDatabase.session();
                        WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(accountV3ComposedDefinition());
                    transaction.commit();
                }
                try (Session session = freshDatabase.session(); ReadTransaction read = session.read()) {
                    for (int index = 0; index < OBJECTS; index++) {
                        String balance = read.get(freshOids.get(index), AccountV3.class).getBalance();
                        if (!String.valueOf(100L + index).equals(balance)) {
                            throw new IllegalStateException("Unexpected migrated digest: " + balance);
                        }
                        verified++;
                    }
                }
            }
            return verified;
        } finally {
            BenchmarkFixture.delete(fresh);
        }
    }

    private void registerOnly(SchemaDefinition definition) {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(definition);
            transaction.commit();
        }
    }

    private static SchemaDefinition accountV1Definition() {
        return SchemaDefinition.builder(AccountV1.class)
                .classId(ACCOUNT)
                .field(field(AccountV1.class, "balance"), AccountV1::getBalance)
                .build();
    }

    private static SchemaDefinition accountV2Definition() {
        return SchemaDefinition.builder(AccountV2.class)
                .classId(ACCOUNT)
                .field(field(AccountV2.class, "balance"), AccountV2::getBalance)
                .migration(MigrationPath.builder(ACCOUNT, 1, 2).step(new NarrowUpcaster()).build())
                .build();
    }

    private static SchemaDefinition accountV3WithDirectAndComposedPaths() {
        return SchemaDefinition.builder(AccountV3.class)
                .classId(ACCOUNT)
                .field(field(AccountV3.class, "balance"), AccountV3::getBalance)
                .migration(MigrationPath.builder(ACCOUNT, 1, 3).step(new DirectTextUpcaster()).build())
                .migration(MigrationPath.builder(ACCOUNT, 2, 3).step(new TextUpcaster()).build())
                .build();
    }

    private static SchemaDefinition accountV3ComposedDefinition() {
        return SchemaDefinition.builder(AccountV3.class)
                .classId(ACCOUNT)
                .field(field(AccountV3.class, "balance"), AccountV3::getBalance)
                .migration(MigrationPath.builder(ACCOUNT, 2, 3).step(new TextUpcaster()).build())
                .build();
    }

    private static Field field(Class<?> owner, String name) {
        try {
            return owner.getDeclaredField(name);
        } catch (NoSuchFieldException exception) {
            throw new IllegalStateException("Missing benchmark field " + name, exception);
        }
    }
}
