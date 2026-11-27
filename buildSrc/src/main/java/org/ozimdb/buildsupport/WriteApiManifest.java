package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Writes the normalized public API manifest from the compiled API jar. */
public abstract class WriteApiManifest extends DefaultTask {

    public WriteApiManifest() {
        BuildSupportTools.ensureLoaded();
    }

    @InputFile
    public abstract RegularFileProperty getApiJar();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void writeManifest() throws IOException {
        Path apiJar = getApiJar().get().getAsFile().toPath();
        Path output = getOutputFile().get().getAsFile().toPath();
        JsonSupport.writeFile(output, ApiManifest.create(apiJar));
    }
}
