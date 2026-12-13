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
 * Proves descriptor, binding, migration-path, and full-grammar object
 * payloads round-trip through the real mutation log and its read-only scan.
 *
 * <p>One committed transaction carries a descriptor+binding+paths define, a
 * binding-only rename define, a full-grammar descriptor define, and a
 * full-grammar object put; the scanned payloads must keep their contract
 * bytes and decode from the scan alone.</p>
 */
class CatalogPayloadLogRoundTripAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("codec-catalog-log", directory);
    }

    @Test
    void theCatalogTransactionScansCleanAndCommitted() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("true", output.property("roundtrip2.scan.clean"));
            assertEquals("8", output.property("roundtrip2.scan.records"));
            assertEquals("4", output.property("roundtrip2.scan.mutations"));
            assertEquals("2", output.property("roundtrip2.scan.committed"));
            assertEquals("SCHEMA_DEFINE", output.property("roundtrip2.record.1.type"));
            assertEquals("SCHEMA_DEFINE", output.property("roundtrip2.record.2.type"));
            assertEquals("OBJECT_PUT", output.property("roundtrip2.record.3.type"));
            assertEquals("COMMIT", output.property("roundtrip2.record.4.type"));
            assertEquals("SCHEMA_DEFINE", output.property("roundtrip2.record.6.type"));
        });
    }

    @Test
    void everyCatalogPayloadKeepsItsGoldenBytes() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals(CodecVectors.DESCRIPTOR_BINDING_PATHS_SCHEMA_DEFINE,
                    output.property("roundtrip2.record.1.payload"));
            assertEquals(CodecVectors.BINDING_ONLY_SCHEMA_DEFINE,
                    output.property("roundtrip2.record.6.payload"));
            assertEquals(CodecVectors.FULL_GRAMMAR_SCHEMA_DEFINE,
                    output.property("roundtrip2.record.2.payload"));
            assertEquals(CodecVectors.FULL_GRAMMAR_OBJECT_PUT,
                    output.property("roundtrip2.record.3.payload"));
        });
    }

    @Test
    void theScanReconstructsBindingsPathsAndObjects() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("true", output.property("roundtrip2.define.descriptor.present"));
            assertEquals("true", output.property("roundtrip2.define.binding.present"));
            assertEquals("absent", output.property("roundtrip2.define.binding.name"));
            assertEquals("2", output.property("roundtrip2.define.paths"));
            assertEquals("2", output.property("roundtrip2.define.path1.steps"));
            assertEquals("up-one", output.property("roundtrip2.define.path1.step0"));
            assertEquals("false", output.property("roundtrip2.rename.descriptor.present"));
            assertEquals("636f6d2e6578616d706c652e52656e616d6564",
                    output.property("roundtrip2.rename.binding.name"));
            assertEquals("5", output.property("roundtrip2.object.oid"));
            assertEquals("4", output.property("roundtrip2.object.fields"));
            assertEquals(
                    CodecVectors.FULL_GRAMMAR_OBJECT_PUT.substring(CodecVectors.OBJECT_PUT_BODY_OFFSET),
                    output.property("roundtrip2.object.body"));
        });
    }
}
