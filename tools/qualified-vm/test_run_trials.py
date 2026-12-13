#!/usr/bin/env python3
"""Contract test for the trial record shape.

The Java verifier (QualifiedEvidence) consumes these records; this test pins
the rig side of that contract without needing the VM. Run with:
python3 tools/qualified-vm/test_run_trials.py
"""

import unittest

import run_trials


class AssembleRecordContractTest(unittest.TestCase):
    def test_record_shape_matches_verifier_expectations(self):
        recovered = {
            "scenario.ok": "true",
            "recovered.open": "ok",
            "recovered.snapshot": "1",
            "recovered.seed": "visible",
            "recovered.trial": "absent",
            "recovered.lockRetained": "true",
            "recovered.artifacts": "mutations/segment-0000000000000001.log",
            "profile.osName": "Linux",
            "profile.osArch": "amd64",
            "profile.javaVersion": "17.0.21.1",
            "profile.javaVendor": "Ubuntu",
            "profile.kernelVersion": "6.8.0-155-generic",
            "profile.cpuModel": "Test CPU",
            "profile.filesystemType": "ext4",
            "profile.filesystemDevice": "/dev/sda2",
            "profile.filesystemMountOptions": "rw,relatime",
            "profile.durabilityProfile": "strictLocal",
            "profile.jvmInputArguments": "--module-path=/x.jar",
            "profile.gcCollectors": "G1 Young Generation;G1 Old Generation",
        }
        record = run_trials.assemble_record(
            "TX-05-NONE-1", "TX-05", "NONE", 1, "abc123", "passed", "", 1.0,
            [{"scenario": "commit"}], recovered)

        self.assertEqual(record["harness"],
                         {"hypervisor": "VirtualBox 7.0.16", "hostIoCache": "off"})
        # Every profile value the verifier requires must be a non-blank string:
        # the verifier rejects missing/null/array-typed required fields.
        for field in ("osName", "osArch", "javaVersion", "javaVendor", "kernelVersion",
                      "cpuModel", "filesystemType", "filesystemDevice",
                      "filesystemMountOptions", "durabilityProfile",
                      "jvmInputArguments", "gcCollectors"):
            value = record["profile"][field]
            self.assertIsInstance(value, str, field)
            self.assertTrue(value.strip(), field)
        self.assertEqual(record["recovered"]["lockRetained"], "true")
        self.assertEqual(record["recovered"]["open"], "ok")
        self.assertEqual(record["trialId"], "TX-05-NONE-1")


if __name__ == "__main__":
    unittest.main()
