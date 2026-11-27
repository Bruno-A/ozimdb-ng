package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Writes a precomputed JSON evidence document. */
public abstract class WriteJsonFile extends DefaultTask {

    @Input
    public abstract Property<String> getJson();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void writeJson() throws IOException {
        var output = getOutputFile().get().getAsFile();
        var parent = output.getParentFile();
        if (parent != null) {
            Files.createDirectories(parent.toPath());
        }
        Files.writeString(output.toPath(), getJson().get(), StandardCharsets.UTF_8);
    }
}
