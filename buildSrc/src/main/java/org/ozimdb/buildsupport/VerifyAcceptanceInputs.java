package org.ozimdb.buildsupport;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.MapProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.TaskAction;

/**
 * Checks that every artifact the acceptance task proves is one of its inputs.
 *
 * <p>The acceptance suites prove the module jars, the mutation-log fixture, and
 * the benchmark classes. Each of them reaches a suite as a path the task hands
 * to a child JVM, so each of them must also be a declared input: a task that
 * proves an artifact it does not track stays up to date when that artifact
 * changes, and the gate reports success without running a single test.</p>
 */
public abstract class VerifyAcceptanceInputs extends DefaultTask {

    /**
     * The files the acceptance task declares as inputs.
     *
     * @return the declared inputs
     */
    @InputFiles
    public abstract ConfigurableFileCollection getDeclaredInputs();

    /**
     * The artifacts the acceptance task hands to a child JVM, by property name.
     *
     * @return the handed-over artifacts
     */
    @Input
    public abstract MapProperty<String, String> getHandedOverArtifacts();

    /**
     * Fails when an artifact the task proves is not one of its inputs.
     */
    @TaskAction
    public void verify() {
        Set<String> declared = new HashSet<>();
        for (java.io.File file : getDeclaredInputs().getFiles()) {
            declared.add(file.getAbsolutePath());
        }
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> artifact : getHandedOverArtifacts().get().entrySet()) {
            String path = Path.of(artifact.getValue()).toAbsolutePath().toString();
            if (!declared.contains(path)) {
                missing.add("  " + artifact.getKey() + " -> " + path);
            }
        }
        if (!missing.isEmpty()) {
            throw new GradleException(
                    "The acceptance task proves artifacts it does not declare as inputs, so a change to them "
                            + "would leave the gate green without running a test:\n"
                            + String.join("\n", missing));
        }
    }
}
