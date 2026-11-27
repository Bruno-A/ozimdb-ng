package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Checks the current API manifest against the approved additive-compatibility baseline. */
public abstract class CheckApiCompatibility extends DefaultTask {

    public CheckApiCompatibility() {
        BuildSupportTools.ensureLoaded();
    }

    @InputFile
    public abstract RegularFileProperty getBaselineFile();

    @InputFile
    public abstract RegularFileProperty getCurrentApiManifest();

    @OutputFile
    public abstract RegularFileProperty getReportFile();

    @TaskAction
    public void checkCompatibility() throws IOException {
        Path baseline = getBaselineFile().get().getAsFile().toPath();
        Path current = getCurrentApiManifest().get().getAsFile().toPath();
        Path report = getReportFile().get().getAsFile().toPath();
        ApiCompatibility.Result result = ApiCompatibility.checkFiles(baseline, current, report);
        if (!result.compatible()) {
            throw new GradleException("Public API is not additive-compatible with the approved baseline; see " + report);
        }
    }
}
