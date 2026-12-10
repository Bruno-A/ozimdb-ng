package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.buildsupport.CrashMatrixLedger;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the Durable Core crash matrix in every Integrity Mode.
 *
 * <p>The runner drives the real engine through the deterministic fault driver
 * and keeps the evidence record the crash matrix requires: the durable
 * operation ordering, the visible and durable images of the injected boundary,
 * the caller outcome, the poison state, the recovered committed prefix, the
 * allocator high-waters, and the artifact inventory. Every applicable row runs
 * in all three Integrity Modes, and the coverage ledger records every cell, so
 * a skipped or sampled cell fails the gate.</p>
 */
class CrashMatrixAcceptanceTest {

    private static final List<String> MODES = List.of("NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN");

    private static final List<CrashMatrixCase> CASES = List.of(
            new CrashMatrixCase(
                    "tx-begin-force-before",
                    "TX-00",
                    "A reservation whose force fails is durable but unproved",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "BEFORE_FORCE",
                            "case.fault.0.mode", "BEFORE",
                            "case.fault.0.visible", "UNCHANGED",
                            "case.fault.0.durable", "UNCHANGED",
                            "case.fault.0.artifact", "segment-0000000000000001.log",
                            "case.recovered.snapshot", "0",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "0",
                            "commits", "0",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tx-begin-partial",
                    "TX-00",
                    "A reservation that was never written completely consumes no identity",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.fault.0.visible", "PARTIAL",
                            "case.fault.0.durable", "PARTIAL,UNCHANGED",
                            "case.recovered.snapshot", "0",
                            "case.recovered.nextTransaction", "1",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "0",
                            "mutations", "0",
                            "commits", "0",
                            "aborts", "0",
                            "partial", "true")),
            new CrashMatrixCase(
                    "tx-mutation-partial",
                    "TX-02",
                    "A partially written mutation leaves a recoverable crash tail",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.recovered.snapshot", "0",
                            "case.recovered.object", "absent",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "1",
                            "commits", "0",
                            "aborts", "0",
                            "partial", "true")),
            new CrashMatrixCase(
                    "tx-precommit-force-before",
                    "TX-03",
                    "No commit record is written before every mutation-bearing segment is forced",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "BEFORE_FORCE",
                            "case.fault.0.mode", "BEFORE",
                            "case.recovered.snapshot", "0",
                            "case.recovered.object", "absent",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "0",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tx-commit-partial",
                    "TX-04",
                    "A short final commit record is an uncommitted tail",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.recovered.snapshot", "0",
                            "case.recovered.object", "absent",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "0",
                            "aborts", "0",
                            "partial", "true")),
            new CrashMatrixCase(
                    "tx-commit-force-after",
                    "TX-05",
                    "An ambiguous commit force is reconciled by the next open",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_FORCE",
                            "case.fault.0.mode", "AFTER",
                            "case.fault.0.visible", "COMPLETE",
                            "case.fault.0.durable", "COMPLETE",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tx-publication-after",
                    "TX-06",
                    "A commit that is durable but not published is reconciled by the next open",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.poison", "poisoned",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_COMMIT_PUBLICATION",
                            "case.fault.0.mode", "AFTER",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tx-rollback",
                    "TX-08",
                    "An explicit rollback leaves one durable reason-1 abort and applies no mutation",
                    evidence(
                            "case.outcome", "success",
                            "case.poison", "none",
                            "case.faults", "0",
                            "case.recovered.snapshot", "0",
                            "case.recovered.object", "absent",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "0",
                            "commits", "0",
                            "aborts", "1",
                            "abortReasons", "1",
                            "abortCounts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tx-empty",
                    "TX-09",
                    "An empty transaction is rejected and resolved by a forced reason-1 abort",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "EMPTY_TRANSACTION",
                            "case.poison", "none",
                            "case.faults", "0",
                            "case.recovered.snapshot", "0",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "0",
                            "commits", "0",
                            "aborts", "1",
                            "abortReasons", "1",
                            "abortCounts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "cp-checkpoint-write-partial",
                    "CP-02",
                    "A partially written checkpoint never becomes an authoritative generation",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "cp-manifest-move-after",
                    "CP-07",
                    "A manifest replacement that took effect leaves a complete authoritative pair",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_ATOMIC_MOVE",
                            "case.fault.0.mode", "AFTER",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "cp-pinned-reader",
                    "CP-09",
                    "A failed checkpoint publication never invalidates a pinned read snapshot",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.pinned.snapshot", "1",
                            "case.pinned.read", "Ada",
                            "case.poison", "poisoned",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "tl-repeated-repair",
                    "TL-08",
                    "A repair that fails is repeated by the next open and stays repeatable",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.faults", "1",
                            "case.fault.0.event", "AFTER_PARTIAL_WRITE",
                            "case.fault.0.mode", "PARTIAL",
                            "case.repair.outcome", "failure",
                            "case.repair.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.recovered.snapshot", "0",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "2",
                            "mutations", "1",
                            "commits", "0",
                            "aborts", "2",
                            "abortReasons", "2,1",
                            "abortCounts", "1,0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "ls-active-transaction",
                    "LS-01",
                    "A close with an active transaction is refused and retains the lease",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "ACTIVE_TRANSACTIONS",
                            "case.faults", "0",
                            "case.recovered.snapshot", "0",
                            "case.recovered.object", "absent",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "1",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "0",
                            "commits", "0",
                            "aborts", "1",
                            "abortReasons", "1",
                            "abortCounts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "ls-lock-retained",
                    "LS-02",
                    "A normal close releases the lease and retains the lock artifact",
                    evidence(
                            "case.outcome", "success",
                            "case.close", "ok",
                            "case.faults", "0",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "ls-unlock-failure",
                    "LS-06",
                    "A lease release that cannot be proved reports CLOSE_FAILED",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "CLOSE_FAILED",
                            "case.close", "failed",
                            "case.close.code", "CLOSE_FAILED",
                            "case.faults", "2",
                            "case.fault.0.event", "BEFORE_LOCK_RELEASE",
                            "case.fault.0.mode", "BEFORE",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")),
            new CrashMatrixCase(
                    "rc-confirmation-failure",
                    "RC-09",
                    "A failed durability-confirmation barrier returns no handle",
                    evidence(
                            "case.outcome", "failure",
                            "case.code", "UNKNOWN_PUBLICATION_OUTCOME",
                            "case.faults", "1",
                            "case.fault.0.event", "BEFORE_FORCE",
                            "case.fault.0.mode", "BEFORE",
                            "case.fault.0.artifact", "segment-0000000000000001.log",
                            "case.recovered.snapshot", "1",
                            "case.recovered.object", "visible",
                            "case.recovered.nextTransaction", "2",
                            "case.recovered.nextOid", "2",
                            "case.lockRetained", "true"),
                    log(
                            "begins", "1",
                            "mutations", "2",
                            "commits", "1",
                            "aborts", "0",
                            "partial", "false")));

    @TempDir
    static Path workspace;

    @Test
    void everyCrashMatrixRowRunsInEveryIntegrityMode() throws Exception {
        List<String> failures = new ArrayList<>();
        List<Map<String, Object>> cells = new ArrayList<>();
        for (CrashMatrixCase matrixCase : CASES) {
            for (String mode : MODES) {
                Path cell = workspace.resolve(matrixCase.id()).resolve(mode);
                Files.createDirectories(cell);
                try {
                    ModulePathProcess.Result result = CrashMatrixFixture.run(cell, mode, matrixCase.id(), "run");
                    if (result.exitCode() != 0) {
                        failures.add(matrixCase.id() + " in " + mode + " failed:\n" + result.output());
                        continue;
                    }
                    if (!"true".equals(result.property("scenario.ok"))) {
                        failures.add(matrixCase.id() + " in " + mode + " did not complete:\n" + result.output());
                        continue;
                    }
                    failures.addAll(assertCell(matrixCase, mode, result));
                    cells.add(cell(matrixCase, mode, result));
                } catch (IOException exception) {
                    failures.add(matrixCase.id() + " in " + mode + " could not run: " + exception);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    failures.add(matrixCase.id() + " in " + mode + " was interrupted");
                }
            }
        }
        writeLedger(cells);

        assertEquals(
                CASES.size() * MODES.size(),
                cells.size(),
                "Every applicable crash-matrix row runs in every Integrity Mode; no cell may be skipped");
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private static List<String> assertCell(CrashMatrixCase matrixCase, String mode, ModulePathProcess.Result result) {
        List<String> failures = new ArrayList<>();
        for (Map.Entry<String, String> expectation : matrixCase.evidence().entrySet()) {
            String actual = result.property(expectation.getKey());
            if (!expectation.getValue().equals(actual)) {
                failures.add(matrixCase.id() + " in " + mode + ": " + expectation.getKey()
                        + " is " + actual + " but the matrix requires " + expectation.getValue());
            }
        }
        DurableLog log = durableLog(result);
        for (Map.Entry<String, String> expectation : matrixCase.log().entrySet()) {
            String actual = log.value(expectation.getKey());
            if (!expectation.getValue().equals(actual)) {
                failures.add(matrixCase.id() + " in " + mode + ": the durable log " + expectation.getKey()
                        + " is " + actual + " but the matrix requires " + expectation.getValue()
                        + " (" + log + ")");
            }
        }
        String operations = result.property("case.operations");
        assertNotNull(operations, matrixCase.id() + " records the durable-operation ordering");
        if (operations == null || operations.isBlank() || "none".equals(operations)) {
            failures.add(matrixCase.id() + " in " + mode + " records no durable-operation ordering");
        }
        String artifacts = result.property("case.artifacts");
        if (artifacts == null || artifacts.isBlank()) {
            failures.add(matrixCase.id() + " in " + mode + " records no artifact inventory");
        }
        return failures;
    }

    private static DurableLog durableLog(ModulePathProcess.Result result) {
        int segments = Integer.parseInt(result.property("case.segments"));
        int begins = 0;
        int mutations = 0;
        int commits = 0;
        int aborts = 0;
        boolean partial = false;
        List<Integer> reasons = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (int index = 0; index < segments; index++) {
            SegmentView view = SegmentView.parseLenient(
                    LogBytes.unhex(result.property("case.segment." + index + ".hex")));
            partial = partial || view.partialTail();
            for (SegmentView.Frame frame : view.frames()) {
                if (frame.isBegin()) {
                    begins++;
                } else if (frame.isCommit()) {
                    commits++;
                } else if (frame.isAbort()) {
                    aborts++;
                    byte[] payload = frame.payload();
                    reasons.add(LogBytes.u8(payload, 4));
                    counts.add((int) LogBytes.u32(payload, 6));
                } else {
                    mutations++;
                }
            }
        }
        return new DurableLog(begins, mutations, commits, aborts, reasons, counts, partial);
    }

    private static Map<String, Object> cell(CrashMatrixCase matrixCase, String mode, ModulePathProcess.Result result) {
        Map<String, Object> cell = new LinkedHashMap<>();
        cell.put("row", matrixCase.row());
        cell.put("case", matrixCase.id());
        cell.put("description", matrixCase.description());
        cell.put("integrityMode", mode);
        cell.put("outcome", result.property("case.outcome"));
        cell.put("code", result.property("case.code"));
        cell.put("poisonState", result.property("case.poison"));
        cell.put("recoveredSnapshot", result.property("case.recovered.snapshot"));
        cell.put("recoveredNextTransaction", result.property("case.recovered.nextTransaction"));
        cell.put("recoveredNextOid", result.property("case.recovered.nextOid"));
        cell.put("injectedBoundary", result.property("case.fault.0.event"));
        cell.put("injectionMode", result.property("case.fault.0.mode"));
        cell.put("visibleState", result.property("case.fault.0.visible"));
        cell.put("durableStates", result.property("case.fault.0.durable"));
        cell.put("artifactInventory", result.property("case.artifacts"));
        cell.put("durableOperationOrdering", result.property("case.operations"));
        return cell;
    }

    private static void writeLedger(List<Map<String, Object>> cells) throws IOException {
        Map<String, List<CrashMatrixLedger.CaseCoverage>> rows = new LinkedHashMap<>();
        for (Map<String, Object> cell : cells) {
            String row = String.valueOf(cell.get("row"));
            String name = String.valueOf(cell.get("case"));
            List<CrashMatrixLedger.CaseCoverage> cases = rows.computeIfAbsent(row, key -> new ArrayList<>());
            CrashMatrixLedger.CaseCoverage coverage = cases.stream()
                    .filter(candidate -> candidate.name().equals(name))
                    .findFirst()
                    .orElse(null);
            List<String> modes = coverage == null ? new ArrayList<>() : new ArrayList<>(coverage.modes());
            if (!modes.contains(String.valueOf(cell.get("integrityMode")))) {
                modes.add(String.valueOf(cell.get("integrityMode")));
            }
            if (coverage == null) {
                cases.add(new CrashMatrixLedger.CaseCoverage(
                        name, String.valueOf(cell.get("description")), modes));
            } else {
                cases.set(cases.indexOf(coverage), new CrashMatrixLedger.CaseCoverage(
                        coverage.name(), coverage.description(), modes));
            }
        }
        CrashMatrixLedger.write(
                evidenceDirectory().resolve("crash-matrix-ledger.json"),
                MODES,
                rows,
                cells);
    }

    private static Path evidenceDirectory() {
        return Path.of(System.getProperty("ozimdb.evidenceDirectory", "build/evidence"));
    }

    private static Map<String, String> evidence(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            map.put(pairs[index], pairs[index + 1]);
        }
        return map;
    }

    private static Map<String, String> log(String... pairs) {
        return evidence(pairs);
    }


    /**
     * One crash-matrix case and the evidence the matrix requires of it.
     *
     * @param id the case identifier the fixture knows
     * @param row the crash-matrix row the case covers
     * @param description what the case proves
     * @param evidence the reported evidence the fixture must print
     * @param log the durable mutation-log structure the case must leave
     */
    private record CrashMatrixCase(
            String id, String row, String description, Map<String, String> evidence, Map<String, String> log) {
    }

    /**
     * The decoded durable mutation log of one case.
     *
     * @param begins the number of complete reservation records
     * @param mutations the number of complete mutation frames
     * @param commits the number of complete commit records
     * @param aborts the number of complete abort records
     * @param reasons the abort reasons in order
     * @param counts the retained mutation counts of the abort records
     * @param partial whether the segment ends with an incomplete frame
     */
    private record DurableLog(
            int begins,
            int mutations,
            int commits,
            int aborts,
            List<Integer> reasons,
            List<Integer> counts,
            boolean partial) {

        String value(String key) {
            return switch (key) {
                case "begins" -> Integer.toString(begins);
                case "mutations" -> Integer.toString(mutations);
                case "commits" -> Integer.toString(commits);
                case "aborts" -> Integer.toString(aborts);
                case "abortReasons" -> reasons.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
                case "abortCounts" -> counts.stream().map(String::valueOf).reduce((a, b) -> a + "," + b).orElse("");
                case "partial" -> Boolean.toString(partial);
                default -> "unknown";
            };
        }
    }
}
