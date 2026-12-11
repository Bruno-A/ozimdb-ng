package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the allocator and current-state high-water semantics.
 *
 * <p>A durable reservation consumes its transaction identity permanently, while
 * an OID or Index ID that was only provisionally allocated in an aborted
 * transaction may be reused because it was never a committed identity. The
 * fixture takes the Integrity Mode under test, so the allocator proves the same
 * outcome in all three modes.</p>
 */
class HighWaterAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("highwater", directory);
    }

    @Test
    void aDurableReservationConsumesItsTransactionIdentity() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("transactions.first"),
                    "The first reserved identity is 1 in " + mode);
            assertEquals("2", output.property("transactions.second"),
                    "The aborted identity is never reused, so the next reservation is 2 in " + mode);
            assertEquals("2", output.property("transactions.highWater"),
                    "A durable reservation advances the transaction high-water immediately in " + mode);
            assertEquals("0", output.property("transactions.committed"),
                    "An aborted reservation never changes the committed transaction identity in " + mode);
        });
    }

    @Test
    void anOidAllocatedOnlyInAnAbortedTransactionMayBeReused() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("oids.reused"),
                    "The first provisional OID is 1 in " + mode);
            assertEquals("1", output.property("oids.committed"),
                    "The next transaction may reuse the OID that was never committed in " + mode);
            assertEquals("1", output.property("oids.highWater"),
                    "Only the committed OID advances the OID high-water in " + mode);
            assertEquals("2", output.property("oids.next"),
                    "Committed OIDs are never recycled in " + mode);
        });
    }

    @Test
    void aDroppedIndexNeverLowersTheIndexHighWater() {
        LogFixtureModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("indexes.defined"),
                    "The first committed Index ID is 1 in " + mode);
            assertEquals("1", output.property("indexes.afterDrop"),
                    "An index drop never lowers the committed Index ID high-water in " + mode);
            assertEquals("2", output.property("indexes.next"),
                    "A committed Index ID is never reused in " + mode);
        });
    }
}
