package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the ticket-27 resource, hostile-input, and deterministic-fuzz hardening
 * at the mutation-log fixture seam.
 *
 * <p>The fixture mutates valid encoded values, schema types, payloads, genesis
 * publication artifacts, and segment bytes under a fixed seed. A mutated input
 * may be rejected or may decode to a different complete value, but it must
 * never produce an unchecked exception, a partial result, or a re-encoding
 * that differs from the accepted bytes; a mutated segment must never be
 * modified by the read-only scan or report more commits than were seeded.
 * Named hostile cases pin the exact typed failure for overflow counts and
 * lengths and for nesting beyond the hard limit of 256.</p>
 */
class HardeningAcceptanceTest {

    @TempDir
    static Path directory;

    private static Map<IntegrityMode, ModulePathProcess.Result> result;

    @BeforeAll
    static void runFixture() throws Exception {
        result = LogFixtureModes.run("hardening", directory);
    }

    @Test
    void theFixtureEchoesTheModeItActuallyRan() {
        IntegrityModes.each(result, (mode, output) ->
                assertEquals(mode.name(), output.property("mode.name"),
                        "The fixture must recite the mode it ran in, never a silently defaulted one"));
    }

    @Test
    void mutatedValuesNeverEscapeTheTypedCodecFailureOrReEncodeDifferently() {
        IntegrityModes.each(result, (mode, output) -> {
            assertAtLeast(output, "fuzz.value.cases", 500);
            assertAtLeast(output, "fuzz.value.accepted", 1);
            assertAtLeast(output, "fuzz.value.rejected", 1);
            assertEquals("0", output.property("fuzz.value.unchecked"),
                    "Unchecked failure: " + output.property("fuzz.value.uncheckedExample"));
            assertEquals("0", output.property("fuzz.value.acceptedMismatch"));
            assertEquals("none", output.property("fuzz.value.uncheckedExample"));
            assertEquals("true", output.property("fuzz.deterministic"),
                    "The seeded fuzz outcome digest repeats byte-for-byte");
        });
    }

    @Test
    void mutatedSchemaTypesNeverEscapeTheTypedCodecFailureOrReEncodeDifferently() {
        IntegrityModes.each(result, (mode, output) -> {
            assertAtLeast(output, "fuzz.type.cases", 100);
            assertEquals("0", output.property("fuzz.type.unchecked"),
                    "Unchecked failure: " + output.property("fuzz.type.uncheckedExample"));
            assertEquals("0", output.property("fuzz.type.acceptedMismatch"));
            assertEquals("none", output.property("fuzz.type.uncheckedExample"));
        });
    }

    @Test
    void mutatedPayloadsNeverEscapeTheTypedCodecFailureOrPublishPartially() {
        IntegrityModes.each(result, (mode, output) -> {
            assertAtLeast(output, "fuzz.payload.cases", 100);
            assertAtLeast(output, "fuzz.payload.accepted", 1);
            assertEquals("0", output.property("fuzz.payload.unchecked"),
                    "Unchecked failure: " + output.property("fuzz.payload.uncheckedExample"));
            assertEquals("0", output.property("fuzz.payload.acceptedMismatch"));
            assertEquals("none", output.property("fuzz.payload.uncheckedExample"));
        });
    }

    @Test
    void mutatedPublicationArtifactsNeverEscapeTheTypedPublicationFailure() {
        IntegrityModes.each(result, (mode, output) -> {
            assertAtLeast(output, "fuzz.publication.cases", 100);
            assertEquals("0", output.property("fuzz.publication.unchecked"),
                    "Unchecked failure: " + output.property("fuzz.publication.uncheckedExample"));
            assertEquals("none", output.property("fuzz.publication.uncheckedExample"));
        });
    }

    @Test
    void mutatedSegmentsAreTypedOrScannedReadOnlyWithoutInventedCommits() {
        IntegrityModes.each(result, (mode, output) -> {
            int cases = number(output, "fuzz.log.cases");
            assertTrue(cases >= 100, "log fuzz cases: " + cases);
            assertEquals(cases, number(output, "fuzz.log.ok") + number(output, "fuzz.log.typed"),
                    "Every mutated segment either scans or fails with the typed log failure");
            assertEquals("0", output.property("fuzz.log.unchecked"),
                    "Unchecked failure: " + output.property("fuzz.log.uncheckedExample"));
            assertEquals("none", output.property("fuzz.log.uncheckedExample"));
            assertEquals("0", output.property("fuzz.log.commitsOutOfRange"),
                    "A scan never reports more commits than the two that were seeded");
            assertEquals("0", output.property("fuzz.log.mutatedByInspect"),
                    "The read-only scan never modifies the segment it scans");
        });
    }

    @Test
    void hostileContainerCountsAndLengthsFailBeforeAllocation() {
        IntegrityModes.each(result, (mode, output) -> {
            for (String key : new String[] {
                "count.array-overflow", "count.list-overflow", "count.set-overflow", "count.map-overflow",
                "count.array-beyond", "count.list-beyond", "count.set-beyond", "count.map-beyond",
                "length.string-overflow", "length.string-max", "length.string-beyond",
                "length.bytes-overflow", "length.enum-overflow", "length.opaque-id-overflow",
                "length.opaque-payload-overflow",
                "payload.index-field-count", "payload.checkpoint-schema-count",
                "payload.checkpoint-object-count", "payload.checkpoint-index-count"
            }) {
                assertEquals("LENGTH_OUT_OF_RANGE", output.property("hostile." + key), key);
            }
        });
    }

    @Test
    void nestingIsBoundedAt256OnEncodeAndDecodeForEveryContainerKind() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("ok", output.property("hostile.nesting.type256"));
            assertEquals("ok", output.property("hostile.nesting.value256"));
            for (String key : new String[] {
                "nesting.type257-array", "nesting.type257-list", "nesting.type257-optional",
                "nesting.type257-map-value", "nesting.encode-type257-list",
                "nesting.value257-array", "nesting.value257-list", "nesting.value257-optional",
                "nesting.value257-map-value", "nesting.encode-value257-optional"
            }) {
                assertEquals("NESTING_TOO_DEEP", output.property("hostile." + key), key);
            }
        });
    }

    @Test
    void hostileLogConfigurationIsRejectedBeforeAnySegmentExists() {
        IntegrityModes.each(result, (mode, output) -> {
            assertEquals("IllegalArgumentException", output.property("hostile.config.frame-too-large"));
            assertEquals("IllegalArgumentException", output.property("hostile.config.frame-too-small"));
        });
    }

    private static void assertAtLeast(ModulePathProcess.Result output, String key, int minimum) {
        int value = number(output, key);
        assertTrue(value >= minimum, key + " was " + value + ", expected at least " + minimum
                + ":\n" + output.output());
    }

    private static int number(ModulePathProcess.Result output, String key) {
        String value = output.property(key);
        assertTrue(value != null, "Missing property " + key + ":\n" + output.output());
        return Integer.parseInt(value);
    }
}
