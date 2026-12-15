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
import org.ozim.db.api.Session;
import org.ozim.db.api.WriteTransaction;

/**
 * The transaction family: the durable cost of committing and aborting.
 *
 * <p>The family measures the public commit path at the accepted net-mutation
 * sizes and the reservation cost of an aborted transaction. The benchmark makes
 * no performance assertion; it exists so a later release baseline has a
 * reproducible measurement.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class TransactionBenchmark {

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;
    private int counter;

    /**
     * Creates the database of one trial.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("transaction");
        database = BenchmarkFixture.open(directory, integrityMode);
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
     * Commits one net mutation.
     *
     * @return the committed object identity
     */
    @Benchmark
    public Oid commitOneMutation() {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid oid = transaction.persist(new BenchmarkFixture.Person("Ada", counter++, (long) counter));
            transaction.commit();
            return oid;
        }
    }

    /**
     * Commits ten net mutations.
     *
     * @return the committed object identities
     */
    @Benchmark
    public Oid[] commitTenMutations() {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid[] oids = new Oid[10];
            for (int index = 0; index < oids.length; index++) {
                oids[index] = transaction.persist(
                        new BenchmarkFixture.Person("Ada" + index, counter++, (long) counter));
            }
            transaction.commit();
            return oids;
        }
    }

    /**
     * Aborts a transaction that staged one net mutation.
     *
     * @return the discarded object identity
     */
    @Benchmark
    public Oid abortOneMutation() {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid oid = transaction.persist(new BenchmarkFixture.Person("Ghost", counter++, null));
            transaction.rollback();
            return oid;
        }
    }
}
