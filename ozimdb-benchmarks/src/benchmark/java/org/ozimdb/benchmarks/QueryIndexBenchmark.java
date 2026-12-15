package org.ozimdb.benchmarks;

import java.nio.file.Path;
import java.util.List;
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
import org.ozim.db.api.ReadTransaction;
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.index.IndexDefinition;
import org.ozim.db.api.query.FieldRef;
import org.ozim.db.api.schema.ClassId;
import org.ozim.db.api.schema.FieldId;
import org.ozim.db.api.schema.SchemaDefinition;

/**
 * The query/index family: indexed probing and index rebuild across evolution.
 *
 * <p>The trial database persists twenty accounts at schema version 1 with a
 * single-field index on the owner and a composite index on owner and balance.
 * The query operations measure equality and leading-prefix probing over a
 * pinned snapshot; the rebuild operation measures a fresh database whose
 * retained balance index rebuilds across the automatic {@code int} to
 * {@code long} widening. Every operation validates its logical digest; no
 * performance value is asserted.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class QueryIndexBenchmark {

    private static final ClassId ACCOUNT = ClassId.of(881);
    private static final int OBJECTS = 20;

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;

    /** Version 1 of the benchmark account: an {@code int} balance. */
    public record AccountV1(String owner, int balance) {
    }

    /** Version 2 of the benchmark account: a widened {@code long} balance. */
    public record AccountV2(String owner, long balance) {
    }

    /**
     * Creates the indexed trial database and verifies the query digests.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("query-index");
        database = BenchmarkFixture.open(directory, integrityMode);
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(accountV1Definition());
            transaction.indexes().define(IndexDefinition.builder(AccountV1.class)
                    .singleField(AccountV1::owner)
                    .build());
            transaction.indexes().define(IndexDefinition.builder(AccountV1.class)
                    .composite(AccountV1::owner, AccountV1::balance)
                    .build());
            for (int index = 0; index < OBJECTS; index++) {
                transaction.persist(new AccountV1("owner-" + (index % 5), index));
            }
            transaction.commit();
        }
        if (indexedEqualityQuery() != 38L || indexedCompositeQuery() != 29L) {
            throw new IllegalStateException("Unexpected indexed query digest in setup");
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
     * Probes the single-field owner index for one owner.
     *
     * @return the sum of the matched balances
     */
    @Benchmark
    public long indexedEqualityQuery() {
        try (Session session = database.session(); ReadTransaction read = session.read()) {
            List<AccountV1> matched = read.query(AccountV1.class)
                    .where(FieldRef.field(AccountV1::owner).eq("owner-2"))
                    .list();
            long sum = matched.stream().mapToLong(AccountV1::balance).sum();
            if (matched.size() != 4 || sum != 38L) {
                throw new IllegalStateException("Unexpected indexed equality digest: " + sum);
            }
            return sum;
        }
    }

    /**
     * Probes the composite owner/balance index with a leading equality and a range.
     *
     * @return the sum of the matched balances
     */
    @Benchmark
    public long indexedCompositeQuery() {
        try (Session session = database.session(); ReadTransaction read = session.read()) {
            List<AccountV1> matched = read.query(AccountV1.class)
                    .where(FieldRef.field(AccountV1::owner).eq("owner-2")
                            .and(FieldRef.field(AccountV1::balance).gt(10)))
                    .list();
            long sum = matched.stream().mapToLong(AccountV1::balance).sum();
            if (matched.size() != 2 || sum != 29L) {
                throw new IllegalStateException("Unexpected indexed composite digest: " + sum);
            }
            return sum;
        }
    }

    /**
     * Rebuilds a retained index across the {@code int} to {@code long} widening on a
     * fresh database and probes it at the widened type.
     *
     * @return the matched widened balance
     */
    @Benchmark
    public long rebuildAfterWidening() {
        Path fresh = BenchmarkFixture.createDirectory("query-index-rebuild");
        try {
            long matched;
            try (Database freshDatabase = BenchmarkFixture.open(fresh, integrityMode)) {
                try (Session session = freshDatabase.session();
                        WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(accountV1Definition());
                    transaction.indexes().define(IndexDefinition.builder(AccountV1.class)
                            .singleField(AccountV1::balance)
                            .build());
                    for (int index = 0; index < OBJECTS / 2; index++) {
                        transaction.persist(new AccountV1("owner-" + index, index));
                    }
                    transaction.commit();
                }
                try (Session session = freshDatabase.session();
                        WriteTransaction transaction = session.write()) {
                    transaction.schemas().register(accountV2Definition());
                    transaction.commit();
                }
                try (Session session = freshDatabase.session(); ReadTransaction read = session.read()) {
                    List<AccountV2> matches = read.query(AccountV2.class)
                            .where(FieldRef.field(AccountV2::balance).eq(5L))
                            .list();
                    if (matches.size() != 1 || matches.get(0).balance() != 5L) {
                        throw new IllegalStateException("Unexpected rebuilt index digest");
                    }
                    matched = matches.get(0).balance();
                }
            }
            return matched;
        } finally {
            BenchmarkFixture.delete(fresh);
        }
    }

    private static SchemaDefinition accountV1Definition() {
        return SchemaDefinition.builder(AccountV1.class)
                .classId(ACCOUNT)
                .field(AccountV1::owner)
                .field(AccountV1::balance)
                .build();
    }

    private static SchemaDefinition accountV2Definition() {
        return SchemaDefinition.builder(AccountV2.class)
                .classId(ACCOUNT)
                .field(FieldId.of(1), AccountV2::owner)
                .field(FieldId.of(2), AccountV2::balance)
                .build();
    }
}
