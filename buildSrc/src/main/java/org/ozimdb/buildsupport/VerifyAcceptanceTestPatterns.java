package org.ozimdb.buildsupport;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.TaskAction;

/**
 * Fails when a {@code --tests} pattern matches no compiled acceptance class.
 *
 * <p>Gradle passes a run when at least one {@code --tests} pattern matches, so a
 * mistyped fully-qualified name (wrong package) silently runs nothing for that
 * pattern while the build reports success. The targeted-run convention — take
 * the fully-qualified name from the test file path and prove the run in the
 * results XML — needs this guardrail to be mechanical.</p>
 */
public abstract class VerifyAcceptanceTestPatterns extends DefaultTask {

    /**
     * The {@code --tests} patterns from the command line, in order.
     *
     * @return the patterns
     */
    @Input
    public abstract ListProperty<String> getPatterns();

    /**
     * The compiled acceptance test classes.
     *
     * @return the test class directories
     */
    @InputFiles
    public abstract ConfigurableFileCollection getTestClasses();

    /**
     * Fails when a pattern matches no compiled test class.
     *
     * @throws IOException when a class directory cannot be walked
     */
    @TaskAction
    public void verify() throws IOException {
        List<String> patterns = getPatterns().get();
        if (patterns.isEmpty()) {
            return;
        }
        Set<String> classNames = new TreeSet<>();
        for (File root : getTestClasses().getFiles()) {
            if (!root.isDirectory()) {
                continue;
            }
            try (Stream<java.nio.file.Path> paths = Files.walk(root.toPath())) {
                paths.filter(path -> path.toString().endsWith(".class"))
                        .filter(path -> !path.getFileName().toString().contains("$"))
                        .forEach(path -> classNames.add(
                                root.toPath()
                                        .relativize(path)
                                        .toString()
                                        .replace(File.separatorChar, '.')
                                        .replaceAll("\\.class$", "")));
            }
        }
        List<String> unmatched = new ArrayList<>();
        for (String pattern : patterns) {
            if (!matches(pattern, classNames) && !matchesClassPart(pattern, classNames)) {
                unmatched.add(pattern);
            }
        }
        if (!unmatched.isEmpty()) {
            throw new GradleException(
                    "acceptanceTest --tests pattern(s) matched no compiled test class: "
                            + String.join(", ", unmatched)
                            + ". Take the fully-qualified name from the test file path and confirm the run in "
                            + "build/test-results/acceptanceTest (ticket-16 lesson).");
        }
    }

    private boolean matches(String glob, Set<String> classNames) {
        Pattern regex = globToRegex(glob);
        return classNames.stream().anyMatch(name -> regex.matcher(name).matches());
    }

    private boolean matchesClassPart(String glob, Set<String> classNames) {
        int lastDot = glob.lastIndexOf('.');
        if (lastDot <= 0 || lastDot == glob.length() - 1) {
            return false;
        }
        return matches(glob.substring(0, lastDot), classNames);
    }

    private Pattern globToRegex(String glob) {
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char ch = glob.charAt(i);
            switch (ch) {
                case '*' -> regex.append(".*");
                case '?' -> regex.append(".");
                default -> {
                    if ("\\.+[]{}()+-^$|".indexOf(ch) >= 0) {
                        regex.append('\\');
                    }
                    regex.append(ch);
                }
            }
        }
        return Pattern.compile(regex.append("$").toString());
    }
}
