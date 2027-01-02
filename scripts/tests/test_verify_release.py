"""scripts/verify-release.py: local release files against published metadata. No network and no
release binary download: fixtures are temporary files with synthetic metadata."""
import contextlib
import importlib.util
import io
import json
import struct
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("verify_release", ROOT / "scripts/verify-release.py")
verify = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(verify)


def metadata(platform, data):
    value = {
        "version": "0.1.0" if platform == "mac" else "0.1.0-preview.1",
        "url": "https://example.invalid/release/file",
        "sha256": verify.hashlib.sha256(data).hexdigest(),
        "bytes": len(data),
        "sourceCommit": "a" * 40,
    }
    if platform == "mac":
        value["build"] = "7"
    else:
        value.update({"verified": True, "signing": "unsigned", "systemKeyboard": True})
    return value


def pe_image(*, magic=0x20B, certificate=b"", directory_count=16):
    """A minimal PE header with an optional certificate table after the headers."""
    optional_size = 240 if magic == 0x20B else 224
    directories = 112 if magic == 0x20B else 96
    count_offset = 108 if magic == 0x20B else 92
    pe_offset = 0x80
    certificate_offset = pe_offset + 24 + optional_size
    header = bytearray(certificate_offset)
    header[0:2] = b"MZ"
    struct.pack_into("<I", header, 0x3C, pe_offset)
    header[pe_offset:pe_offset + 4] = b"PE\0\0"
    struct.pack_into("<H", header, pe_offset + 20, optional_size)
    optional = pe_offset + 24
    struct.pack_into("<H", header, optional, magic)
    struct.pack_into("<I", header, optional + count_offset, directory_count)
    if certificate:
        struct.pack_into("<II", header, optional + directories + 4 * 8, certificate_offset, len(certificate))
    return bytes(header) + certificate


class TemporaryFiles(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)

    def file(self, name, data):
        path = self.root / name
        path.write_bytes(data)
        return path


class VerifyReleaseTests(TemporaryFiles):
    def test_current_public_metadata_is_valid(self):
        for platform in ("mac", "windows"):
            meta, path = verify.read_metadata(platform)
            verify.validate_metadata(platform, meta)
            self.assertTrue(path.is_file())
            self.assertEqual(verify.METADATA_PATHS[platform], path)

    def test_matching_size_and_hash_pass_without_signature_checks(self):
        data = b"synthetic release bytes"
        path = self.file("release", data)
        for platform in ("mac", "windows"):
            result = verify.verify_release(platform, path, metadata(platform, data), skip_signature=True)
            self.assertTrue(result.ok)
            self.assertEqual([(c.name, c.status) for c in result.checks], [("size", "pass"), ("sha256", "pass")])
            self.assertEqual(result.version, metadata(platform, data)["version"])

    def test_size_and_hash_mismatches_are_named(self):
        data = b"synthetic release bytes"
        path = self.file("release", data)
        meta = metadata("mac", data)
        meta["bytes"] += 1
        meta["sha256"] = "0" * 64
        result = verify.verify_release("mac", path, meta, skip_signature=True)
        self.assertFalse(result.ok)
        self.assertEqual(result.checks[0], verify.Check("size", "fail", f"expected {len(data) + 1:,} bytes, got {len(data):,}"))
        self.assertIn("expected " + "0" * 64, result.checks[1].detail)
        self.assertEqual(verify.render(result).splitlines()[-1], "Result: FAILED")

    def test_missing_file_fails_as_a_check(self):
        result = verify.verify_release("mac", self.root / "absent.dmg", metadata("mac", b"x"))
        self.assertFalse(result.ok)
        self.assertEqual(result.checks, (verify.Check("file", "fail", f"not a file: {self.root / 'absent.dmg'}"),))

    def test_metadata_validation_names_bad_values(self):
        meta = metadata("mac", b"x")
        for change, text in [
            ({"sha256": "A" * 64}, "sha256"),
            ({"bytes": 0}, "bytes"),
            ({"bytes": True}, "bytes"),
            ({"url": "http://example.invalid/file"}, "https"),
            ({"version": ""}, "version"),
        ]:
            with self.assertRaises(verify.ReleaseError) as error:
                verify.validate_metadata("mac", {**meta, **change})
            self.assertIn(text, str(error.exception))
        for change, text in [({"verified": False}, "not verified"), ({"signing": "maybe"}, "signing")]:
            with self.assertRaises(verify.ReleaseError) as error:
                verify.validate_metadata("windows", {**metadata("windows", b"x"), **change})
            self.assertIn(text, str(error.exception))

    def test_read_metadata_reports_missing_and_bad_json(self):
        with self.assertRaises(verify.ReleaseError):
            verify.read_metadata("mac", self.root / "absent.json")
        bad = self.file("bad.json", b"{")
        with self.assertRaises(verify.ReleaseError):
            verify.read_metadata("mac", bad)


class WindowsSignatureTests(TemporaryFiles):
    def test_unsigned_release_requires_an_empty_certificate_table(self):
        data = pe_image()
        path = self.file("setup.exe", data)
        meta = metadata("windows", data)
        result = verify.verify_release("windows", path, meta)
        self.assertTrue(result.ok)
        self.assertEqual(result.checks[-1].name, "pe-certificate-table")
        self.assertIn("empty", result.checks[-1].detail)

    def test_signed_release_requires_a_certificate_table(self):
        cert = b"\x30" * 32
        path = self.file("signed.exe", pe_image(certificate=cert))
        data = path.read_bytes()
        meta = {**metadata("windows", data), "signing": "signed"}
        result = verify.verify_release("windows", path, meta)
        self.assertTrue(result.ok)
        self.assertEqual(result.checks[-1].detail, "certificate table present (32 bytes)")
        present, length = verify.pe_certificate_table(path)
        self.assertTrue(present)
        self.assertEqual(length, 32)

    def test_presence_must_match_signing_label(self):
        cert = b"\x30" * 32
        data = pe_image(certificate=cert)
        path = self.file("signed.exe", data)
        signed = metadata("windows", data)
        signed["signing"] = "unsigned"
        result = verify.verify_release("windows", path, signed)
        self.assertFalse(result.ok)
        self.assertEqual(result.checks[-1].status, "fail")
        self.assertIn("expected no certificate table", result.checks[-1].detail)
        self.assertFalse(verify.verify_release("windows", self.file("unsigned.exe", pe_image()), {**signed, "signing": "signed", "bytes": len(pe_image()), "sha256": verify.hashlib.sha256(pe_image()).hexdigest()}).ok)

    def test_pe32_and_short_directory_tables_read(self):
        self.assertFalse(verify.pe_certificate_table(self.file("x86.exe", pe_image(magic=0x10B)))[0])
        self.assertFalse(verify.pe_certificate_table(self.file("short.exe", pe_image(directory_count=4)))[0])

    def test_bad_or_outside_certificate_table_fails(self):
        for name, data in [
            ("mz.exe", b"not an exe"),
            ("pe.exe", b"MZ" + b"\0" * 62),
            ("outside.exe", pe_image(certificate=b"\x30" * 32)[:-1]),
        ]:
            path = self.file(name, data)
            meta = {**metadata("windows", data), "signing": "signed" if name == "outside.exe" else "unsigned"}
            result = verify.verify_release("windows", path, meta)
            self.assertFalse(result.ok, name)
            self.assertEqual(result.checks[-1].status, "fail")


class MacSignatureTests(TemporaryFiles):
    def done(self, code=0, stdout="", stderr=""):
        return subprocess_result(code, stdout, stderr)

    def test_mac_checks_run_all_three_tools(self):
        path = self.root / "NepType.dmg"
        calls = []

        def runner(command, **options):
            calls.append((command, options))
            return self.done()

        checks = verify.verify_mac_signature(path, runner=runner, which=lambda tool: f"/usr/bin/{tool}", system="Darwin")
        self.assertEqual([(c.name, c.status) for c in checks], [("codesign", "pass"), ("stapler", "pass"), ("spctl", "pass")])
        self.assertEqual([call[0] for call in calls], [
            ["codesign", "--verify", "--strict", "--verbose=2", str(path)],
            ["xcrun", "stapler", "validate", str(path)],
            ["spctl", "--assess", "--type", "open", "--context", "context:primary-signature", "--verbose=2", str(path)],
        ])
        self.assertTrue(all(call[1]["check"] is False for call in calls))

    def test_a_failed_mac_tool_stops_with_its_message(self):
        path = self.root / "NepType.dmg"
        outputs = {
            "codesign": self.done(),
            "xcrun": self.done(1, stderr="The validate action failed!\n"),
            "spctl": self.done(),
        }
        checks = verify.verify_mac_signature(path, runner=lambda command, **_: outputs[command[0]], which=lambda _: "/usr/bin/tool", system="Darwin")
        self.assertEqual([c.status for c in checks], ["pass", "fail", "pass"])
        self.assertIn("The validate action failed!", checks[1].detail)

    def test_missing_tool_or_non_mac_fails(self):
        path = self.root / "NepType.dmg"
        checks = verify.verify_mac_signature(path, runner=lambda *_, **__: self.done(), which=lambda tool: None if tool == "codesign" else "/usr/bin/" + tool, system="Darwin")
        self.assertEqual(checks[0], verify.Check("codesign", "fail", "codesign not found"))
        checks = verify.verify_mac_signature(path, system="Linux")
        self.assertEqual(checks[0].status, "fail")
        self.assertIn("macOS", checks[0].detail)

    def test_skip_signature_does_not_call_tools(self):
        data = b"synthetic dmg"
        path = self.file("NepType.dmg", data)
        def fail(*args, **kwargs):
            raise AssertionError("signature tool called")
        result = verify.verify_release("mac", path, metadata("mac", data), skip_signature=True, runner=fail, which=fail)
        self.assertTrue(result.ok)
        self.assertEqual([c.name for c in result.checks], ["size", "sha256"])


def subprocess_result(code, stdout="", stderr=""):
    return mock.Mock(returncode=code, stdout=stdout, stderr=stderr)


class CommandLineTests(TemporaryFiles):
    def test_json_output_and_exit_status(self):
        data = b"synthetic release"
        path = self.file("release", data)
        meta = metadata("mac", data)
        meta_path = self.file("mac-release.json", json.dumps(meta).encode())
        out = io.StringIO()
        with contextlib.redirect_stdout(out):
            code = verify.main(["mac", str(path), "--metadata", str(meta_path), "--skip-signature", "--json"])
        self.assertEqual(code, 0)
        printed = json.loads(out.getvalue())
        self.assertTrue(printed["ok"])
        self.assertEqual(printed["file"], str(path))
        self.assertEqual([c["name"] for c in printed["checks"]], ["size", "sha256"])
        self.assertFalse((self.root / "anything-downloaded").exists())

    def test_bad_metadata_returns_usage_error(self):
        err = io.StringIO()
        with contextlib.redirect_stderr(err):
            code = verify.main(["mac", str(self.root / "release"), "--metadata", str(self.root / "absent.json")])
        self.assertEqual(code, 2)
        self.assertIn("release metadata not found", err.getvalue())


if __name__ == "__main__":
    unittest.main()
