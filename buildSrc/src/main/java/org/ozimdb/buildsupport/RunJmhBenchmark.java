package org.ozimdb.buildsupport;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.JavaExec;

/** Runs JMH and retains both its JSON result and raw text output. */
public abstract class RunJmhBenchmark extends JavaExec {

    @OutputFile
    public abstract RegularFileProperty getRawOutputFile();

    @OutputFile
    public abstract RegularFileProperty getResultFile();

    @Override
    @TaskAction
    public void exec() {
        Path rawOutput = getRawOutputFile().get().getAsFile().toPath();
        try {
            Path parent = rawOutput.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (OutputStream output = Files.newOutputStream(rawOutput)) {
                setStandardOutput(output);
                super.exec();
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Could not retain JMH raw output: " + rawOutput, exception);
        }
    }
}
