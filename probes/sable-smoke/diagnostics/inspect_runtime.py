#!/usr/bin/env python3
"""Inventory local NeoForge/JarJar bytes without extracting or executing a mod.

Output is evidence, not a resolved runtime lock or a signature/authenticity check.
Download from an authorized official source before using this tool.
"""
import argparse
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import sys
import tomllib
import zipfile

MAX_JAR_BYTES = 256 * 1024 * 1024
MAX_METADATA_BYTES = 2 * 1024 * 1024
MAX_NESTING = 4
MAX_TOTAL_BYTES = 512 * 1024 * 1024


def read_entry(archive, name, limit):
    info = archive.getinfo(name)
    if info.file_size > limit:
        raise ValueError(f"Entry exceeds inspection size limit: {name}")
    with archive.open(info) as source:
        data = source.read(limit + 1)
    if len(data) > limit:
        raise ValueError(f"Entry exceeds inspection size limit: {name}")
    return data


def inspect_bytes(data, name, depth=0, budget=None):
    if budget is None:
        budget = [MAX_TOTAL_BYTES]
    if len(data) > MAX_JAR_BYTES or depth > MAX_NESTING:
        raise ValueError("Jar size or nesting inspection limit exceeded")
    budget[0] -= len(data)
    if budget[0] < 0:
        raise ValueError("Total inspection size limit exceeded")
    result = {"path": name, "sha256": hashlib.sha256(data).hexdigest(),
              "size": len(data), "mods": [], "embedded": []}
    with zipfile.ZipFile(io.BytesIO(data)) as archive:
        names = archive.namelist()
        if len(names) != len(set(names)):
            raise ValueError("Duplicate ZIP entry names are ambiguous")
        toml_name = "META-INF/neoforge.mods.toml"
        if toml_name in names:
            metadata = tomllib.loads(read_entry(archive, toml_name, MAX_METADATA_BYTES).decode("utf-8"))
            for mod in metadata.get("mods", []):
                mod_id, version = mod.get("modId"), mod.get("version")
                if not isinstance(mod_id, str) or not isinstance(version, str):
                    raise ValueError("Mod ID and version must be explicit strings")
                if "${" in version:
                    raise ValueError("Unexpanded mod version needs manual manifest verification")
                result["mods"].append({"id": mod_id, "version": version})
        jarjar = "META-INF/jarjar/metadata.json"
        if jarjar in names:
            metadata = json.loads(read_entry(archive, jarjar, MAX_METADATA_BYTES))
            entries = metadata.get("jars")
            if not isinstance(entries, list):
                raise ValueError("JarJar metadata must contain a jars array")
            seen_paths = set()
            for entry in entries:
                path = entry.get("path", "")
                if (not isinstance(path, str) or not path or "\\" in path
                        or PurePosixPath(path).is_absolute() or ".." in path.split("/")
                        or not path.startswith("META-INF/jarjar/") or not path.endswith(".jar")
                        or path in seen_paths):
                    raise ValueError("Invalid or duplicate embedded jar path")
                seen_paths.add(path)
                identifier = entry.get("identifier", {})
                version = entry.get("version", {})
                if (not isinstance(identifier.get("group"), str)
                        or not isinstance(identifier.get("artifact"), str)
                        or not isinstance(version.get("artifactVersion"), str)):
                    raise ValueError("Incomplete JarJar artifact identity")
                child = inspect_bytes(read_entry(archive, path, MAX_JAR_BYTES), path, depth + 1, budget)
                child["coordinate"] = ":".join((identifier["group"], identifier["artifact"], version["artifactVersion"]))
                child["declared_range"] = version.get("range")
                result["embedded"].append(child)
    return result


def inventory(path, expected_mod, expected_version):
    if path.stat().st_size > MAX_JAR_BYTES:
        raise ValueError("Root jar exceeds inspection size limit")
    with path.open("rb") as source:
        artifact = inspect_bytes(source.read(MAX_JAR_BYTES + 1), path.name)
    expected = {"id": expected_mod, "version": expected_version}
    if artifact["mods"].count(expected) != 1:
        raise ValueError(f"Expected exactly one root mod {expected_mod}@{expected_version}; root mod metadata identity mismatch")
    seen_mods = set()
    def visit(node):
        for mod in node["mods"]:
            if mod["id"] in seen_mods:
                raise ValueError(f"Duplicate mod ID in embedded closure: {mod['id']}")
            seen_mods.add(mod["id"])
        for child in node["embedded"]:
            visit(child)
    visit(artifact)
    return {"schema": 1, "status": "INSPECTED_NOT_RESOLVED", "artifact": artifact,
            "limits": "Byte identity and declared JarJar closure only; external dependencies, licenses, native loading and startup are not verified."}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("jar", type=Path)
    parser.add_argument("--expect-mod", required=True)
    parser.add_argument("--expect-version", required=True)
    args = parser.parse_args(argv)
    try:
        result = inventory(args.jar, args.expect_mod, args.expect_version)
    except (OSError, ValueError, KeyError, TypeError, AttributeError, zipfile.BadZipFile) as error:
        print(f"Inspection failed: {error}", file=sys.stderr)
        return 2
    print(json.dumps(result, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
