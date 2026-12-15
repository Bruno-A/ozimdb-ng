package org.ozimdb.benchmarks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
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
 * The recovery family: the cost of reopening a database.
 *
 * <p>The family measures an open that replays the Mutation Log after the
 * authoritative checkpoint and an open whose authoritative checkpoint is the
 * head. Every fixture is built in the untimed setup, so the measured operation
 * is the open itself.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
public class RecoveryBenchmark {

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path checkpointOnly;
    private Path replayed;
    private Path source;

    /**
     * Builds the two recovery fixtures of one trial.
     */
    @Setup(Level.Trial)
    public void setUp() {
        source = BenchmarkFixture.createDirectory("recovery-source");
        try (CheckpointControl control = EngineCheckpointControl.install(1000);
                Database database = BenchmarkFixture.open(source, integrityMode)) {
            seed(database, 20);
            replayed = copy(source);
            control.requestAndAwait();
        }
        checkpointOnly = copy(source);
    }

    /**
     * Removes the recovery fixtures of one trial.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        BenchmarkFixture.delete(checkpointOnly);
        BenchmarkFixture.delete(replayed);
        BenchmarkFixture.delete(source);
    }

    /**
     * Opens a database whose authoritative checkpoint is behind the head.
     *
     * @return the open database
     */
    @Benchmark
    public Database openWithReplay() {
        Database database = BenchmarkFixture.open(replayed, integrityMode);
        database.close();
        return database;
    }

    /**
     * Opens a database whose authoritative checkpoint is the head.
     *
     * @return the open database
     */
    @Benchmark
    public Database openCheckpointOnly() {
        Database database = BenchmarkFixture.open(checkpointOnly, integrityMode);
        database.close();
        return database;
    }

    static void seed(Database database, int transactions) {
        for (int index = 0; index < transactions; index++) {
            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                transaction.schemas().register(BenchmarkFixture.personDefinition());
                Oid oid = transaction.persist(new BenchmarkFixture.Person("Ada" + index, index, null));
                transaction.commit();
            }
        }
    }

    static Path copy(Path directory) {
        try {
            Path target = BenchmarkFixture.createDirectory("recovery-case");
            Path destination = target.resolve("database");
            Files.createDirectories(destination);
            try (var entries = Files.walk(directory)) {
                for (Path source : entries.toList()) {
                    Path relative = directory.relativize(source);
                    Path copy = destination.resolve(relative.toString());
                    if (Files.isDirectory(source)) {
                        Files.createDirectories(copy);
                    } else {
                        Files.createDirectories(copy.getParent());
                        Files.copy(source, copy);
                    }
                }
            }
            return destination;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
