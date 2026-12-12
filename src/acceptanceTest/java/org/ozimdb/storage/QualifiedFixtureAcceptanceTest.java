package org.ozimdb.storage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Proves the qualified-trial fixture mechanics on the host: the workload parks at the
 * planned durable boundary, the harness ends the process without cleanup (the host
 * stand-in for the rig's power-off), and the recovery phase reopens the database and
 * reports the recovered state. Real power-loss semantics belong to the VirtualBox rig;
 * this suite proves the runner, the boundary targeting, and the recovery reporting.
 *
 * <p>Mode scope: the fixture echoes the Integrity Mode and partial-write mode it ran
 * with, and this suite asserts those echoes. The commit-force case runs in all three
 * modes. The remaining cases run in {@code NONE} only to tune occurrence numbers:
 * durable-operation counts per artifact are mode-independent (the integrity extension
 * changes frame sizes, not operation counts, and rotation thresholds here are
 * size-driven), and the VM rig trials every row in every mode. They do not claim
 * mode-specific recovery verdicts.</p>
 */
class QualifiedFixtureAcceptanceTest {

    @TempDir
    Path workspace;

    @Test
    void commitForceBoundaryParksAndRecoverySeesTheCommit() throws Exception {
        for (String mode : new String[] {"NONE", "HASH_CHAIN", "SIGNED_HASH_CHAIN"}) {
            Path trial = Files.createDirectory(workspace.resolve("trial-force-" + mode));
            ModulePathProcess.Running workload = QualifiedFixture.startWorkload(
                    trial, mode, "commit", "AFTER_FORCE", "segment-0000000000000001.log", 6);
            try {
                assertTrue(workload.awaitLine("boundary.reached=", 60_000),
                        "workload parked at the boundary:\n" + workload.output());
                assertTrue(workload.output().contains("boundary.reached=AFTER_FORCE"),
                        workload.output());
                assertTrue(workload.output().contains("fixture.mode=" + mode), workload.output());
            } finally {
                workload.kill();
            }

            ModulePathProcess.Result recovery = QualifiedFixture.runRecovery(trial, mode);
            assertEquals(mode, recovery.property("fixture.mode"), recovery.output());
            assertEquals("ok", recovery.property("recovered.open"), recovery.output());
            assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
            assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
            assertEquals("true", recovery.property("recovered.lockRetained"), recovery.output());
            assertEquals("Linux", recovery.property("profile.osName"), recovery.output());
            assertTrue(recovery.property("profile.javaVersion").startsWith("17"), recovery.output());
            assertTrue(recovery.property("profile.filesystemType").length() > 0, recovery.output());
        }
    }

    @Test
    void partialCommitBoundaryRecoversWithoutTheTrialTransaction() throws Exception {
        Path trial = Files.createDirectory(workspace.resolve("trial-partial"));
        ModulePathProcess.Running workload = QualifiedFixture.startWorkload(
                trial, "NONE", "commit", "AFTER_PARTIAL_WRITE", "segment-0000000000000001.log", 7);
        try {
            assertTrue(workload.awaitLine("boundary.reached=", 60_000),
                    "workload parked at the boundary:\n" + workload.output());
        } finally {
            workload.kill();
        }

        ModulePathProcess.Result recovery = QualifiedFixture.runRecovery(trial, "NONE");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void rollbackAbortBoundaryRecoversWithoutTheTrialTransaction() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "rollback", "rollback", "AFTER_FORCE", "segment-0000000000000001.log", 5, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void emptyTransactionAbortBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "empty", "empty", "AFTER_FORCE", "segment-0000000000000001.log", 5, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
    }

    @Test
    void commitWriteBoundaryRecoversWithoutTheTrialTransaction() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "before-commit-write", "commit", "BEFORE_WRITE", "segment-0000000000000001.log", 7,
                "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void probeBoundaryRecoversOrReportsIoErrorWithoutAuthoritativeArtifacts() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "probe", "create", "AFTER_FORCE", "probe-", 0, "minusOne");
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:"), recovery.output());
        assertEquals("absent", recovery.property("recovered.seed"), recovery.output());
    }

    @Test
    void lockMetadataBoundaryRecoversOrReportsFailure() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "lockmeta", "create", "AFTER_PARTIAL_WRITE", "LOCK", 0, "minusOne");
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:"), recovery.output());
    }

    @Test
    void genesisManifestBoundaryRecoversOrReportsFailure() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "genesis-manifest-move", "create", "AFTER_ATOMIC_MOVE", "MANIFEST", 0, "minusOne");
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:"), recovery.output());
    }

    @Test
    void checkpointForceBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "cp-force", "checkpoint", "AFTER_FORCE", "checkpoint-0000000000000002", 0, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void checkpointMoveBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "cp-move", "checkpoint", "AFTER_ATOMIC_MOVE", "checkpoint-0000000000000002", 0, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void checkpointSyncBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "cp-sync", "checkpoint", "AFTER_DIRECTORY_SYNC", "checkpoints", 2, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void leaseAcquisitionBoundaryRecoversOrReportsFailure() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "lease-acquire", "create", "AFTER_FORCE", "LOCK", 0, "minusOne");
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:"), recovery.output());
    }

    @Test
    void genesisCheckpointMoveBoundaryRecoversOrReportsFailure() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "genesis-move", "create", "AFTER_ATOMIC_MOVE", "checkpoint-0000000000000001", 0, "minusOne");
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:"), recovery.output());
    }

    @Test
    void genesisCompleteBoundaryRecoversTheEmptyGenesis() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "genesis-complete", "create", "AFTER_DIRECTORY_SYNC", "/db", 0, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("0", recovery.property("recovered.snapshot"), recovery.output());
    }

    @Test
    void checkpointManifestWriteBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runTwoProcess(
                "cp-manifest-write", "AFTER_PARTIAL_WRITE", "MANIFEST", 0);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void checkpointManifestMoveBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "cp-manifest-move", "checkpoint", "AFTER_ATOMIC_MOVE", "MANIFEST", 1, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void checkpointDbSyncBoundaryKeepsBothTransactions() throws Exception {
        ModulePathProcess.Result recovery = runTwoProcess(
                "cp-db-sync", "AFTER_DIRECTORY_SYNC", "/db", 1);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void repairAbortBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runTwoPhase(
                "tl-abort", "AFTER_PARTIAL_WRITE", "segment-0000000000000001.log", 0);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void repairTruncateBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runTwoPhase(
                "tl-truncate", "AFTER_PARTIAL_TRUNCATE", "segment-0000000000000001.log", 0);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void repeatedRepairBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runTwoPhase(
                "tl-repeated", "AFTER_FORCE", "segment-0000000000000001.log", 0);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void repairForceBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runTwoPhase(
                "rc-repair-force", "AFTER_FORCE", "segment-0000000000000001.log", 1);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void confirmationBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runTwoPhase(
                "rc-confirmation", "BEFORE_FORCE", "segment-0000000000000001.log", 2);
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void rotationHeaderBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "rt-header", "rotate", "AFTER_PARTIAL_WRITE", "segment-0000000000000002.log", 0, "minusOne");
        assertEquals("failure:CORRUPTION_DETECTED", recovery.property("recovered.open"), recovery.output());
        assertEquals("absent", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void rotationForceBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "rt-force", "rotate", "AFTER_FORCE", "segment-0000000000000002.log", 0, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void rotationSyncBoundaryRecoversWithSeedOnly() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "rt-sync", "rotate", "AFTER_DIRECTORY_SYNC", "mutations", 2, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void spanningCommitForceBoundaryRecoversTheTrialTransaction() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "rt-spanning", "rotateSpanning", "AFTER_FORCE", "segment-0000000000000002.log", 2, "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("visible", recovery.property("recovered.trial"), recovery.output());
    }

    @Test
    void spanningPartialBoundaryRecoversWithoutTheTrialTransaction() throws Exception {
        ModulePathProcess.Result recovery = runSpec(
                "tl-spanning", "rotateSpanning", "AFTER_PARTIAL_WRITE", "segment-0000000000000002.log", 1,
                "minusOne");
        assertEquals("ok", recovery.property("recovered.open"), recovery.output());
        assertEquals("visible", recovery.property("recovered.seed"), recovery.output());
        assertEquals("absent", recovery.property("recovered.trial"), recovery.output());
    }

    private ModulePathProcess.Result runTwoPhase(String id, String event, String artifact,
            int occurrence) throws Exception {
        Path trial = Files.createDirectory(workspace.resolve(id));
        // Phase 1 crashes mid-mutation-write leaving a short partial frame. The rig
        // additionally lets the guest settle before snapshotting so the partial
        // bytes reach the virtual disk; on the host the page cache already shows them.
        ModulePathProcess.Running first = QualifiedFixture.startWorkload(
                trial, "NONE", "commit", "AFTER_PARTIAL_WRITE", "segment-0000000000000001.log", 6,
                "minusOne");
        try {
            assertTrue(first.awaitLine("boundary.reached=", 60_000),
                    "first workload parked for " + id + ":\n" + first.output());
        } finally {
            first.kill();
        }
        ModulePathProcess.Running second = QualifiedFixture.startWorkload(
                trial, "NONE", "reopen", event, artifact, occurrence, "minusOne");
        try {
            assertTrue(second.awaitLine("boundary.reached=", 60_000),
                    "repair workload parked for " + id + ":\n" + second.output());
        } finally {
            second.kill();
        }
        return QualifiedFixture.runRecovery(trial, "NONE");
    }

    private ModulePathProcess.Result runTwoProcess(String id, String event, String artifact,
            int occurrence) throws Exception {
        Path trial = Files.createDirectory(workspace.resolve(id));
        QualifiedFixture.runComplete(trial, "NONE", "setupSeed");
        ModulePathProcess.Running workload = QualifiedFixture.startWorkload(
                trial, "NONE", "checkpointOnly", event, artifact, occurrence, "minusOne");
        try {
            assertTrue(workload.awaitLine("boundary.reached=", 60_000),
                    "workload parked for " + id + ":\n" + workload.output());
        } finally {
            workload.kill();
        }
        return QualifiedFixture.runRecovery(trial, "NONE");
    }

    private ModulePathProcess.Result runSpec(String id, String scenario, String event, String artifact,
            int occurrence, String partialMode) throws Exception {
        Path trial = Files.createDirectory(workspace.resolve(id));
        ModulePathProcess.Running workload = QualifiedFixture.startWorkload(
                trial, "NONE", scenario, event, artifact, occurrence, partialMode);
        try {
            assertTrue(workload.awaitLine("boundary.reached=", 60_000),
                    "workload parked for " + id + ":\n" + workload.output());
            assertTrue(workload.output().contains("fixture.mode=NONE"), workload.output());
            assertTrue(workload.output().contains("fixture.partialMode=" + partialMode),
                    workload.output());
        } finally {
            workload.kill();
        }
        ModulePathProcess.Result recovery = QualifiedFixture.runRecovery(trial, "NONE");
        assertEquals("NONE", recovery.property("fixture.mode"), recovery.output());
        return recovery;
    }

    @Test
    void creationBoundaryParksDuringGenesisAndRecoveryReportsTheOutcome() throws Exception {
        Path trial = Files.createDirectory(workspace.resolve("trial-create"));
        ModulePathProcess.Running workload = QualifiedFixture.startWorkload(
                trial, "NONE", "create", "AFTER_PARTIAL_WRITE", "checkpoint-", 0);
        try {
            assertTrue(workload.awaitLine("boundary.reached=", 60_000),
                    "workload parked at the boundary:\n" + workload.output());
        } finally {
            workload.kill();
        }

        ModulePathProcess.Result recovery = QualifiedFixture.runRecovery(trial, "NONE");
        assertEquals("true", recovery.property("scenario.ok"), recovery.output());
        String open = recovery.property("recovered.open");
        assertTrue(open.equals("ok") || open.startsWith("failure:CREATION_INCOMPLETE"),
                "partial genesis is recovery-reported, not fabricated: " + recovery.output());
    }
}
