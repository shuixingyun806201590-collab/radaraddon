#!/usr/bin/env python3
"""Offline, reversible IF upload workaround for the archived R7 test build.

Python 3.11+. Preview (default):
  python tools/ai/apply_farmesh_upload_compat.py --game-dir PATH
Apply, after fully exiting every Minecraft process using this instance:
  python tools/ai/apply_farmesh_upload_compat.py --game-dir PATH --apply --game-closed
Restore preview / apply:
  python tools/ai/apply_farmesh_upload_compat.py --game-dir PATH --restore BACKUP_DIR
  python tools/ai/apply_farmesh_upload_compat.py --game-dir PATH --restore BACKUP_DIR --apply --game-closed

--game-closed is the operator's explicit assertion, not process detection. Do not
launch or edit the instance during a write. No running uploader, VBO, mod JAR,
other setting or game process is changed. Only ImmediatelyFast 1.2.18+1.20.4 is
accepted, as identified in the archived rain-if-upload-off-r7/latest.log.gz.
That machine's result does not establish a benefit on every GPU or workload.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import stat
import sys
import tempfile
import tomllib
import uuid
import zipfile


IF_VERSION = "1.2.18+1.20.4"
CONFIG = Path("config/immediatelyfast.json")
BACKUPS = "radaraddon-backups"
KIND = "farmesh-if-upload-compat-v1"
FIELD = "fast_buffer_upload"


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def unique_pairs(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate JSON key: {key}")
        result[key] = value
    return result


def reject_constant(value):
    raise ValueError(f"non-JSON numeric constant: {value}")


def read_json(data: bytes):
    return json.loads(data.decode("utf-8-sig"), object_pairs_hook=unique_pairs,
                      parse_constant=reject_constant)


def patch_config(before: bytes) -> bytes:
    """Replace exactly the top-level boolean token, preserving all other bytes."""
    values = read_json(before)
    if not isinstance(values, dict) or type(values.get(FIELD)) is not bool:
        raise ValueError(f"config must contain top-level boolean {FIELD}")
    if values[FIELD] is False:
        return before
    bom = b"\xef\xbb\xbf" if before.startswith(b"\xef\xbb\xbf") else b""
    source = before[len(bom):].decode("utf-8")
    decoder = json.JSONDecoder()

    def skip_ws(index):
        while index < len(source) and source[index] in " \t\r\n":
            index += 1
        return index

    index = skip_ws(0) + 1  # root object already validated by read_json
    while True:
        index = skip_ws(index)
        key, index = decoder.raw_decode(source, index)
        index = skip_ws(index) + 1  # colon
        start = skip_ws(index)
        _, end = decoder.raw_decode(source, start)
        if key == FIELD:
            after = bom + (source[:start] + "false" + source[end:]).encode("utf-8")
            if read_json(after) != {**values, FIELD: False}:
                raise ValueError("configuration preservation check failed")
            return after
        index = skip_ws(end) + 1  # comma; FIELD is known to exist later


def manifest_version(data: bytes) -> str | None:
    """Read the main manifest section, including standard continuation lines."""
    unfolded = []
    for line in data.decode("utf-8").splitlines():
        if not line:
            break
        if line.startswith(" "):
            if not unfolded:
                raise ValueError("invalid manifest continuation")
            unfolded[-1] += line[1:]
        else:
            unfolded.append(line)
    versions = [line.split(":", 1)[1].strip() for line in unfolded
                if line.split(":", 1)[0].lower() == "implementation-version"]
    if len(versions) > 1:
        raise ValueError("duplicate manifest Implementation-Version")
    return versions[0] if versions else None


def inspect_if(game: Path) -> dict:
    mods = game / "mods"
    if not mods.is_dir():
        raise ValueError(f"missing mods directory: {mods}")
    matches = []
    for jar in sorted(mods.iterdir()):
        if not jar.is_file() or jar.suffix.lower() != ".jar":
            continue
        try:
            with zipfile.ZipFile(jar) as archive:
                if "META-INF/mods.toml" not in archive.namelist():
                    continue
                metadata = tomllib.loads(archive.read("META-INF/mods.toml").decode("utf-8"))
                entries = metadata.get("mods", [])
                if not isinstance(entries, list) or any(not isinstance(mod, dict) for mod in entries):
                    raise ValueError(f"invalid Forge mod list in {jar.name}")
                for mod in entries:
                    if mod.get("modId") != "immediatelyfast":
                        continue
                    version = mod.get("version")
                    if version == "${file.jarVersion}":
                        version = manifest_version(archive.read("META-INF/MANIFEST.MF"))
                    if metadata.get("modLoader") != "javafml" or version != IF_VERSION:
                        raise ValueError(f"unsupported ImmediatelyFast build in {jar.name}: {version!r}; expected Forge {IF_VERSION}")
                    matches.append({"version": version, "jar": jar.name,
                                    "jar_sha256": sha256(jar.read_bytes())})
        except (zipfile.BadZipFile, KeyError, UnicodeError, tomllib.TOMLDecodeError) as exc:
            raise ValueError(f"cannot inspect mod JAR {jar.name}: {exc}") from exc
    if len(matches) != 1:
        raise ValueError(f"expected exactly one Forge ImmediatelyFast {IF_VERSION} JAR; found {len(matches)}")
    return matches[0]


def config_path(game: Path) -> Path:
    target = game / CONFIG
    if target.is_symlink() or target.parent.resolve() != target.parent:
        raise ValueError("config file and config directory must not be symlinks")
    if not target.is_file():
        raise ValueError(f"missing config file: {target}")
    return target


def atomic_checked(target: Path, expected: bytes, replacement: bytes) -> None:
    """Stage on the same volume and refuse a config changed since inspection."""
    stage = None
    try:
        with tempfile.NamedTemporaryFile(prefix=".if-upload-", dir=target.parent, delete=False) as stream:
            stage = Path(stream.name)
            os.chmod(stage, stat.S_IMODE(target.stat().st_mode))
            stream.write(replacement)
            stream.flush()
            os.fsync(stream.fileno())
        if target.is_symlink() or target.read_bytes() != expected:
            raise ValueError("config changed since inspection; no replacement performed")
        os.replace(stage, target)
    finally:
        if stage is not None and stage.exists():
            stage.unlink()


def backup_root(game: Path) -> Path:
    root = game / BACKUPS
    if root.is_symlink() or root.resolve() != root:
        raise ValueError("backup directory must not be a symlink")
    return root


def execute(game_dir: Path, *, apply: bool = False, game_closed: bool = False,
            restore: Path | None = None) -> dict:
    game = game_dir.resolve(strict=True)
    if not game.is_dir():
        raise ValueError("game directory is not a directory")
    if apply and not game_closed:
        raise ValueError("writes require --game-closed: fully exit Minecraft and keep this instance closed; the tool does not detect processes")
    installed = inspect_if(game)
    target = config_path(game)
    before = target.read_bytes()
    backup = None
    if restore is None:
        after = patch_config(before)
        action = "disable_fast_buffer_upload"
    else:
        root = backup_root(game)
        backup = restore.resolve(strict=True)
        if backup.parent != root or not backup.is_dir():
            raise ValueError("restore backup must belong to this instance's radaraddon-backups directory")
        manifest = read_json((backup / "manifest.json").read_bytes())
        if (not isinstance(manifest, dict) or not isinstance(manifest.get("immediatelyfast"), dict)
                or manifest.get("kind") != KIND or manifest.get("game_dir") != str(game)
                or manifest.get("config") != CONFIG.as_posix()
                or manifest.get("immediatelyfast", {}).get("version") != IF_VERSION):
            raise ValueError("backup manifest does not match this instance and workaround")
        after = (backup / "before.json").read_bytes()
        if sha256(after) != manifest.get("before_sha256"):
            raise ValueError("backup contents do not match recorded hash")
        if sha256(before) != manifest.get("after_sha256"):
            raise ValueError("current config differs from the applied backup state; refusing to overwrite subsequent edits")
        if patch_config(after) != before:
            raise ValueError("backup is not a single-field upload workaround")
        action = "restore_fast_buffer_upload"
    changed = after != before
    receipt = {"kind": KIND, "action": action, "dry_run": not apply,
               "would_change": changed, "changed": False, "game_dir": str(game),
               "config": CONFIG.as_posix(), "immediatelyfast": installed,
               "before_sha256": sha256(before), "after_sha256": sha256(after),
               "offline_asserted": bool(game_closed), "processes_checked": False}
    if apply and changed:
        if restore is None:
            root = backup_root(game)
            backup = root / ("if-upload-" + uuid.uuid4().hex)
            backup.mkdir(parents=True)
            manifest = {key: receipt[key] for key in ("kind", "game_dir", "config", "immediatelyfast",
                                                      "before_sha256", "after_sha256")}
            # The manifest describes the reversible change, not proof of apply.
            # Flush both backup files before replacing the live config.
            files = {"before.json": before, "manifest.json": (
                json.dumps(manifest, ensure_ascii=False, indent=2) + "\n").encode("utf-8")}
            for name, data in files.items():
                with (backup / name).open("wb") as stream:
                    stream.write(data)
                    stream.flush()
                    os.fsync(stream.fileno())
        atomic_checked(target, before, after)
        receipt["changed"] = True
    if backup is not None:
        receipt["backup_dir"] = str(backup)
    return receipt


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--game-dir", required=True, type=Path)
    parser.add_argument("--apply", action="store_true", help="write the planned change (default: dry run)")
    parser.add_argument("--game-closed", action="store_true", help="assert all Minecraft processes using this instance are fully exited")
    parser.add_argument("--restore", type=Path, metavar="BACKUP_DIR", help="restore an unchanged applied state from this tool's backup")
    args = parser.parse_args()
    try:
        result = execute(args.game_dir, apply=args.apply, game_closed=args.game_closed, restore=args.restore)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        print(f"error: {exc}", file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
