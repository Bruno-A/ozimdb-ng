package org.ozimdb.benchmarks;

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
import org.ozim.db.api.Session;
import org.ozim.db.api.TransactionId;
import org.ozim.db.api.WriteTransaction;
import org.ozim.db.api.history.HistoricalState;
import org.ozim.db.api.history.HistoryTarget;
import org.ozim.db.api.history.OfflineHistory;
import org.ozim.db.api.integrity.VerificationReport;
import org.ozim.db.api.integrity.VerificationStatus;

/**
 * The offline-history family: verified open, reconstruction, and export.
 *
 * <p>The trial database closes with two commits: transaction 1 registers the
 * shared fixture object and persists twenty people, transaction 2 persists
 * five more. Every operation reopens the source through
 * {@code OfflineHistory}, so the measured cost includes the complete
 * full-history verification the offline facade performs before returning an
 * operation. Every operation validates its logical digest; no performance
 * value is asserted.</p>
 */
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MILLISECONDS)
@State(Scope.Benchmark)
public class OfflineHistoryBenchmark {

    private static final int FIRST_TRANSACTION_OBJECTS = 20;
    private static final long FIRST_TRANSACTION_AGE_SUM = 190L;

    /** The integrity mode this trial runs under; varied by the Full bundle. */
    @Param({"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"})
    public String integrityMode;

    private Path directory;

    /**
     * Builds the closed trial database and verifies the operation digests.
     */
    @Setup(Level.Trial)
    public void setUp() {
        directory = BenchmarkFixture.createDirectory("offline-history");
        try (Database database = BenchmarkFixture.open(directory, integrityMode)) {
            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                transaction.schemas().register(BenchmarkFixture.personDefinition());
                for (int index = 0; index < FIRST_TRANSACTION_OBJECTS; index++) {
                    transaction.persist(new BenchmarkFixture.Person("Ada" + index, index, null));
                }
                transaction.commit();
            }
            try (Session session = database.session(); WriteTransaction transaction = session.write()) {
                for (int index = 0; index < 5; index++) {
                    transaction.persist(new BenchmarkFixture.Person("Bob" + index, 100 + index, null));
                }
                transaction.commit();
            }
        }
        if (verifyOpen() != 2L || reconstructFirstTransaction() != FIRST_TRANSACTION_AGE_SUM
                || exportFirstTransaction() <= 0L) {
            throw new IllegalStateException("Unexpected offline-history digest in setup");
        }
    }

    /**
     * Removes the trial database.
     */
    @TearDown(Level.Trial)
    public void tearDown() {
        BenchmarkFixture.delete(directory);
    }

    /**
     * Opens the source offline, which verifies the complete history.
     *
     * @return the verified transaction count
     */
    @Benchmark
    public long verifyOpen() {
        try (OfflineHistory history = OfflineHistory.open(directory, BenchmarkFixture.offlineOptions(integrityMode))) {
            VerificationReport report = history.verificationReport();
            if (report.status() != VerificationStatus.VALID || report.counts().transactions() != 2L) {
                throw new IllegalStateException("Unexpected verification digest: " + report.status());
            }
            return report.counts().transactions();
        }
    }

    /**
     * Reconstructs transaction 1 from the verified source.
     *
     * @return the sum of the reconstructed ages
     */
    @Benchmark
    public long reconstructFirstTransaction() {
        try (OfflineHistory history = OfflineHistory.open(directory, BenchmarkFixture.offlineOptions(integrityMode))) {
            HistoricalState state = history.reconstruct(
                    HistoryTarget.atTransaction(TransactionId.of(1)));
            if (state.objects().size() != FIRST_TRANSACTION_OBJECTS) {
                throw new IllegalStateException("Unexpected reconstructed object count: "
                        + state.objects().size());
            }
            long sum = state.objects().values().stream()
                    .mapToLong(object -> ageOf(object))
                    .sum();
            if (sum != FIRST_TRANSACTION_AGE_SUM) {
                throw new IllegalStateException("Unexpected reconstructed age sum: " + sum);
            }
            return sum;
        }
    }

    /**
     * Exports transaction 1 to a fresh file and removes it again.
     *
     * @return the exported document size in bytes
     */
    @Benchmark
    public long exportFirstTransaction() {
        Path parent = BenchmarkFixture.createDirectory("offline-export");
        try {
            Path output = parent.resolve("export.json");
            try (OfflineHistory history = OfflineHistory.open(directory, BenchmarkFixture.offlineOptions(integrityMode))) {
                history.export(output, HistoryTarget.atTransaction(TransactionId.of(1)));
            }
            long size = Files.size(output);
            if (size <= 0L) {
                throw new IllegalStateException("Exported document is empty");
            }
            return size;
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        } finally {
            BenchmarkFixture.delete(parent);
        }
    }

    private static long ageOf(org.ozim.db.api.schema.IRObject object) {
        // The reconstructed values are class-independent IR objects keyed by
        // field id; the fixture registers name, age, score as fields 1, 2, 3.
        org.ozim.db.api.schema.IRValue value =
                object.fields().get(org.ozim.db.api.schema.FieldId.of(2));
        return value instanceof org.ozim.db.api.schema.IRValue.IntegralValue integral
                ? integral.value()
                : -1L;
    }
}
