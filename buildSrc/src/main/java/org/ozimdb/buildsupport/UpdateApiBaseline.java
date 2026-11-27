package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Explicitly replaces the approved API baseline; never part of the acceptance task graph. */
public abstract class UpdateApiBaseline extends DefaultTask {

    @InputFile
    public abstract RegularFileProperty getCurrentApiManifest();

    @OutputFile
    public abstract RegularFileProperty getBaselineFile();

    @TaskAction
    public void updateBaseline() throws IOException {
        Path current = getCurrentApiManifest().get().getAsFile().toPath();
        Path baseline = getBaselineFile().get().getAsFile().toPath();
        Path parent = baseline.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.copy(current, baseline, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }
}
