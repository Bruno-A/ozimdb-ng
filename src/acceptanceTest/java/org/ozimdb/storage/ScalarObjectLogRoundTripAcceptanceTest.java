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
 * Proves one scalar object round-trips through the version-1 mutation log and
 * the read-only scan unchanged.
 *
 * <p>The fixture writes a descriptor, an object, and its deletion as two
 * committed transactions, closes the log, then re-reads it with
 * {@code MutationLog.inspect}. The scanned payloads must be byte-identical to
 * the contract literals, and decoding them from the scan alone must reconstruct
 * the same descriptor and object.</p>
 */
class ScalarObjectLogRoundTripAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-log-roundtrip", directory);
    }

    @Test
    void theReadOnlyScanIsCleanAndReportsTheCommittedIdentity() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("true", output.property("roundtrip.scan.clean"));
            assertEquals("7", output.property("roundtrip.scan.records"));
            assertEquals("3", output.property("roundtrip.scan.mutations"));
            assertEquals("2", output.property("roundtrip.scan.committed"));
            assertEquals("2", output.property("roundtrip.scan.transactionHighWater"));
            assertEquals("1", output.property("roundtrip.scan.oidHighWater"));
        });

    }

    @Test
    void theScanTraversesTheTwoTransactionsInOrder() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("TRANSACTION_BEGIN", output.property("roundtrip.record.0.type"));
            assertEquals("SCHEMA_DEFINE", output.property("roundtrip.record.1.type"));
            assertEquals("OBJECT_PUT", output.property("roundtrip.record.2.type"));
            assertEquals("COMMIT", output.property("roundtrip.record.3.type"));
            assertEquals("TRANSACTION_BEGIN", output.property("roundtrip.record.4.type"));
            assertEquals("OBJECT_DELETE", output.property("roundtrip.record.5.type"));
            assertEquals("COMMIT", output.property("roundtrip.record.6.type"));
        });

    }

    @Test
    void everyScannedMutationPayloadKeepsItsGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.SIMPLE_SCHEMA_DEFINE, output.property("roundtrip.record.1.payload"));
            assertEquals(CodecVectors.SIMPLE_OBJECT_PUT, output.property("roundtrip.record.2.payload"));
            assertEquals(CodecVectors.OBJECT_DELETE, output.property("roundtrip.record.5.payload"));
        });

    }

    @Test
    void theScanReconstructsTheDescriptorWithoutRederivingAByte() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("3", output.property("roundtrip.decoded.classId"));
            assertEquals("1", output.property("roundtrip.decoded.schemaVersion"));
            assertEquals("2", output.property("roundtrip.decoded.fields"));
            assertEquals(CodecVectors.SIMPLE_SCHEMA_DEFINE.substring(CodecVectors.SCHEMA_DEFINE_BODY_OFFSET),
                    output.property("roundtrip.decoded.body"));
        });

    }

    @Test
    void theScanReconstructsTheObjectWithoutChangingIt() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("roundtrip.decoded.oid"));
            assertEquals("3", output.property("roundtrip.decoded.classId.object"));
            assertEquals("1", output.property("roundtrip.decoded.schemaVersion.object"));
            assertEquals("2", output.property("roundtrip.decoded.fields.object"));
            assertEquals("7:050000000178", output.property("roundtrip.decoded.field0"));
            assertEquals("9:0101", output.property("roundtrip.decoded.field1"));
            assertEquals(CodecVectors.SIMPLE_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                    output.property("roundtrip.decoded.object.body"));
        });

    }

    @Test
    void theScanReconstructsTheDeletion() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("roundtrip.decoded.delete.oid"));
            assertEquals("3", output.property("roundtrip.decoded.delete.classId"));
            assertEquals("1", output.property("roundtrip.decoded.delete.schemaVersion"));
        });

    }

    @Test
    void theWholeScenarioFitsInOneSegment() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("1", output.property("segment.count"));
        });

    }
}
