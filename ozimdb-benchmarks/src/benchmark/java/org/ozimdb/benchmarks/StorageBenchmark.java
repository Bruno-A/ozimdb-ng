package org.ozimdb.benchmarks;

import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.AuxCounters;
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
import org.ozim.db.test.support.storage.EngineSeamInjection;
import org.ozim.db.test.support.storage.SeamTrace;

/**
 * The storage family: the durable barriers of a committed transaction.
 *
 * <p>The family measures the commit latency of the public API and reports the
 * durable barriers the commit needed: the writes, the forces, the directory
 * synchronizations, and the atomic replacements. The recording seam is the
 * narrow test-support control the benchmark decision allows; no public API
 * changes and no performance assertion.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Benchmark)
public class StorageBenchmark {

    /**
     * The durable barriers one measured commit performed.
     */
    @AuxCounters(AuxCounters.Type.EVENTS)
    @State(Scope.Thread)
    public static class Barriers {

        /** The durable writes of the measured commits. */
        public long writes;

        /** The durable forces of the measured commits. */
        public long forces;

        /** The directory synchronizations of the measured commits. */
        public long directorySynchronizations;

        /** The atomic replacements of the measured commits. */
        public long atomicMoves;
    }

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;
    private Database database;
    private SeamTrace trace;
    private int counter;

    /**
     * Creates the database of one trial and starts the durable-operation trace.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("storage");
        trace = EngineSeamInjection.record();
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
     * Commits one transaction and counts its durable barriers.
     *
     * @param barriers the barrier counters of the measured commits
     * @return the number of durable operations the commit performed
     */
    @Benchmark
    public long commitOneMutation(Barriers barriers) {
        barriers.writes = 0;
        barriers.forces = 0;
        barriers.directorySynchronizations = 0;
        barriers.atomicMoves = 0;
        int before = trace.size();
        try (Session session = database.session(); WriteTransaction transaction = session.write()) {
            transaction.schemas().register(BenchmarkFixture.personDefinition());
            Oid oid = transaction.persist(new BenchmarkFixture.Person("Ada", counter++, null));
            transaction.commit();
        }
        int after = trace.size();
        for (int index = before; index < after; index++) {
            switch (trace.kind(index)) {
                case "WRITE" -> barriers.writes++;
                case "FORCE" -> barriers.forces++;
                case "SYNC_DIRECTORY" -> barriers.directorySynchronizations++;
                case "ATOMIC_MOVE" -> barriers.atomicMoves++;
                default -> {
                    // The remaining operations carry no durable barrier.
                }
            }
        }
        return after - before;
    }
}
