package org.ozimdb.benchmarks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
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

/**
 * The crash-tail recovery: the cost of repairing a short final frame.
 *
 * <p>The tail is truncated before every measured invocation, so each measured
 * open performs the truncate, force, and recovery-abort sequence the crash
 * matrix requires. The truncation is untimed setup.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
public class CrashTailRecoveryBenchmark {

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path source;
    private Path database;

    /**
     * Builds the crash-tail fixture of one trial.
     */
    @Setup(Level.Trial)
    public void setUp() {
        source = BenchmarkFixture.createDirectory("crash-tail-source");
        try (Database seeded = BenchmarkFixture.open(source, integrityMode)) {
            RecoveryBenchmark.seed(seeded, 20);
        }
        database = RecoveryBenchmark.copy(source);
    }

    /**
     * Truncates the last frame before every measured invocation.
     */
    @Setup(Level.Invocation)
    public void truncate() {
        try (var segments = Files.list(database.resolve("mutations"))) {
            List<Path> files = segments.filter(path -> path.getFileName().toString().startsWith("segment-"))
                    .sorted()
                    .toList();
            Path segment = files.get(files.size() - 1);
            byte[] content = Files.readAllBytes(segment);
            try (FileChannel channel = FileChannel.open(segment, StandardOpenOption.WRITE)) {
                channel.truncate(content.length - 7L);
            }
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    /**
     * Removes the crash-tail fixture of one trial.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        BenchmarkFixture.delete(database);
        BenchmarkFixture.delete(source);
    }

    /**
     * Opens a database whose last frame is a short crash tail.
     *
     * @return the open database
     */
    @Benchmark
    public Database recoverCrashTail() {
        Database opened = BenchmarkFixture.open(database, integrityMode);
        opened.close();
        return opened;
    }
}
