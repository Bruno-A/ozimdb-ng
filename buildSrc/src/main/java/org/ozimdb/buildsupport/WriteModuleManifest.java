package org.ozimdb.buildsupport;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.gradle.api.DefaultTask;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/** Writes one normalized descriptor manifest for all compiled named modules. */
public abstract class WriteModuleManifest extends DefaultTask {

    public WriteModuleManifest() {
        BuildSupportTools.ensureLoaded();
    }

    @InputFiles
    public abstract ConfigurableFileCollection getModuleJars();

    @OutputFile
    public abstract RegularFileProperty getOutputFile();

    @TaskAction
    public void writeManifest() throws IOException {
        Set<Path> jars = new TreeSet<>();
        getModuleJars().getFiles().forEach(file -> jars.add(file.toPath()));
        JsonSupport.writeFile(getOutputFile().get().getAsFile().toPath(), ModuleManifest.create(jars));
    }
}
