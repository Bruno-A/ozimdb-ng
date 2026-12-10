package org.ozimdb.buildsupport;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * Proves that every ticked implementation requirement names its evidence.
 *
 * <p>A ticked box without a named assertion is unproven, so a completed ticket
 * must carry an evidence table: one row per ticked requirement, and one named
 * acceptance class or named sibling ticket per row. The named suites must exist
 * on disk, and every Gradle command the ticket claims must name a task the
 * build actually declares, so a stale command in an old ticket cannot keep
 * passing as evidence.</p>
 */
class TicketEvidenceAcceptanceTest {

    private static final Pattern TICKED_BOX = Pattern.compile("^- \\[x] (.+)$");
    private static final Pattern TABLE_HEADER = Pattern.compile("^\\|\\s*Requirement\\s*\\|\\s*Evidence\\s*\\|$");
    private static final Pattern TABLE_ROW = Pattern.compile("^\\|\\s*(.+?)\\s*\\|\\s*(.+?)\\s*\\|$");
    private static final Pattern ACCEPTANCE_CLASS = Pattern.compile("\\b[A-Za-z][A-Za-z0-9]*AcceptanceTest\\b");
    private static final Pattern TICKET_REFERENCE = Pattern.compile("\\btickets?\\s+(\\d{2}[a-z]?)\\b");
    private static final Pattern GRADLE_COMMAND = Pattern.compile("`?\\./gradlew ([^`\\n]+)`?");

    private static final Set<String> BUILT_IN_TASKS = Set.of(
            "clean", "build", "test", "check", "assemble", "dependencies", "tasks", "projects");

    @Test
    void everyTickedRequirementNamesEvidenceThatExists() throws IOException {
        Path issues = issuesDirectory();
        List<String> findings = new ArrayList<>();
        for (Path ticket : sortedTickets(issues)) {
            findings.addAll(findings(ticket));
        }

        assertTrue(
                findings.isEmpty(),
                "Every ticked requirement needs a named, existing evidence row:\n"
                        + String.join("\n", findings));
    }

    @Test
    void everyImplementationTicketNamesTheDecisionsThatGovernIt() throws IOException {
        Path issues = issuesDirectory();
        List<String> findings = new ArrayList<>();
        for (Path ticket : sortedTickets(issues)) {
            List<String> lines = Files.readAllLines(ticket);
            String pointer = lines.stream()
                    .filter(line -> line.startsWith("**Governed by:**"))
                    .findFirst()
                    .orElse(null);
            if (pointer == null) {
                findings.add(ticket.getFileName() + ": names no governing decision ticket");
                continue;
            }
            Matcher matcher = Pattern.compile("\\]\\(([^)]+)\\)").matcher(pointer);
            boolean any = false;
            while (matcher.find()) {
                any = true;
                Path target = ticket.getParent().resolve(matcher.group(1)).normalize();
                if (!Files.isRegularFile(target)) {
                    findings.add(ticket.getFileName() + ": the governing decision " + matcher.group(1)
                            + " does not exist");
                }
            }
            if (!any) {
                findings.add(ticket.getFileName() + ": the governing pointer names no decision ticket");
            }
        }

        assertTrue(
                findings.isEmpty(),
                "Every implementation ticket must name the accepted decisions that govern it, and every "
                        + "named decision must exist:\n" + String.join("\n", findings));
    }

    @Test
    void theGuardRecognisesItsOwnEvidenceShapes() {
        assertTrue(TICKED_BOX.matcher("- [x] A requirement.").matches());
        assertTrue(TABLE_HEADER.matcher("| Requirement | Evidence |").matches());
        assertTrue(TABLE_ROW.matcher("| A requirement | `SuiteAcceptanceTest` |").matches());
        assertTrue(ACCEPTANCE_CLASS.matcher("`SuiteAcceptanceTest`").find());
        assertTrue(TICKET_REFERENCE.matcher("stays with ticket 12").find());
    }

    @Test
    void anUnprovenRequirementAndAnUnknownSuiteAreBothFindings() {
        List<String> unproven = findings("09-x.md", List.of(
                "- [x] A requirement that nobody proves.",
                "## Comments",
                "- 2026-12-10: `./gradlew clean acceptance` passes."));
        assertTrue(unproven.stream().anyMatch(finding -> finding.contains("no `| Requirement | Evidence |` table")),
                "A ticked requirement without a table is a finding");

        List<String> unknownSuite = findings("09-x.md", List.of(
                "- [x] A requirement that nobody proves.",
                "| Requirement | Evidence |",
                "| --- | --- |",
                "| A requirement that nobody proves. | `NoSuchAcceptanceTest` |",
                "## Comments",
                "- 2026-12-10: `./gradlew clean acceptance` passes."));
        assertTrue(unknownSuite.stream().anyMatch(finding -> finding.contains("does not exist")),
                "Evidence naming a suite that does not exist is a finding");
    }

    private List<String> findings(Path ticket) throws IOException {
        return findings(ticket.getFileName().toString(), Files.readAllLines(ticket));
    }

    List<String> findings(String name, List<String> lines) {
        List<String> findings = new ArrayList<>();
        List<String> ticked = lines.stream()
                .map(TICKED_BOX::matcher)
                .filter(Matcher::matches)
                .map(Matcher::group)
                .toList();
        if (ticked.isEmpty()) {
            return findings;
        }

        List<String[]> rows = evidenceRows(lines);
        if (rows.isEmpty()) {
            findings.add(name + ": a ticked requirement has no `| Requirement | Evidence |` table");
            return findings;
        }
        for (String requirement : ticked) {
            boolean covered = rows.stream().anyMatch(row -> covers(row[0], requirement));
            if (!covered) {
                findings.add(name + ": no evidence row covers \"" + requirement + "\"");
            }
        }
        for (String[] row : rows) {
            findings.addAll(evidenceFindings(name, row[1]));
        }
        checkGradleCommands(name, lines, findings);
        if (lines.stream().noneMatch(line -> GRADLE_COMMAND.matcher(line).find())) {
            findings.add(name + ": the ticket names no Gradle command as its evidence");
        }
        return findings;
    }

    private List<String> evidenceFindings(String ticket, String evidence) {
        List<String> findings = new ArrayList<>();
        Set<String> suites = new LinkedHashSet<>();
        Matcher suiteMatcher = ACCEPTANCE_CLASS.matcher(evidence);
        while (suiteMatcher.find()) {
            suites.add(suiteMatcher.group());
        }
        boolean referencesTicket = false;
        Matcher ticketMatcher = TICKET_REFERENCE.matcher(evidence);
        while (ticketMatcher.find()) {
            if (ticketFiles().contains(ticketMatcher.group(1))) {
                referencesTicket = true;
            }
        }
        if (suites.isEmpty() && !referencesTicket) {
            findings.add(ticket + ": \"" + evidence + "\" names no acceptance class and no sibling ticket");
        }
        for (String suite : suites) {
            if (!acceptanceClassFiles().contains(suite)) {
                findings.add(ticket + ": the evidence names " + suite + ", which does not exist");
            }
        }
        return findings;
    }

    private boolean isSeparator(String cell) {
        return cell.replace("-", "").replace(":", "").isBlank();
    }

    private boolean covers(String requirement, String ticked) {
        String cell = requirement.trim();
        return cell.length() >= 10 && ticked.contains(cell);
    }

    private List<String[]> evidenceRows(List<String> lines) {
        List<String[]> rows = new ArrayList<>();
        boolean inTable = false;
        for (String line : lines) {
            if (TABLE_HEADER.matcher(line).matches()) {
                inTable = true;
                continue;
            }
            if (!inTable) {
                continue;
            }
            Matcher row = TABLE_ROW.matcher(line);
            if (!row.matches()) {
                inTable = false;
                continue;
            }
            if (isSeparator(row.group(1))) {
                continue;
            }
            rows.add(new String[] {row.group(1), row.group(2)});
        }
        return rows;
    }

    private void checkGradleCommands(String ticket, List<String> lines, List<String> findings) {
        for (String line : lines) {
            Matcher command = GRADLE_COMMAND.matcher(line);
            while (command.find()) {
                boolean afterFlag = false;
                for (String token : command.group(1).split("\\s+")) {
                    if (token.isEmpty()) {
                        continue;
                    }
                    if (token.startsWith("-")) {
                        afterFlag = true;
                        continue;
                    }
                    if (afterFlag || token.indexOf('(') >= 0 || token.indexOf('\'') >= 0 || token.indexOf('"') >= 0) {
                        afterFlag = false;
                        continue;
                    }
                    if (!declaredTasks().contains(token) && !BUILT_IN_TASKS.contains(token)) {
                        findings.add(ticket + ": the command names the unknown task \"" + token + "\"");
                    }
                }
            }
        }
    }

    private Set<String> declaredTasks() {
        Set<String> tasks = new LinkedHashSet<>();
        try (var files = Files.walk(repositoryDirectory())) {
            for (Path file : files.filter(path -> path.getFileName().toString().equals("build.gradle.kts")).toList()) {
                Matcher matcher = Pattern.compile("tasks\\.register(?:<[^>]*>)?\\(\"([^\"]+)\"").matcher(
                        Files.readString(file));
                while (matcher.find()) {
                    tasks.add(matcher.group(1));
                }
            }
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
        return tasks;
    }

    private Set<String> acceptanceClassFiles() {
        Set<String> names = new LinkedHashSet<>();
        Path root = repositoryDirectory().resolve("src/acceptanceTest/java");
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(path -> path.getFileName().toString().endsWith("AcceptanceTest.java")).toList()) {
                names.add(file.getFileName().toString().replace(".java", ""));
            }
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
        return names;
    }

    private Set<String> ticketFiles() {
        Set<String> names = new LinkedHashSet<>();
        try (var files = Files.list(issuesDirectory())) {
            for (Path file : files.toList()) {
                Matcher matcher = Pattern.compile("^(\\d{2}[a-z]?)-").matcher(file.getFileName().toString());
                if (matcher.find()) {
                    names.add(matcher.group(1));
                }
            }
        } catch (IOException exception) {
            throw new java.io.UncheckedIOException(exception);
        }
        return names;
    }

    private List<Path> sortedTickets(Path issues) throws IOException {
        try (var files = Files.list(issues)) {
            return files.filter(path -> path.getFileName().toString().endsWith(".md")).sorted().toList();
        }
    }

    private Path issuesDirectory() {
        return repositoryDirectory().resolve(".scratch/ozimdb-implementation/issues");
    }

    private Path repositoryDirectory() {
        return Path.of(System.getProperty("ozimdb.repositoryDirectory", ".")).toAbsolutePath().normalize();
    }
}
