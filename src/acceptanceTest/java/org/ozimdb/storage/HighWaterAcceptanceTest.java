package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the allocator and current-state high-water semantics.
 *
 * <p>A durable reservation consumes its transaction identity permanently, while
 * an OID or Index ID that was only provisionally allocated in an aborted
 * transaction may be reused because it was never a committed identity.</p>
 */
class HighWaterAcceptanceTest {

    @TempDir
    static Path directory;

    private static ModulePathProcess.Result result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModule.run("highwater", directory);
    }

    @Test
    void aDurableReservationConsumesItsTransactionIdentity() {
        assertEquals("1", result.property("transactions.first"), "The first reserved identity is 1");
        assertEquals("2", result.property("transactions.second"),
                "The aborted identity is never reused, so the next reservation is 2");
        assertEquals("2", result.property("transactions.highWater"),
                "A durable reservation advances the transaction high-water immediately");
        assertEquals("0", result.property("transactions.committed"),
                "An aborted reservation never changes the committed transaction identity");
    }

    @Test
    void anOidAllocatedOnlyInAnAbortedTransactionMayBeReused() {
        assertEquals("1", result.property("oids.reused"), "The first provisional OID is 1");
        assertEquals("1", result.property("oids.committed"),
                "The next transaction may reuse the OID that was never committed");
        assertEquals("1", result.property("oids.highWater"),
                "Only the committed OID advances the OID high-water");
        assertEquals("2", result.property("oids.next"), "Committed OIDs are never recycled");
    }

    @Test
    void aDroppedIndexNeverLowersTheIndexHighWater() {
        assertEquals("1", result.property("indexes.defined"), "The first committed Index ID is 1");
        assertEquals("1", result.property("indexes.afterDrop"),
                "An index drop never lowers the committed Index ID high-water");
        assertEquals("2", result.property("indexes.next"), "A committed Index ID is never reused");
    }
}
