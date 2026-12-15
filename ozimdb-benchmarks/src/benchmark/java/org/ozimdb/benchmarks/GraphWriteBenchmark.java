package org.ozimdb.benchmarks;

import java.nio.file.Path;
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

/**
 * The graph-write family: the cost of persisting and hydrating objects.
 *
 * <p>The family measures the persist of a small reachable graph and the
 * snapshot hydration of the same graph. Both use the public API and the shared
 * scalar fixture of the benchmark module.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class GraphWriteBenchmark {

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;
    private int counter;
    private Oid lastPersisted;

    /**
     * Creates the database of one trial and persists the hydrated object.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("graph-write");
        database = BenchmarkFixture.open(directory, integrityMode);
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            lastPersisted = transaction.persist(new BenchmarkFixture.Person("Ada", counter++, (long) counter));
            transaction.commit();
        }
    }

    /**
     * Closes and removes the database of one trial.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        database.close();
        BenchmarkFixture.delete(directory);
    }

    /**
     * Persists one object and commits it.
     *
     * @return the persisted object identity
     */
    @Benchmark
    public Oid persistOneObject() {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid oid = transaction.persist(new BenchmarkFixture.Person("Ada", counter++, (long) counter));
            transaction.commit();
            lastPersisted = oid;
            return oid;
        }
    }

    /**
     * Hydrates the last persisted object from a pinned snapshot.
     *
     * @return the hydrated object
     */
    @Benchmark
    public BenchmarkFixture.Person hydrateOneObject() {
        try (Session session = database.session(); ReadTransaction read = session.read()) {
            return read.get(lastPersisted, BenchmarkFixture.Person.class);
        }
    }
}
