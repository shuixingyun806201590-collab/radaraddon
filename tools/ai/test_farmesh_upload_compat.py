#!/usr/bin/env python3
"""Temporary-instance regressions; never launches Minecraft or modifies a pack.

Run: python tools/ai/test_farmesh_upload_compat.py
The config fixture is the actual archived R7 JSON. Mod JAR metadata is synthetic
and explicitly covers both Forge version encodings; it is not a real-game test.
"""

import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

import apply_farmesh_upload_compat as compat


ROOT = Path(__file__).resolve().parents[2]
TOOL = Path(compat.__file__).resolve()
ARCHIVE = ROOT / "docs/ai/evidence/weather-20261203/rain-if-upload-off-r7/immediatelyfast.json"


class UploadCompatTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="radaraddon-if-compat-test-")
        self.addCleanup(self.temp.cleanup)
        self.game = Path(self.temp.name) / "game"
        (self.game / "mods").mkdir(parents=True)
        (self.game / "config").mkdir()
        self.config = self.game / compat.CONFIG
        self.before = ARCHIVE.read_bytes().replace(b'"fast_buffer_upload": false', b'"fast_buffer_upload": true', 1)
        self.config.write_bytes(self.before)
        self.jar = self.write_jar()

    def write_jar(self, name="renamed-mod.jar", *, version=compat.IF_VERSION,
                  manifest=None, mod_id="immediatelyfast", loader="javafml"):
        path = self.game / "mods" / name
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("META-INF/mods.toml",
                             f'modLoader="{loader}"\n[[mods]]\nmodId="{mod_id}"\nversion="{version}"\n')
            if manifest is not None:
                archive.writestr("META-INF/MANIFEST.MF", manifest)
        return path

    def cli(self, *args, code=0):
        result = subprocess.run([sys.executable, str(TOOL), "--game-dir", str(self.game), *map(str, args)],
                                text=True, capture_output=True, check=False)
        self.assertEqual(result.returncode, code, result.stdout + result.stderr)
        return json.loads(result.stdout) if code == 0 else result.stderr

    def apply(self):
        return compat.execute(self.game, apply=True, game_closed=True)

    def snapshot(self):
        return {str(path.relative_to(self.game)): path.read_bytes()
                for path in self.game.rglob("*") if path.is_file()}

    def test_default_cli_dry_run_is_entirely_read_only(self):
        before = self.snapshot()
        result = self.cli()
        self.assertTrue(result["dry_run"])
        self.assertTrue(result["would_change"])
        self.assertFalse(result["changed"])
        self.assertFalse(result["processes_checked"])
        self.assertEqual(result["immediatelyfast"]["version"], "1.2.18+1.20.4")
        self.assertEqual(self.snapshot(), before)

    def test_apply_requires_explicit_offline_assertion(self):
        before = self.snapshot()
        self.assertIn("--game-closed", self.cli("--apply", code=2))
        self.assertEqual(self.snapshot(), before)

    def test_archived_config_apply_backup_and_exact_restore(self):
        result = self.cli("--apply", "--game-closed")
        self.assertTrue(result["changed"])
        self.assertEqual(self.config.read_bytes(), ARCHIVE.read_bytes())
        backup = Path(result["backup_dir"])
        self.assertEqual((backup / "before.json").read_bytes(), self.before)
        manifest = json.loads((backup / "manifest.json").read_bytes())
        self.assertEqual(manifest["before_sha256"], compat.sha256(self.before))
        before_preview = self.snapshot()
        preview = self.cli("--restore", backup)
        self.assertTrue(preview["dry_run"])
        self.assertEqual(self.snapshot(), before_preview)
        self.assertIn("--game-closed", self.cli("--restore", backup, "--apply", code=2))
        restored = self.cli("--restore", backup, "--apply", "--game-closed")
        self.assertTrue(restored["changed"])
        self.assertEqual(self.config.read_bytes(), self.before)

    def test_already_disabled_is_noop_without_backup(self):
        self.config.write_bytes(ARCHIVE.read_bytes())
        before = self.snapshot()
        result = self.apply()
        self.assertFalse(result["changed"])
        self.assertNotIn("backup_dir", result)
        self.assertEqual(self.snapshot(), before)

    def test_token_edit_preserves_crlf_bom_unicode_and_other_values(self):
        before = b'\xef\xbb\xbf' + ('{\r\n "text":"海猴", "nested":{"fast_buffer_upload":true},\r\n'
                 ' "fast_buffer_upload" \t: true , "list":[true,false,1.2300]\r\n}\r\n').encode()
        after = before.replace(b'"fast_buffer_upload" \t: true', b'"fast_buffer_upload" \t: false')
        self.config.write_bytes(before)
        result = self.apply()
        self.assertEqual(self.config.read_bytes(), after)
        compat.execute(self.game, restore=Path(result["backup_dir"]), apply=True, game_closed=True)
        self.assertEqual(self.config.read_bytes(), before)

    def test_nested_key_string_literal_and_escaped_top_level_key(self):
        before = rb'{"nested":{"fast_buffer_upload":true},"text":"\"fast_buffer_upload\":true", "fast_buffer_\u0075pload":true}'
        after = before[:-5] + b"false}"
        self.assertEqual(compat.patch_config(before), after)

    def test_invalid_json_and_non_boolean_configs_are_rejected(self):
        fixtures = [b'{}', b'[]', b'{"fast_buffer_upload":1}', b'{"fast_buffer_upload":"true"}',
                    b'{"fast_buffer_upload":null}', b'{"fast_buffer_upload":true,}',
                    b'{"fast_buffer_upload":true,"x":NaN}',
                    b'{"fast_buffer_upload":true,"fast_buffer_upload":false}',
                    b'{"fast_buffer_upload":true,"nested":{"x":1,"x":2}}']
        for data in fixtures:
            with self.subTest(data=data):
                self.config.write_bytes(data)
                before = self.snapshot()
                with self.assertRaises(ValueError):
                    self.apply()
                self.assertEqual(self.snapshot(), before)

    def test_renamed_if_is_identified_by_metadata(self):
        result = self.apply()
        self.assertEqual(result["immediatelyfast"]["jar"], "renamed-mod.jar")
        self.assertEqual(result["immediatelyfast"]["jar_sha256"], compat.sha256(self.jar.read_bytes()))

    def test_manifest_version_placeholder_and_folded_line(self):
        self.write_jar(version="${file.jarVersion}", manifest=(
            "Manifest-Version: 1.0\r\nImplementation-Version: 1.2.18+\r\n 1.20.4\r\n\r\n"
            "Name: other\r\nImplementation-Version: 9.9.9\r\n"))
        self.assertTrue(self.apply()["changed"])

    def test_unsupported_versions_and_loader_are_rejected(self):
        for version, loader in [("1.2.18", "javafml"), ("1.2.18+1.20.1", "javafml"),
                                ("1.3.0", "javafml"), (compat.IF_VERSION, "lowcodefml")]:
            with self.subTest(version=version, loader=loader):
                self.write_jar(version=version, loader=loader)
                before = self.snapshot()
                with self.assertRaisesRegex(ValueError, "unsupported"):
                    self.apply()
                self.assertEqual(self.snapshot(), before)

    def test_placeholder_needs_unambiguous_manifest_version(self):
        for manifest in [None, "Manifest-Version: 1.0\n\n", "Implementation-Version: 1.2.18+1.20.4\nImplementation-Version: 9\n"]:
            with self.subTest(manifest=manifest):
                self.write_jar(version="${file.jarVersion}", manifest=manifest)
                before = self.snapshot()
                with self.assertRaises(ValueError):
                    self.apply()
                self.assertEqual(self.snapshot(), before)

    def test_missing_and_duplicate_if_are_rejected(self):
        self.jar.unlink()
        self.write_jar(name="ImmediatelyFast-1.2.18+1.20.4.jar", mod_id="unrelated")
        with self.assertRaisesRegex(ValueError, "found 0"):
            self.apply()
        self.write_jar()
        self.write_jar(name="second-copy.jar")
        with self.assertRaisesRegex(ValueError, "found 2"):
            self.apply()
        self.assertEqual(self.config.read_bytes(), self.before)

    def test_corrupt_jar_is_not_silently_skipped(self):
        (self.game / "mods" / "bad.jar").write_bytes(b"not a zip")
        with self.assertRaisesRegex(ValueError, "cannot inspect"):
            self.apply()
        self.assertEqual(self.config.read_bytes(), self.before)

    def test_restore_refuses_subsequent_config_edit(self):
        result = self.apply()
        edited = self.config.read_bytes().replace(b'"hud_batching": true', b'"hud_batching": false')
        self.config.write_bytes(edited)
        with self.assertRaisesRegex(ValueError, "subsequent edits"):
            compat.execute(self.game, restore=Path(result["backup_dir"]), apply=True, game_closed=True)
        self.assertEqual(self.config.read_bytes(), edited)

    def test_restore_refuses_corrupt_backup(self):
        result = self.apply()
        backup = Path(result["backup_dir"])
        (backup / "before.json").write_bytes(b"{}")
        applied = self.config.read_bytes()
        with self.assertRaisesRegex(ValueError, "recorded hash"):
            compat.execute(self.game, restore=backup, apply=True, game_closed=True)
        self.assertEqual(self.config.read_bytes(), applied)

    def test_restore_refuses_backup_from_another_instance(self):
        result = self.apply()
        backup = Path(result["backup_dir"])
        other = Path(self.temp.name) / "elsewhere"
        other.mkdir()
        for path in backup.iterdir():
            (other / path.name).write_bytes(path.read_bytes())
        with self.assertRaisesRegex(ValueError, "belong to this instance"):
            compat.execute(self.game, restore=other, apply=True, game_closed=True)

    def test_restore_revalidates_installed_version(self):
        result = self.apply()
        self.write_jar(version="1.3.0")
        applied = self.config.read_bytes()
        with self.assertRaisesRegex(ValueError, "unsupported"):
            compat.execute(self.game, restore=Path(result["backup_dir"]), apply=True, game_closed=True)
        self.assertEqual(self.config.read_bytes(), applied)

    def test_atomic_write_rejects_changed_input_and_cleans_stage(self):
        self.config.write_bytes(b"concurrent edit")
        with self.assertRaisesRegex(ValueError, "changed since inspection"):
            compat.atomic_checked(self.config, self.before, b"replacement")
        self.assertEqual(self.config.read_bytes(), b"concurrent edit")
        self.assertEqual(list(self.config.parent.glob(".if-upload-*")), [])

    def test_failed_replace_keeps_original_and_backup(self):
        with patch.object(compat.os, "replace", side_effect=PermissionError("simulated locked config")):
            with self.assertRaises(PermissionError):
                self.apply()
        self.assertEqual(self.config.read_bytes(), self.before)
        self.assertEqual(list(self.config.parent.glob(".if-upload-*")), [])
        backups = list((self.game / compat.BACKUPS).iterdir())
        self.assertEqual(len(backups), 1)
        self.assertEqual((backups[0] / "before.json").read_bytes(), self.before)

    def test_linked_config_is_rejected(self):
        elsewhere = Path(self.temp.name) / "shared.json"
        elsewhere.write_bytes(self.before)
        self.config.unlink()
        try:
            self.config.symlink_to(elsewhere)
        except OSError as exc:
            self.skipTest(f"symlinks unavailable: {exc}")
        with self.assertRaisesRegex(ValueError, "symlinks"):
            self.apply()
        self.assertEqual(elsewhere.read_bytes(), self.before)


if __name__ == "__main__":
    unittest.main(verbosity=2)
