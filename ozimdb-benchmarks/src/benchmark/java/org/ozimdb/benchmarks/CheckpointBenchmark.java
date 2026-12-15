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
import org.ozim.db.test.support.storage.CheckpointControl;
import org.ozim.db.test.support.storage.EngineCheckpointControl;

/**
 * The checkpoint family: the cost of publishing an immutable generation.
 *
 * <p>The family measures the capture and the atomic publication of one
 * checkpoint generation. The deterministic checkpoint control is the narrow
 * test-support trigger the benchmark decision allows; no public API changes.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
public class CheckpointBenchmark {

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;
    private CheckpointControl control;
    private int counter;

    /**
     * Creates the database and the checkpoint control of one trial.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("checkpoint");
        control = EngineCheckpointControl.install(1000);
        database = BenchmarkFixture.open(directory, integrityMode);
    }

    /**
     * Closes and removes the database of one trial.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        control.close();
        database.close();
        BenchmarkFixture.delete(directory);
    }

    /**
     * Commits one transaction and publishes one checkpoint generation.
     *
     * @return the committed object identity
     */
    @Benchmark
    public Oid commitAndCheckpoint() {
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid oid = transaction.persist(new BenchmarkFixture.Person("Ada", counter++, null));
            transaction.commit();
            control.requestAndAwait();
            return oid;
        }
    }

    /**
     * Publishes one checkpoint generation over an unchanged state.
     *
     * @return the number of committed objects the published generation covers
     */
    @Benchmark
    public int checkpointOnly() {
        control.requestAndAwait();
        return counter;
    }
}
