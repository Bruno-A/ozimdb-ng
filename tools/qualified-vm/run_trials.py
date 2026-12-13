#!/usr/bin/env python3
"""Qualified VirtualBox trial rig for ticket 11.

Drives one explicitly named guest profile (Ubuntu 24.04 on VirtualBox,
``--hostiocache=off``) through independent snapshot trials: restore the frozen
baseline, run the qualified fixture workload to a durable boundary where it
parks, pause the VM, snapshot the disk at that boundary, power off without
resuming, restore the crash snapshot, discard saved RAM state, cold-boot, and
run the recovery phase. The verdict is checked against the permitted-image set
the crash matrix defines for the row.

Subcommands: stage, setup, canary, trial ROW MODE INDEX, all. Trial records are
written to qualified-evidence/trials/<ROW>-<MODE>-<INDEX>.json, the input the
``verifyQualifiedEvidence`` Gradle task checks.

The guest credentials below are for the throwaway local VM this rig creates; they
guard nothing outside the host.
"""

import json
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

REPO = Path(__file__).resolve().parents[2]
VM = "ozimdb-qualified"
GUEST_USER = "ozimtest"
GUEST_PASSWORD = "ozimdb-qualified"
GUEST_HOME = "/home/ozimtest"
GUEST_JAVA = "/usr/lib/jvm/java-17-openjdk-amd64/bin/java"
SHARE_HOST = REPO / "qualified-evidence/share"
SHARE_NAME = "ozimdb-share"
TRIALS_DIR = REPO / "qualified-evidence/trials"
SEGMENT_ONE = "segment-0000000000000001.log"


def run(cmd, timeout=300, check=True):
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)
    if check and result.returncode != 0:
        raise RuntimeError(f"command failed: {' '.join(map(str, cmd))}\n{result.stdout}\n{result.stderr}")
    return result


def vbox(*args, **kwargs):
    return run(["VBoxManage", *args], **kwargs)


def guestcontrol(*args):
    return ["VBoxManage", "guestcontrol", VM, args[0],
            "--username", GUEST_USER, "--password", GUEST_PASSWORD, *args[1:]]


def guest_run(exe, args, timeout=300):
    return run(guestcontrol("run", "--exe", exe, "--", *args), timeout=timeout, check=False)


def guest_sh(script, timeout=300):
    return guest_run("/bin/sh", ["-c", script], timeout=timeout)


def guest_sh_output(script, timeout=300):
    result = guest_sh(script, timeout=timeout)
    if result.returncode != 0:
        raise RuntimeError(f"guest command failed: {script}\n{result.stdout}\n{result.stderr}")
    return result.stdout


def vm_state():
    out = vbox("showvminfo", VM, "--machinereadable").stdout
    for line in out.splitlines():
        if line.startswith("VMState="):
            return line.split("=", 1)[1].strip('"')
    return "unknown"


def wait_vm_state(wanted, timeout=120):
    deadline = time.time() + timeout
    while time.time() < deadline:
        if vm_state() == wanted:
            return
        time.sleep(2)
    raise RuntimeError(f"VM did not reach state {wanted} (now {vm_state()})")


def poweroff():
    if vm_state() in ("running", "paused"):
        vbox("controlvm", VM, "poweroff", check=False)
    elif vm_state() == "saved":
        vbox("controlvm", VM, "poweroff", check=False)
    wait_vm_state("poweroff", timeout=180)


def start_vm():
    if vm_state() == "poweroff":
        vbox("startvm", VM, "--type", "headless")
    wait_vm_state("running", timeout=120)


def wait_ready(timeout=300):
    deadline = time.time() + timeout
    while time.time() < deadline:
        result = guest_sh("echo guest-ready", timeout=30)
        if "guest-ready" in result.stdout:
            return
        time.sleep(3)
    raise RuntimeError("guest did not become ready for guestcontrol")


def snapshot_names():
    out = vbox("snapshot", VM, "list", "--machinereadable", check=False).stdout
    return [line.split("=")[1].strip('"') for line in out.splitlines() if line.startswith("Name=")]


def restore_snapshot(name):
    poweroff()
    vbox("snapshot", VM, "restore", name)
    # A snapshot of a running VM may carry saved RAM state; discard it so the
    # next boot is a cold boot with the guest page cache really gone.
    vbox("discardstate", VM, check=False)


def baseline_name():
    recorded = SHARE_HOST / "baseline.json"
    if recorded.is_file():
        data = json.loads(recorded.read_text())
        return data["snapshot"], data["gitRevision"]
    rev = run(["git", "rev-parse", "--short=12", "HEAD"], check=True).stdout.strip()
    return f"baseline-{rev}", run(["git", "rev-parse", "HEAD"]).stdout.strip()


def guest_java_command(workspace, mode, arguments):
    jars = sorted(p.name for p in (SHARE_HOST / "jars").glob("*.jar"))
    module_path = ":".join(f"{GUEST_HOME}/ozimdb/jars/{jar}" for jar in jars)
    return [GUEST_JAVA, "--module-path", module_path, "--add-modules", "ALL-MODULE-PATH",
            "--class-path", f"{GUEST_HOME}/ozimdb/fixture-classes",
            "org.ozimdb.test.qualified.QualifiedMain", workspace, mode, *arguments]


# The commit extension grows the seed transaction by mode, so the segment size
# that keeps the seed in segment 1 while the oversized trial frame still
# rotates is mode-sized (host-tuned in QualifiedLogFixtureAcceptanceTest).
STORAGE_SEGMENT_SIZES = {"NONE": 256, "HASH_CHAIN": 512, "SIGNED_HASH_CHAIN": 512}

STORAGE_EXCLUDED_JARS = {
    "ozimdb-internal-engine-0.1.0-SNAPSHOT.jar", "ozimdb-0.1.0-SNAPSHOT.jar",
    "ozimdb-cli-0.1.0-SNAPSHOT.jar", "ozimdb-examples-0.1.0-SNAPSHOT.jar",
}


def guest_storage_command(workspace, mode, arguments):
    # The log fixture module takes the name ozimdb.internal.engine, so the real
    # engine and its aggregate/CLI/examples jars stay off this module path.
    jars = sorted(p.name for p in (SHARE_HOST / "jars").glob("*.jar")
                  if p.name not in STORAGE_EXCLUDED_JARS)
    module_path = ":".join(f"{GUEST_HOME}/ozimdb/jars/{jar}" for jar in jars)
    module_path += f":{GUEST_HOME}/ozimdb/log-fixture-classes"
    return [GUEST_JAVA, "--module-path", module_path,
            "--module", "ozimdb.internal.engine/org.ozimdb.fixture.QualifiedLogMain",
            workspace, mode, *arguments]


def poll_marker(marker_path, timeout=240):
    deadline = time.time() + timeout
    while time.time() < deadline:
        result = guest_sh(f"test -f {marker_path} && echo EXISTS", timeout=60)
        if "EXISTS" in result.stdout:
            return True
        time.sleep(2)
    return False


def parse_properties(text):
    values = {}
    for line in text.splitlines():
        if "=" in line and not line.startswith(" "):
            key, value = line.split("=", 1)
            values[key.strip()] = value.strip()
    return values


def crash_cycle(workdir_guest, launch_arguments, snap_name, timeout=240, settle_seconds=0,
                storage=False):
    """Run one detached workload, snapshot it at its park marker, cold-boot the
    crash image. The workload is never resumed."""
    guest_sh_output(f"rm -f {workdir_guest}/boundary.marker")
    builder = guest_storage_command if storage else guest_java_command
    command = builder(workdir_guest, launch_arguments[0], launch_arguments[1:])
    start = run(guestcontrol("start", "--exe", command[0], "--", *command[1:]), check=False)
    if start.returncode != 0:
        raise RuntimeError(f"guest workload did not start:\n{start.stdout}\n{start.stderr}")
    if not poll_marker(f"{workdir_guest}/boundary.marker", timeout=timeout):
        raise RuntimeError("workload never reached its boundary marker (missed boundary or crash)")
    if settle_seconds:
        # Let guest writeback flush the parked workload's last writes to the
        # virtual disk, so a partial frame survives the snapshot as a torn image.
        time.sleep(settle_seconds)
    vbox("controlvm", VM, "pause")
    vbox("snapshot", VM, "take", snap_name)
    poweroff()
    restore_snapshot(snap_name)
    start_vm()
    wait_ready()


def matches(expected, actual):
    for token in expected.split("|"):
        if token.endswith("*"):
            if actual.startswith(token[:-1]):
                return True
        elif actual == token:
            return True
    return False


def assemble_record(trial_id, row, mode, index, git_revision, outcome, detail,
                    cycle_seconds, boundary, recovered):
    """Builds one trial record from parsed recovery output.

    Kept pure (no VM access) so test_run_trials.py can pin the record shape the
    Java verifier consumes; the two must not drift apart again.
    """
    profile = {}
    for key, value in recovered.items():
        if key.startswith("profile."):
            profile[key[len("profile."):]] = value
    return {
        "schemaVersion": 1,
        "trialId": trial_id,
        "row": row,
        "integrityMode": mode,
        "trialIndex": index,
        "gitRevision": git_revision,
        "outcome": outcome,
        "detail": detail,
        "cycleSeconds": cycle_seconds,
        "boundary": boundary,
        "harness": {"hypervisor": "VirtualBox 7.0.16", "hostIoCache": "off"},
        "recovered": {k[len("recovered."):]: v for k, v in recovered.items()
                      if k.startswith("recovered.")},
        "profile": profile,
    }


def run_trial(row, mode, index, spec, git_revision):
    trial_id = f"{row}-{mode}-{index}"
    workdir = f"{GUEST_HOME}/work/{trial_id}"
    snap_names = []
    started = time.time()
    detail = ""
    outcome = "failed"
    recovered = {}
    try:
        restore_snapshot(baseline_name()[0])
        start_vm()
        wait_ready()
        guest_sh_output(f"rm -rf {workdir} && mkdir -p {workdir}")
        for phase_index, phase in enumerate(spec["phases"]):
            if phase.get("setup"):
                command = guest_java_command(
                    workdir, mode,
                    ["workload", phase["scenario"], "NONE", "none", "0", "minusOne"])
                result = guest_run(command[0], command[1:], timeout=900)
                if result.returncode != 0 or "scenario.ok=true" not in result.stdout:
                    raise RuntimeError(
                        f"setup phase {phase['scenario']} failed rc={result.returncode}: "
                        f"{result.stdout[-500:]}\n{result.stderr[-500:]}")
                continue
            arguments = ["workload", phase["scenario"], phase["event"], phase["artifact"],
                         str(phase["occurrence"]), phase.get("partial", "minusOne")]
            if spec.get("storage"):
                arguments.append(str(STORAGE_SEGMENT_SIZES[mode]))
            snap = f"crash-{trial_id}-p{phase_index}"
            snap_names.append(snap)
            crash_cycle(workdir, [mode, *arguments], snap,
                        settle_seconds=phase.get("settle", 0),
                        storage=bool(spec.get("storage")))
        if spec.get("storage"):
            command = guest_storage_command(
                workdir, mode,
                ["recovery", "oversized", "NONE", "none", "0", "minusOne",
                 str(STORAGE_SEGMENT_SIZES[mode])])
        else:
            command = guest_java_command(workdir, mode, ["recovery"])
        result = guest_run(command[0], command[1:], timeout=600)
        recovered = parse_properties(result.stdout)
        if result.returncode != 0 or recovered.get("scenario.ok") != "true":
            detail = f"recovery phase failed rc={result.returncode}: {result.stdout[-500:]}"
        else:
            mismatches = []
            for key, expected in spec["expect"].items():
                actual = recovered.get(f"recovered.{key}", "")
                if not matches(expected, actual):
                    mismatches.append(f"{key}={actual or '<missing>'}, expected {expected}")
            if mismatches:
                detail = "verdict mismatch: " + "; ".join(mismatches)
            else:
                outcome = "passed"
    except Exception as exception:  # noqa: BLE001 - record any cycle failure as a failed trial
        detail = str(exception)
    finally:
        try:
            poweroff()
        except Exception:  # noqa: BLE001
            pass
        for snap in snap_names:
            vbox("snapshot", VM, "delete", snap, check=False)

    record = assemble_record(trial_id, row, mode, index, git_revision, outcome, detail,
                             round(time.time() - started, 1), spec["phases"], recovered)
    TRIALS_DIR.mkdir(parents=True, exist_ok=True)
    path = TRIALS_DIR / f"{trial_id}.json"
    path.write_text(json.dumps(record, indent=2) + "\n")
    return record


def phase(scenario, event, artifact, occurrence, partial="minusOne", settle=0):
    return {"scenario": scenario, "event": event, "artifact": artifact,
            "occurrence": occurrence, "partial": partial, "settle": settle}


def spec(phases, seed, trial, open_outcome="ok", storage=False):
    return {"phases": phases, "storage": storage,
            "expect": {"seed": seed, "trial": trial, "open": open_outcome}}


# Occurrence numbers are 0-based per artifact and were tuned against the
# deterministic fixture on the host (same operation sequence), in
# QualifiedFixtureAcceptanceTest. This table mirrors those host-tuned values;
# retuning a boundary means editing both places.
#
# VM-snapshot images differ from host-kill images in one class: an unforced
# frame still in the guest page cache is discarded with the snapshot, leaving
# a zero/torn region where the host (page cache intact after a process kill)
# showed a complete frame. Where the matrix assigns that image the fatal
# TL-04/CO-17 outcome, the verdict accepts CORRUPTION_DETECTED alongside the
# recoverable outcome (TX-00, TX-02, TX-03, TX-04, TL-03, TL-05, RC-02). The
# two-phase repair specs crash mid-mutation-write and then settle 8s before
# snapshotting, so guest writeback puts the short partial frame on the virtual
# disk and the repair path (truncate, abort, confirmation) is entered as tuned.
# RT-06 (oversized record) runs at the storage level with a narrow segment:
# at engine level it would need a record larger than the 64 MiB default
# segment. Rows without a spec are reported by `all` and make it exit nonzero,
# never a silent skip.
SEGMENT_TWO = "segment-0000000000000002.log"
CHECKPOINT_TWO = "checkpoint-0000000000000002"
SETUP_SEED = {"scenario": "setupSeed", "setup": True}
SPECS = {
    "CR-01": spec([phase("create", "AFTER_FORCE", "probe-", 0)], "absent", "absent", "ok|failure:*"),
    "CR-02": spec([phase("create", "AFTER_FORCE", "LOCK", 0)], "absent", "absent", "ok|failure:*"),
    "CR-03": spec([phase("create", "AFTER_PARTIAL_WRITE", "LOCK", 0)], "absent", "absent", "ok|failure:*"),
    "CR-04": spec([phase("create", "AFTER_PARTIAL_WRITE", "checkpoint-", 0, "zero")],
                 "absent", "absent", "failure:CREATION_INCOMPLETE|ok"),
    "CR-05": spec([phase("create", "AFTER_ATOMIC_MOVE", "checkpoint-0000000000000001", 0)],
                 "absent", "absent", "ok|failure:*"),
    "CR-06": spec([phase("create", "AFTER_PARTIAL_WRITE", "MANIFEST", 0)], "absent", "absent", "ok|failure:*"),
    "CR-07": spec([phase("create", "AFTER_ATOMIC_MOVE", "MANIFEST", 0)], "absent", "absent", "ok|failure:*"),
    "CR-08": spec([phase("create", "AFTER_DIRECTORY_SYNC", "/db", 0)], "absent", "absent"),
    "LS-03": spec([phase("hold", "NONE", "none", 0)], "visible", "absent"),
    "TX-00": spec([phase("commit", "BEFORE_FORCE", SEGMENT_ONE, 4)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "TX-02": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "TX-03": spec([phase("commit", "BEFORE_FORCE", SEGMENT_ONE, 5)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "TX-04": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 7)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "TX-05": spec([phase("commit", "AFTER_FORCE", SEGMENT_ONE, 6)], "visible", "visible"),
    "TX-08": spec([phase("rollback", "AFTER_FORCE", SEGMENT_ONE, 5)], "visible", "absent"),
    "TX-09": spec([phase("empty", "AFTER_FORCE", SEGMENT_ONE, 5)], "visible", "absent"),
    "TL-01": spec([phase("commit", "AFTER_FORCE", SEGMENT_ONE, 6)], "visible", "visible"),
    "TL-02": spec([phase("commit", "BEFORE_WRITE", SEGMENT_ONE, 7)], "visible", "absent"),
    "TL-03": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "TL-05": spec([phase("rotateSpanning", "AFTER_PARTIAL_WRITE", SEGMENT_TWO, 1)], "visible|absent",
                 "absent", "ok|failure:CORRUPTION_DETECTED"),
    "TL-06": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6, settle=8),
                   phase("reopen", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 0, settle=8)],
                  "visible", "absent"),
    "TL-07": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6, settle=8),
                   phase("reopen", "AFTER_PARTIAL_TRUNCATE", SEGMENT_ONE, 0)],
                  "visible", "absent"),
    "TL-08": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6, settle=8),
                   phase("reopen", "AFTER_FORCE", SEGMENT_ONE, 0)],
                  "visible", "absent"),
    "CP-02": spec([phase("checkpoint", "AFTER_PARTIAL_WRITE", CHECKPOINT_TWO, 0)], "visible", "visible"),
    "CP-03": spec([phase("checkpoint", "AFTER_FORCE", CHECKPOINT_TWO, 0)], "visible", "visible"),
    "CP-04": spec([phase("checkpoint", "AFTER_ATOMIC_MOVE", CHECKPOINT_TWO, 0)], "visible", "visible"),
    "CP-05": spec([phase("checkpoint", "AFTER_DIRECTORY_SYNC", "checkpoints", 2)], "visible", "visible"),
    "CP-06": spec([SETUP_SEED, phase("checkpointOnly", "AFTER_PARTIAL_WRITE", "MANIFEST", 0)],
                 "visible", "visible"),
    "CP-07": spec([phase("checkpoint", "AFTER_ATOMIC_MOVE", "MANIFEST", 1)], "visible", "visible"),
    "CP-08": spec([SETUP_SEED, phase("checkpointOnly", "AFTER_DIRECTORY_SYNC", "/db", 1)],
                 "visible", "visible"),
    "RC-01": spec([phase("commit", "AFTER_FORCE", SEGMENT_ONE, 6)], "visible", "visible"),
    "RC-02": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 7)], "visible|absent", "absent",
                 "ok|failure:CORRUPTION_DETECTED"),
    "RC-05": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6, settle=8),
                   phase("reopen", "AFTER_FORCE", SEGMENT_ONE, 1)],
                  "visible", "absent"),
    "RC-08": spec([phase("commit", "AFTER_FORCE", SEGMENT_ONE, 4)], "visible", "absent"),
    "RC-09": spec([phase("commit", "AFTER_PARTIAL_WRITE", SEGMENT_ONE, 6, settle=8),
                   phase("reopen", "BEFORE_FORCE", SEGMENT_ONE, 2)],
                  "visible", "absent"),
    "RT-02": spec([phase("rotate", "AFTER_PARTIAL_WRITE", SEGMENT_TWO, 0)],
                 "absent", "absent", "failure:CORRUPTION_DETECTED"),
    "RT-03": spec([phase("rotate", "AFTER_FORCE", SEGMENT_TWO, 0)], "visible", "absent"),
    "RT-04": spec([phase("rotate", "AFTER_DIRECTORY_SYNC", "mutations", 2)], "visible", "absent"),
    "RT-05": spec([phase("rotate", "AFTER_DIRECTORY_SYNC", "mutations", 2)], "visible", "absent"),
    "RT-07": spec([phase("rotateSpanning", "AFTER_FORCE", SEGMENT_TWO, 2)], "visible", "visible"),
    "RT-06": spec([phase("oversized", "AFTER_PARTIAL_WRITE", SEGMENT_TWO, 1, settle=8)],
                 "visible", "absent", storage=True),
}


def stage():
    source = (REPO / "src/acceptanceTest/java/org/ozimdb/storage/QualifiedFixtureSources.java").read_text()
    blocks = re.findall(r'"""(.*?)"""', source, re.S)
    if len(blocks) != 2:
        raise RuntimeError(f"expected 2 inline fixture sources, found {len(blocks)}")
    extracted = []
    for block in blocks:
        lines = block.splitlines()
        closing = lines[-1]
        indent = closing[:len(closing) - len(closing.lstrip())]
        lines = [line[len(indent):] if line.startswith(indent) else line for line in lines[:-1]]
        text = "\n".join(lines) + "\n"
        text = text.replace("\\\\", "\\")
        extracted.append(text)
    fixture_dir = SHARE_HOST / "fixture-src/org/ozimdb/test/qualified"
    fixture_dir.mkdir(parents=True, exist_ok=True)
    (fixture_dir / "Person.java").write_text(extracted[0])
    (fixture_dir / "QualifiedMain.java").write_text(extracted[1])
    key_source = (REPO / "src/acceptanceTest/java/org/ozimdb/storage/SigningKeySource.java").read_text()
    key_blocks = re.findall(r'"""(.*?)"""', key_source, re.S)
    if len(key_blocks) != 1:
        raise RuntimeError(f"expected 1 signing-key source block, found {len(key_blocks)}")
    key_lines = key_blocks[0].splitlines()
    closing = key_lines[-1]
    indent = closing[:len(closing) - len(closing.lstrip())]
    key_text = "\n".join(
        line[len(indent):] if line.startswith(indent) else line for line in key_lines[:-1]) + "\n"
    key_dir = SHARE_HOST / "fixture-src/org/ozimdb/test/key"
    key_dir.mkdir(parents=True, exist_ok=True)
    (key_dir / "FixtureSigningKey.java").write_text(key_text.replace("\\\\", "\\"))

    jars_dir = SHARE_HOST / "jars"
    jars_dir.mkdir(parents=True, exist_ok=True)
    jars = []
    for jar in sorted(REPO.glob("*/build/libs/*.jar")):
        if "sources" in jar.name or "javadoc" in jar.name or jar.relative_to(REPO).parts[0] == "buildSrc":
            continue
        shutil.copy2(jar, jars_dir / jar.name)
        jars.append(jar)
    if not jars:
        raise RuntimeError("no module jars found; run ./gradlew acceptance first")
    classes_dir = SHARE_HOST / "fixture-classes"
    if classes_dir.exists():
        shutil.rmtree(classes_dir)
    javac = shutil.which("javac")
    run([javac, "--release", "17", "-classpath", ":".join(str(j) for j in jars),
         "-d", str(classes_dir), str(fixture_dir / "Person.java"),
         str(fixture_dir / "QualifiedMain.java"), str(key_dir / "FixtureSigningKey.java")])
    built_log_fixture = REPO / "build/classes/java/logFixture"
    if not (built_log_fixture / "module-info.class").is_file():
        raise RuntimeError("logFixture classes missing; run ./gradlew :compileLogFixtureJava first")
    log_classes_dir = SHARE_HOST / "log-fixture-classes"
    if log_classes_dir.exists():
        shutil.rmtree(log_classes_dir)
    shutil.copytree(built_log_fixture, log_classes_dir)
    print(f"staged {len(jars)} jars and fixture classes into {SHARE_HOST}")


def setup():
    dirty = run(["git", "status", "--porcelain"]).stdout.strip()
    if dirty and "--allow-dirty" not in sys.argv:
        raise RuntimeError(
            "refusing to baseline a dirty tree (pass --allow-dirty for rig development):\n" + dirty)
    SHARE_HOST.mkdir(parents=True, exist_ok=True)
    start_vm()
    wait_ready(timeout=600)
    guest_sh_output(
        f"rm -rf {GUEST_HOME}/ozimdb/jars {GUEST_HOME}/ozimdb/fixture-classes "
        f"{GUEST_HOME}/ozimdb/log-fixture-classes && "
        f"mkdir -p {GUEST_HOME}/ozimdb/jars "
        f"{GUEST_HOME}/ozimdb/fixture-classes/org/ozimdb/test/qualified "
        f"{GUEST_HOME}/ozimdb/fixture-classes/org/ozimdb/test/key "
        f"{GUEST_HOME}/ozimdb/log-fixture-classes/org/ozimdb/fixture")
    jars = sorted((SHARE_HOST / "jars").glob("*.jar"))
    if not jars:
        raise RuntimeError("no staged jars; run stage first")
    # copyto in this VirtualBox build takes an explicit destination file per
    # source; --target-directory misbehaves, so copy file by file.
    for jar in jars:
        run(guestcontrol("copyto", str(jar), f"{GUEST_HOME}/ozimdb/jars/{jar.name}"))
    classes = sorted((SHARE_HOST / "fixture-classes").rglob("*.class"))
    for classes_path in classes:
        relative = classes_path.relative_to(SHARE_HOST / "fixture-classes")
        run(guestcontrol("copyto", str(classes_path),
                         f"{GUEST_HOME}/ozimdb/fixture-classes/{relative}"))
    log_classes = sorted((SHARE_HOST / "log-fixture-classes").rglob("*.class"))
    if not log_classes:
        raise RuntimeError("no staged log-fixture classes; run stage first")
    for classes_path in log_classes:
        relative = classes_path.relative_to(SHARE_HOST / "log-fixture-classes")
        run(guestcontrol("copyto", str(classes_path),
                         f"{GUEST_HOME}/ozimdb/log-fixture-classes/{relative}"))
    # Flush guest page cache before snapshotting: a live snapshot captures the
    # virtual disk, not dirty cache, so unsynced copies would restore as empty.
    guest_sh_output("sync")
    verify_guest_jars()
    version = guest_sh_output(f"{GUEST_JAVA} -version 2>&1 | head -1").strip()
    revision = run(["git", "rev-parse", "HEAD"]).stdout.strip()
    # Unique name per setup: deleting the current snapshot by name does not
    # reliably remove it, and restore by name would pick the oldest duplicate.
    name = f"baseline-{revision[:12]}-{int(time.time())}"
    vbox("snapshot", VM, "take", name)
    for old in snapshot_names():
        if (old.startswith("baseline-") or old.startswith("crash-")) and old != name:
            vbox("snapshot", VM, "delete", old, check=False)
    (SHARE_HOST / "baseline.json").write_text(json.dumps(
        {"snapshot": name, "gitRevision": revision, "javaVersionOutput": version}, indent=2) + "\n")
    print(f"baseline snapshot {name} taken; guest java: {version}")
    print("pin this exact javaVersion in docs/testing/qualified-profile.json")
    # Post-restore smoke check: the snapshot just taken must restore with the
    # staged jars intact (guards the page-cache-before-snapshot trap).
    restore_snapshot(name)
    start_vm()
    wait_ready(timeout=600)
    verify_guest_jars()
    poweroff()


def verify_guest_jars():
    import hashlib

    expected = {}
    for jar in sorted((SHARE_HOST / "jars").glob("*.jar")):
        expected[jar.name] = hashlib.md5(jar.read_bytes()).hexdigest()
    listing = guest_sh_output(f"md5sum {GUEST_HOME}/ozimdb/jars/*.jar")
    actual = {}
    for line in listing.splitlines():
        parts = line.split()
        if len(parts) == 2:
            actual[Path(parts[1]).name] = parts[0]
    if actual != expected:
        raise RuntimeError(f"staged jars do not match in the guest: expected {expected}, got {actual}")


def canary():
    workdir = f"{GUEST_HOME}/canary"
    snap = "canary-crash"
    restore_snapshot(baseline_name()[0])
    start_vm()
    wait_ready()
    guest_sh_output(f"rm -rf {workdir} && mkdir -p {workdir}")
    script = (
        f"printf 'forced-content\\n' > {workdir}/forced.txt && sync && "
        f"printf 'unforced-content\\n' > {workdir}/unforced.txt && "
        f"printf 'tmpfs-content\\n' > /dev/shm/canary-tmpfs.txt && "
        f"touch {workdir}/marker && sleep 600")
    start = run(guestcontrol("start", "--exe", "/bin/sh", "--", "-c", script), check=False)
    if start.returncode != 0:
        raise RuntimeError(f"canary start failed:\n{start.stdout}\n{start.stderr}")
    if not poll_marker(f"{workdir}/marker"):
        raise RuntimeError("canary never reached its marker")
    vbox("controlvm", VM, "pause")
    vbox("snapshot", VM, "take", snap)
    poweroff()
    restore_snapshot(snap)
    start_vm()
    wait_ready()
    checks = guest_sh_output(
        f"echo forced=$(cat {workdir}/forced.txt 2>/dev/null); "
        f"echo unforced-exists=$(test -f {workdir}/unforced.txt && echo yes || echo no); "
        f"echo tmpfs-exists=$(test -f /dev/shm/canary-tmpfs.txt && echo yes || echo no)")
    values = parse_properties(checks)
    poweroff()
    vbox("snapshot", VM, "delete", snap, check=False)
    ok = (values.get("forced") == "forced-content" and values.get("tmpfs-exists") == "no"
          and values.get("unforced-exists") == "no")
    print(json.dumps({**values, "canary": "passed" if ok else "FAILED"}, indent=2))
    return 0 if ok else 1


def canary_with_retries(attempts=3):
    # The unforced file can occasionally be written back before the pause under
    # load; retry the cycle rather than passing on a raced writeback.
    for attempt in range(1, attempts + 1):
        if canary() == 0:
            return 0
        print(f"canary attempt {attempt} failed; retrying")
    return 1


def load_profile():
    return json.loads((REPO / "docs/testing/qualified-profile.json").read_text())


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    command = argv[1]
    if command == "stage":
        stage()
        return 0
    if command == "setup":
        setup()
        return 0
    if command == "canary":
        return canary_with_retries()
    if command == "trial":
        _, _, row, mode, index = argv
        if row not in SPECS:
            print(f"no spec for row {row}", file=sys.stderr)
            return 2
        _, revision = baseline_name()
        record = run_trial(row, mode, int(index), SPECS[row], revision)
        print(f"{record['trialId']}: {record['outcome']} ({record['detail']}) "
              f"in {record['cycleSeconds']}s")
        return 0 if record["outcome"] == "passed" else 1
    if command == "all":
        dirty = run(["git", "status", "--porcelain"]).stdout.strip()
        if dirty:
            print("refusing to run trials on a dirty tree:\n" + dirty, file=sys.stderr)
            return 1
        if canary_with_retries() != 0:
            print("canary failed; no trial counts until the rig is sound", file=sys.stderr)
            return 1
        profile = load_profile()
        _, revision = baseline_name()
        head = run(["git", "rev-parse", "HEAD"]).stdout.strip()
        if revision != head:
            print(f"baseline revision {revision} != HEAD {head}; rerun setup", file=sys.stderr)
            return 1
        failures = []
        skipped = []
        for row in profile["applicableRows"]:
            if row not in SPECS:
                skipped.append(row)
                print(f"SKIP {row}: no rig spec (a required trial, not a pass)")
                continue
            for mode in profile["integrityModes"]:
                for index in range(1, profile["trialsPerCell"] + 1):
                    record = run_trial(row, mode, index, SPECS[row], revision)
                    print(f"{record['trialId']}: {record['outcome']} in {record['cycleSeconds']}s")
                    if record["outcome"] != "passed":
                        failures.append(record["trialId"])
        if skipped:
            print("rows without a rig spec: " + ", ".join(skipped))
        if failures:
            print("failed trials: " + ", ".join(failures))
        return 1 if (failures or skipped) else 0
    print(f"unknown subcommand {command}", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
