#!/usr/bin/env python3
"""Verify a downloaded NepType release file against the published release metadata.

    python3 scripts/verify-release.py mac ~/Downloads/NepType-0.1.11-macos-universal.dmg
    python3 scripts/verify-release.py windows ~/Downloads/NepType-0.1.8-preview.1-windows-x64-setup.exe

Reads landing-page/mac-release.json or landing-page/windows-release.json. Downloads and runs nothing.
Checks byte count and SHA-256, then the Mac signature/notarization ticket/Gatekeeper assessment on
macOS or the Windows PE certificate table. Exit status 0 means every performed check passed.
Use --skip-signature to check only the byte count and SHA-256.
"""
import argparse
import hashlib
import json
import platform as host_platform
import re
import shutil
import struct
import subprocess
import sys
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any, Callable

ROOT = Path(__file__).resolve().parents[1]
METADATA_PATHS = {
    "mac": ROOT / "landing-page/mac-release.json",
    "windows": ROOT / "landing-page/windows-release.json",
}
SHA256 = re.compile(r"^[0-9a-f]{64}$")


class ReleaseError(Exception):
    """The release metadata or a command argument is malformed."""


class PeError(ValueError):
    """The downloaded executable is not a readable PE file."""


@dataclass(frozen=True)
class Check:
    name: str
    status: str
    detail: str


@dataclass(frozen=True)
class Verification:
    platform: str
    version: str
    file: str
    metadata: str
    checks: tuple[Check, ...]
    build: str | None = None
    source_commit: str | None = None

    @property
    def ok(self) -> bool:
        return all(check.status == "pass" for check in self.checks)

    def as_dict(self) -> dict[str, Any]:
        return asdict(self) | {"ok": self.ok}


def read_metadata(platform: str, path: Path | None = None) -> tuple[dict[str, Any], Path]:
    if platform not in METADATA_PATHS:
        raise ReleaseError(f"unknown platform {platform!r}")
    path = path or METADATA_PATHS[platform]
    try:
        metadata = json.loads(path.read_text(encoding="utf8"))
    except FileNotFoundError:
        raise ReleaseError(f"release metadata not found: {path}") from None
    except (OSError, json.JSONDecodeError) as error:
        raise ReleaseError(f"cannot read release metadata {path}: {error}") from None
    return validate_metadata(platform, metadata), path


def validate_metadata(platform: str, metadata: Any) -> dict[str, Any]:
    if not isinstance(metadata, dict):
        raise ReleaseError("release metadata must be a JSON object")
    if platform not in METADATA_PATHS:
        raise ReleaseError(f"unknown platform {platform!r}")
    for key in ("version", "url"):
        if not isinstance(metadata.get(key), str) or not metadata[key]:
            raise ReleaseError(f"release metadata has no {key}")
    if not metadata["url"].startswith("https://"):
        raise ReleaseError("release metadata URL must use https")
    if not isinstance(metadata.get("sha256"), str) or not SHA256.fullmatch(metadata["sha256"]):
        raise ReleaseError("release metadata sha256 must be 64 lowercase hexadecimal characters")
    if type(metadata.get("bytes")) is not int or metadata["bytes"] <= 0:
        raise ReleaseError("release metadata bytes must be a positive whole number")
    if platform == "windows":
        if metadata.get("verified") is not True:
            raise ReleaseError("Windows release metadata is not verified")
        if metadata.get("signing") not in ("signed", "unsigned"):
            raise ReleaseError("Windows release metadata signing must be signed or unsigned")
    return metadata


def digest_file(path: Path) -> tuple[int, str]:
    digest = hashlib.sha256()
    total = 0
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            total += len(block)
            digest.update(block)
    return total, digest.hexdigest()


def verify_file(path: Path, metadata: dict[str, Any]) -> list[Check]:
    try:
        total, sha256 = digest_file(path)
    except OSError as error:
        return [Check("file", "fail", f"cannot read {path}: {error}")]
    checks = []
    if total == metadata["bytes"]:
        checks.append(Check("size", "pass", f"{total:,} bytes"))
    else:
        checks.append(Check("size", "fail", f"expected {metadata['bytes']:,} bytes, got {total:,}"))
    if sha256 == metadata["sha256"]:
        checks.append(Check("sha256", "pass", sha256))
    else:
        checks.append(Check("sha256", "fail", f"expected {metadata['sha256']}, got {sha256}"))
    return checks


def _tool_summary(done: Any, fallback: str) -> str:
    text = "\n".join(part for part in (getattr(done, "stdout", ""), getattr(done, "stderr", "")) if part)
    lines = [" ".join(line.split()) for line in text.splitlines() if line.strip()]
    return lines[-1][:240] if lines else fallback


def verify_mac_signature(
    path: Path,
    runner: Callable[..., Any] = subprocess.run,
    which: Callable[[str], str | None] = shutil.which,
    system: str | None = None,
) -> list[Check]:
    if system is None:
        system = host_platform.system()
    if system != "Darwin":
        return [Check("signature", "fail", "Mac signature checks need macOS; use --skip-signature for bytes and SHA-256 only")]
    checks = []
    commands = [
        ("codesign", ["codesign", "--verify", "--strict", "--verbose=2", str(path)]),
        ("stapler", ["xcrun", "stapler", "validate", str(path)]),
        ("spctl", ["spctl", "--assess", "--type", "open", "--context", "context:primary-signature", "--verbose=2", str(path)]),
    ]
    for name, command in commands:
        if which(command[0]) is None:
            checks.append(Check(name, "fail", f"{command[0]} not found"))
            continue
        done = runner(command, capture_output=True, text=True, timeout=120, check=False)
        if done.returncode == 0:
            detail = {"codesign": "valid", "stapler": "ticket stapled", "spctl": "accepted"}[name]
            checks.append(Check(name, "pass", detail))
        else:
            checks.append(Check(name, "fail", _tool_summary(done, f"exit status {done.returncode}")))
    return checks


def pe_certificate_table(path: Path) -> tuple[bool, int]:
    """Return (present, byte length) for the PE security directory (certificate table)."""
    file_size = path.stat().st_size
    with path.open("rb") as stream:
        header = stream.read(64)
        if len(header) < 64 or header[:2] != b"MZ":
            raise PeError("not an MZ executable")
        pe_offset = struct.unpack_from("<I", header, 0x3C)[0]
        if pe_offset > file_size - 24:
            raise PeError("PE header lies outside the file")
        stream.seek(pe_offset)
        coff = stream.read(24)
        if len(coff) < 24 or coff[:4] != b"PE\0\0":
            raise PeError("missing PE header")
        optional_size = struct.unpack_from("<H", coff, 20)[0]
        if optional_size == 0 or pe_offset + 24 + optional_size > file_size:
            raise PeError("optional header lies outside the file")
        optional = stream.read(optional_size)
    if len(optional) < 2:
        raise PeError("optional header is too short")
    magic = struct.unpack_from("<H", optional, 0)[0]
    if magic == 0x10B:
        count_offset, directories_offset = 92, 96
    elif magic == 0x20B:
        count_offset, directories_offset = 108, 112
    else:
        raise PeError(f"unknown optional header magic 0x{magic:04x}")
    if len(optional) < count_offset + 4:
        raise PeError("optional header has no data-directory count")
    directory_count = struct.unpack_from("<I", optional, count_offset)[0]
    entry_offset = directories_offset + 4 * 8
    if directory_count <= 4 or len(optional) < entry_offset + 8:
        return False, 0
    offset, length = struct.unpack_from("<II", optional, entry_offset)
    if offset == 0 and length == 0:
        return False, 0
    if offset == 0 or length == 0 or offset + length > file_size:
        raise PeError("certificate table lies outside the file")
    return True, length


def verify_windows_signature(path: Path, metadata: dict[str, Any]) -> list[Check]:
    expected_present = metadata["signing"] == "signed"
    try:
        present, length = pe_certificate_table(path)
    except (OSError, PeError) as error:
        return [Check("pe-certificate-table", "fail", str(error))]
    if present == expected_present:
        detail = f"certificate table present ({length} bytes)" if present else "certificate table empty (unsigned)"
        return [Check("pe-certificate-table", "pass", detail)]
    detail = "expected no certificate table for an unsigned release" if not expected_present else "expected a certificate table for a signed release"
    return [Check("pe-certificate-table", "fail", detail)]


def verify_release(
    platform: str,
    path: Path,
    metadata: dict[str, Any],
    metadata_path: Path | None = None,
    *,
    skip_signature: bool = False,
    runner: Callable[..., Any] = subprocess.run,
    which: Callable[[str], str | None] = shutil.which,
    system: str | None = None,
) -> Verification:
    metadata = validate_metadata(platform, metadata)
    path = Path(path).expanduser()
    checks: list[Check] = []
    if not path.is_file():
        checks.append(Check("file", "fail", f"not a file: {path}"))
    else:
        checks.extend(verify_file(path, metadata))
        if not skip_signature and all(check.status == "pass" for check in checks):
            if platform == "mac":
                checks.extend(verify_mac_signature(path, runner=runner, which=which, system=system))
            else:
                checks.extend(verify_windows_signature(path, metadata))
    label = metadata_path or METADATA_PATHS.get(platform)
    return Verification(
        platform=platform,
        version=metadata["version"],
        file=str(path),
        metadata=str(label) if label else "",
        checks=tuple(checks),
        build=metadata.get("build") if isinstance(metadata.get("build"), str) else None,
        source_commit=metadata.get("sourceCommit") if isinstance(metadata.get("sourceCommit"), str) else None,
    )


def render(result: Verification) -> str:
    title = f"{'Mac' if result.platform == 'mac' else 'Windows'} {result.version}"
    if result.build:
        title += f" (build {result.build})"
    lines = [title]
    if result.source_commit:
        lines.append(f"Source commit: {result.source_commit}")
    lines.append(f"File: {result.file}")
    for check in result.checks:
        lines.append(f"{check.status.upper():<4}  {check.name:<20} {check.detail}")
    lines.append(f"Result: {'verified' if result.ok else 'FAILED'}")
    return "\n".join(lines)


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Verify a downloaded NepType release file against its published metadata.")
    parser.add_argument("platform", choices=["mac", "windows"])
    parser.add_argument("file", type=Path)
    parser.add_argument("--metadata", type=Path, help="release metadata JSON (defaults to landing-page/<platform>-release.json)")
    parser.add_argument("--skip-signature", action="store_true", help="check byte count and SHA-256 only")
    parser.add_argument("--json", action="store_true", help="print machine-readable JSON")
    args = parser.parse_args(argv)
    try:
        metadata, metadata_path = read_metadata(args.platform, args.metadata)
    except ReleaseError as error:
        print(f"verify-release: {error}", file=sys.stderr)
        return 2
    result = verify_release(
        args.platform,
        args.file,
        metadata,
        metadata_path=metadata_path,
        skip_signature=args.skip_signature,
    )
    print(json.dumps(result.as_dict(), indent=2) if args.json else render(result))
    return 0 if result.ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
