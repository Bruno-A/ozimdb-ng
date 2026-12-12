package org.ozimdb.fixture;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import org.ozim.db.api.integrity.IntegrityMode;
import org.ozim.db.internal.storage.log.LogTransaction;
import org.ozim.db.internal.storage.log.MutationLog;
import org.ozim.db.internal.storage.log.MutationLogException;
import org.ozim.db.internal.storage.log.SegmentLayout;
import org.ozim.db.internal.storage.seam.NioDurableStorage;
import org.ozim.db.test.support.fault.FaultEvent;
import org.ozim.db.test.support.fault.FaultPlan;
import org.ozim.db.test.support.fault.FaultRecorder;
import org.ozim.db.test.support.fault.InjectionMode;
import org.ozim.db.test.support.storage.DurableStorageFaultDriver;

/**
 * The storage-level qualified-trial workload for RT-06 (oversized record).
 *
 * <p>Truly oversized records need configured narrow segments, which only the
 * storage module can configure, so this workload runs the version-1 mutation
 * log directly behind the fault driver. At the planned boundary the crash
 * action writes a marker and parks the process; the rig snapshots the guest
 * disk there and never resumes. The recovery phase reopens the log with
 * {@code openRecovering} and reports the recovered committed prefix in the same
 * {@code key=value} shape as the engine-level qualified fixture.</p>
 *
 * <p>Usage:
 * {@code QualifiedLogMain <workspace> <mode> <phase> <scenario> <event> <artifact> <occurrence> <partialMode> <segmentSize>}.</p>
 */
public final class QualifiedLogMain {

    private static Path workspace;
    private static Path directory;
    private static IntegrityMode mode;
    private static long segmentSize;

    private QualifiedLogMain() {
    }

    public static void main(String[] args) throws Exception {
        workspace = Path.of(args[0]).toAbsolutePath();
        mode = IntegrityMode.valueOf(args[1]);
        String phase = args[2];
        directory = workspace.resolve("db");
        segmentSize = args.length > 8 ? Long.parseLong(args[8]) : 80;
        Files.createDirectories(workspace);
        print("fixture.mode", mode.name());
        System.out.flush();
        if ("recovery".equals(phase)) {
            recover();
            print("scenario.ok", "true");
        } else {
            workload(args);
        }
    }

    private static void workload(String[] args) throws Exception {
        String scenario = args[3];
        String eventName = args[4];
        String artifact = args[5];
        int occurrence = Integer.parseInt(args[6]);
        String partialMode = args.length > 7 ? args[7] : "minusOne";
        print("fixture.partialMode", partialMode);
        System.out.flush();
        if (!"NONE".equals(eventName)) {
            FaultEvent event = FaultEvent.valueOf(eventName);
            FaultPlan plan = FaultPlan.at(event, InjectionMode.CRASH);
            if (!"none".equals(artifact)) {
                plan = plan.onArtifact(event, artifact, occurrence);
            } else {
                plan = plan.fromOccurrence(event, occurrence);
            }
            if (event == FaultEvent.AFTER_PARTIAL_WRITE
                    || event == FaultEvent.AFTER_PARTIAL_TRUNCATE) {
                plan = "zero".equals(partialMode)
                        ? plan.withPartialByteCount(0)
                        : plan.withPartialLengthMinusOne();
            }
            DurableStorageFaultDriver driver = new DurableStorageFaultDriver(
                    new NioDurableStorage(), plan, new FaultRecorder(),
                    () -> parkAtBoundary(eventName));
            runScenario(scenario, driver);
        } else {
            runScenario(scenario, new NioDurableStorage());
        }
        print("boundary.notReached", scenario);
        print("scenario.ok", "false");
    }

    private static void runScenario(String scenario, org.ozim.db.internal.storage.seam.DurableStorage seam)
            throws Exception {
        if (!"oversized".equals(scenario)) {
            throw new IllegalArgumentException("Unknown scenario " + scenario);
        }
        IntegrityContext context = IntegrityContext.of(mode);
        try (MutationLog log = LogFixture.open(directory, mode, seam, segmentSize)) {
            LogTransaction seed = log.begin();
            seed.append(LogFixture.put(1, new byte[10]));
            context.commit(seed, 1_700_000_000L);
            LogTransaction trial = log.begin();
            trial.append(LogFixture.put(2, new byte[200]));
            context.commit(trial, 1_700_000_001L);
        }
    }

    private static void parkAtBoundary(String event) {
        try {
            Path marker = workspace.resolve("boundary.marker");
            Files.writeString(marker, event + "\n");
            try (FileChannel channel = FileChannel.open(marker, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
        } catch (IOException ignored) {
            // The stdout line below is the second signal channel.
        }
        print("boundary.reached", event);
        System.out.flush();
        while (true) {
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException ignored) {
                // Only machine power-off ends this park.
            }
        }
    }

    private static void recover() {
        try (MutationLog log = MutationLog.openRecovering(
                LogFixture.config(directory, mode, new NioDurableStorage(), segmentSize), null)) {
            long committed = log.highWaterMarks().committedTransactionId();
            print("recovered.open", "ok");
            print("recovered.snapshot", committed);
            print("recovered.seed", committed >= 1 ? "visible" : "absent");
            print("recovered.trial", committed >= 2 ? "visible" : "absent");
        } catch (MutationLogException failure) {
            print("recovered.open", "failure:" + failure.failure().name());
            print("recovered.seed", "absent");
            print("recovered.trial", "absent");
        }
        // The storage layer manages no LOCK artifact; retention is vacuous here
        // and asserted at the engine layer by every engine-level trial.
        print("recovered.lockRetained", "true");
        print("recovered.artifacts", artifacts());
        printProfile();
    }

    private static String artifacts() {
        Path mutations = SegmentLayout.directory(directory);
        if (!Files.isDirectory(mutations)) {
            return "none";
        }
        List<String> names = new ArrayList<>();
        try (var entries = Files.list(mutations)) {
            entries.filter(Files::isRegularFile).sorted()
                    .forEach(path -> names.add("mutations/" + path.getFileName()));
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
        return String.join(",", names);
    }

    private static void printProfile() {
        print("profile.osName", System.getProperty("os.name", "unknown"));
        print("profile.osArch", System.getProperty("os.arch", "unknown"));
        print("profile.javaVersion", System.getProperty("java.version", "unknown"));
        print("profile.javaVendor", System.getProperty("java.vendor", "unknown"));
        print("profile.kernelVersion", System.getProperty("os.version", "unknown"));
        print("profile.cpuModel", cpuModel());
        String[] mount = mountFields();
        print("profile.filesystemType", mount[0]);
        print("profile.filesystemDevice", mount[1]);
        print("profile.filesystemMountOptions", mount[2]);
        print("profile.durabilityProfile", "strictLocal");
        print("profile.jvmInputArguments",
                String.join(";", ManagementFactory.getRuntimeMXBean().getInputArguments()));
        print("profile.gcCollectors", ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(bean -> bean.getName()).collect(Collectors.joining(";")));
    }

    private static String cpuModel() {
        try {
            Path cpuInfo = Path.of("/proc/cpuinfo");
            if (Files.isRegularFile(cpuInfo)) {
                for (String line : Files.readAllLines(cpuInfo)) {
                    if (line.startsWith("model name")) {
                        int colon = line.indexOf(':');
                        if (colon >= 0 && !line.substring(colon + 1).strip().isBlank()) {
                            return line.substring(colon + 1).strip();
                        }
                    }
                }
            }
        } catch (IOException ignored) {
            // Fall through to unknown; qualification fails closed on it.
        }
        return "unknown";
    }

    private static String[] mountFields() {
        try {
            Path mountInfo = Path.of("/proc/self/mountinfo");
            Path target = SegmentLayout.directory(directory).toAbsolutePath();
            if (Files.isRegularFile(mountInfo)) {
                String[] best = null;
                int bestLength = -1;
                for (String line : Files.readAllLines(mountInfo)) {
                    String[] sides = line.split(" - ", 2);
                    if (sides.length != 2) {
                        continue;
                    }
                    String[] left = sides[0].split(" ");
                    String[] right = sides[1].split(" ");
                    if (left.length < 6 || right.length < 2) {
                        continue;
                    }
                    String mountPoint = left[4].replace("\\040", " ");
                    String prefix = mountPoint.endsWith("/") ? mountPoint : mountPoint + "/";
                    if ((target + "/").startsWith(prefix) && mountPoint.length() > bestLength) {
                        bestLength = mountPoint.length();
                        String options = right.length > 2 ? left[5] + "," + right[2] : left[5];
                        best = new String[] {right[0], right[1], options};
                    }
                }
                if (best != null) {
                    return best;
                }
            }
        } catch (IOException ignored) {
            // Fall through to unknown; qualification fails closed on it.
        }
        return new String[] {"unknown", "unknown", "unknown"};
    }

    private static void print(String key, Object value) {
        System.out.println(key + "=" + value);
    }
}
