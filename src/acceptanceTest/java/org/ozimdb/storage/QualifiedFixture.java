package org.ozimdb.storage;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import org.ozimdb.buildsupport.NamedModules;
import org.ozimdb.jpms.ModularFixture;
import org.ozimdb.jpms.ModulePathProcess;

/**
 * Runs the qualified-trial fixture in child JVMs.
 *
 * <p>The workload phase parks at the planned boundary instead of finishing, so it is
 * started asynchronously and ended by the caller without cleanup — the host stand-in for
 * the VirtualBox rig's power-off. The recovery phase runs to completion and reports the
 * recovered state.</p>
 */
final class QualifiedFixture {

    static final String MAIN = "org.ozimdb.test.qualified.QualifiedMain";

    private QualifiedFixture() {
    }

    static ModulePathProcess.Running startWorkload(Path workspace, String mode, String scenario,
            String event, String artifact, int occurrence) throws IOException {
        return startWorkload(workspace, mode, scenario, event, artifact, occurrence, "minusOne");
    }

    static ModulePathProcess.Running startWorkload(Path workspace, String mode, String scenario,
            String event, String artifact, int occurrence, String partialMode) throws IOException {
        Path classes = compile(workspace);
        return ModulePathProcess.runClassPathAsync(
                NamedModules.allArtifacts(),
                List.of(classes),
                MAIN,
                List.of(workspace.toString(), mode, "workload", scenario, event, artifact,
                        Integer.toString(occurrence), partialMode),
                List.of());
    }

    static ModulePathProcess.Result runComplete(Path workspace, String mode, String scenario)
            throws IOException, InterruptedException {
        Path classes = compile(workspace);
        ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                NamedModules.allArtifacts(),
                List.of(classes),
                MAIN,
                List.of(workspace.toString(), mode, "workload", scenario, "NONE", "none", "0", "minusOne"),
                List.of());
        if (result.exitCode() != 0 || !"true".equals(result.property("scenario.ok"))) {
            throw new AssertionError("The qualified setup fixture did not complete:\n" + result.output());
        }
        return result;
    }

    static ModulePathProcess.Result runRecovery(Path workspace, String mode)
            throws IOException, InterruptedException {
        Path classes = compile(workspace);
        ModulePathProcess.Result result = ModulePathProcess.runClassPath(
                NamedModules.allArtifacts(),
                List.of(classes),
                MAIN,
                List.of(workspace.toString(), mode, "recovery"),
                List.of());
        if (result.exitCode() != 0 || !"true".equals(result.property("scenario.ok"))) {
            throw new AssertionError("The qualified recovery fixture did not report completion:\n"
                    + result.output());
        }
        return result;
    }

    private static Path compile(Path workspace) throws IOException {
        return ModularFixture.compileClasses(workspace.resolve("qualified-fixture"), "qualified",
                QualifiedFixtureSources.sources(), NamedModules.allArtifacts());
    }
}
