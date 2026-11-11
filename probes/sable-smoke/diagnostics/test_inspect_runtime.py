"""Offline ZIP fixtures test the inspector, not a mod runtime or API compilation."""
import contextlib
import hashlib
import importlib.util
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

SPEC = importlib.util.spec_from_file_location("inspect_runtime", Path(__file__).with_name("inspect_runtime.py"))
INSPECT = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(INSPECT)


def jar(mod_id="sable", version="2.0.6", entries=(), metadata=None):
    stream = io.BytesIO()
    with zipfile.ZipFile(stream, "w") as archive:
        if mod_id is not None:
            archive.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="{mod_id}"\nversion="{version}"\n')
        for name, value in entries:
            archive.writestr(name, value)
        if metadata is not None:
            archive.writestr("META-INF/jarjar/metadata.json", json.dumps(metadata))
    return stream.getvalue()


def embedded(path="META-INF/jarjar/companion.jar", mod="sablecompanion"):
    return jar(mod, "1.6.0"), {"jars": [{"path": path, "identifier": {"group": "dev.example", "artifact": "companion"},
            "version": {"artifactVersion": "1.6.0", "range": "[1.6.0,)"}}]}


class RuntimeInventoryTests(unittest.TestCase):
    def inspect(self, data, expected="sable", version="2.0.6"):
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "test.jar"
            path.write_bytes(data)
            return INSPECT.inventory(path, expected, version)

    def test_explicit_not_resolved_status_and_hash(self):
        data = jar()
        result = self.inspect(data)
        self.assertEqual(result["status"], "INSPECTED_NOT_RESOLVED")
        self.assertEqual(result["artifact"]["sha256"], hashlib.sha256(data).hexdigest())

    def test_real_embedded_bytes_are_hashed(self):
        child, metadata = embedded()
        result = self.inspect(jar(entries=[("META-INF/jarjar/companion.jar", child)], metadata=metadata))
        node = result["artifact"]["embedded"][0]
        self.assertEqual(node["sha256"], hashlib.sha256(child).hexdigest())
        self.assertEqual(node["coordinate"], "dev.example:companion:1.6.0")
        self.assertEqual(node["mods"], [{"id": "sablecompanion", "version": "1.6.0"}])

    def test_api_only_jar_is_rejected(self):
        with self.assertRaises(ValueError): self.inspect(jar(mod_id=None))

    def test_wrong_mod_or_version_is_rejected(self):
        for data in [jar("sablecompanion"), jar(version="2.0.7")]:
            with self.assertRaises(ValueError): self.inspect(data)

    def test_missing_embedded_jar_is_rejected(self):
        _, metadata = embedded()
        with self.assertRaises(KeyError): self.inspect(jar(metadata=metadata))

    def test_unsafe_and_duplicate_paths_are_rejected(self):
        for path in ["../a.jar", "/tmp/a.jar", "META-INF/jarjar/../a.jar", "META-INF\\jarjar\\a.jar", "other/a.jar"]:
            child, metadata = embedded(path)
            with self.assertRaises(ValueError): self.inspect(jar(entries=[(path, child)], metadata=metadata))
        child, metadata = embedded()
        metadata["jars"] *= 2
        with self.assertRaises(ValueError): self.inspect(jar(entries=[("META-INF/jarjar/companion.jar", child)], metadata=metadata))

    def test_duplicate_mod_ids_are_rejected(self):
        child, metadata = embedded(mod="sable")
        with self.assertRaises(ValueError): self.inspect(jar(entries=[("META-INF/jarjar/companion.jar", child)], metadata=metadata))

    def test_bad_jar_and_unexpanded_version_are_rejected(self):
        with self.assertRaises(zipfile.BadZipFile): self.inspect(b"not a jar")
        with self.assertRaises(ValueError): self.inspect(jar(version="${file.jarVersion}"))

    def test_metadata_and_total_size_limits(self):
        with patch.object(INSPECT, "MAX_METADATA_BYTES", 3), self.assertRaises(ValueError): self.inspect(jar())
        with patch.object(INSPECT, "MAX_TOTAL_BYTES", 1), self.assertRaises(ValueError): self.inspect(jar())
        with patch.object(INSPECT, "MAX_JAR_BYTES", 1), self.assertRaises(ValueError): self.inspect(jar())

    def test_nested_depth_limit(self):
        child, metadata = embedded()
        with patch.object(INSPECT, "MAX_NESTING", 0), self.assertRaises(ValueError):
            self.inspect(jar(entries=[("META-INF/jarjar/companion.jar", child)], metadata=metadata))

    def test_invalid_metadata_shape(self):
        with self.assertRaises(ValueError): self.inspect(jar(metadata={"jars": {}}))
        child, metadata = embedded()
        del metadata["jars"][0]["identifier"]["group"]
        with self.assertRaises(ValueError): self.inspect(jar(entries=[("META-INF/jarjar/companion.jar", child)], metadata=metadata))

    def test_cli_failure_emits_no_success_json(self):
        with contextlib.redirect_stdout(io.StringIO()) as out, contextlib.redirect_stderr(io.StringIO()) as err:
            self.assertEqual(INSPECT.main(["/missing.jar", "--expect-mod", "sable", "--expect-version", "2.0.6"]), 2)
        self.assertEqual(out.getvalue(), "")
        self.assertIn("Inspection failed", err.getvalue())


if __name__ == "__main__":
    unittest.main()
