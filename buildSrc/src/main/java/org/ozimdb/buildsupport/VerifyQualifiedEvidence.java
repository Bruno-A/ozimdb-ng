package org.ozimdb.buildsupport;

import java.io.IOException;
import java.util.Map;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFile;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.OutputFile;
import org.gradle.api.tasks.TaskAction;

/**
 * Verifies qualified real-platform trial evidence and writes the qualified bundle.
 *
 * <p>The reports are written before the verdict is enforced, so a failing run still
 * retains the evidence naming every gap. An incomplete or mismatched trial set fails the
 * task: an unqualified profile blocks the claim and is never counted as a pass.
 */
public abstract class VerifyQualifiedEvidence extends DefaultTask {

    public VerifyQualifiedEvidence() {
        BuildSupportTools.ensureLoaded();
    }

    @InputFile
    public abstract RegularFileProperty getProfileFile();

    @Optional
    @InputDirectory
    public abstract DirectoryProperty getTrialsDirectory();

    @InputFile
    public abstract RegularFileProperty getEnvironmentManifest();

    @InputDirectory
    public abstract DirectoryProperty getTestResultsDirectory();

    @OutputFile
    public abstract RegularFileProperty getEvidenceFile();

    @OutputFile
    public abstract RegularFileProperty getUnsupportedPlatformsFile();

    @TaskAction
    public void verifyQualified() throws IOException {
        Map<String, Object> environment =
                JsonSupport.readObject(getEnvironmentManifest().get().getAsFile().toPath());
        String gitRevision = JsonSupport.string(environment.get("gitRevision"), "git revision");
        boolean gitClean = !(environment.get("gitDirty") instanceof Boolean dirty) || !dirty;

        QualifiedEvidence.Result result = QualifiedEvidence.verify(
                getProfileFile().get().getAsFile().toPath(),
                getTrialsDirectory().get().getAsFile().toPath(),
                gitRevision,
                gitClean,
                getTestResultsDirectory().get().getAsFile().toPath());

        JsonSupport.writeFile(getEvidenceFile().get().getAsFile().toPath(), result.report());
        Map<String, Object> unsupported = new java.util.LinkedHashMap<>();
        unsupported.put("schemaVersion", 1);
        unsupported.put("profileId", result.report().get("profileId"));
        unsupported.put("unsupportedPlatforms", result.report().get("unsupportedPlatforms"));
        JsonSupport.writeFile(getUnsupportedPlatformsFile().get().getAsFile().toPath(), unsupported);

        if (!result.qualified()) {
            StringBuilder message = new StringBuilder("Qualified evidence is incomplete (")
                    .append(result.gaps().size())
                    .append(" gaps):");
            for (String gap : result.gaps()) {
                message.append("\n - ").append(gap);
            }
            throw new GradleException(message.toString());
        }
        getLogger().lifecycle("Qualified evidence verified for profile {}",
                result.report().get("profileId"));
    }
}
