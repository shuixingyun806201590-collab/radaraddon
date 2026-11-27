#!/usr/bin/env python3
"""HSE-FLY-1: check explicit first-party tag parity. Not the runtime Projectile registry audit."""
import argparse
import json
from pathlib import Path

TAG_ROOT = Path("src/main/resources/data")
PREFIX = "radaraddon:"


def entries(root, tag, trail=()):
    if tag in trail:
        raise ValueError("cyclic tag: " + " -> ".join((*trail, tag)))
    namespace, name = tag.split(":", 1)
    path = root / TAG_ROOT / namespace / "tags" / "entity_types" / (name + ".json")
    values = json.loads(path.read_text(encoding="utf-8"))["values"]
    for value in values:
        key = value if isinstance(value, str) else value["id"]
        if key.startswith("#"):
            # Never import external namespace entities through an external tag.
            if key.startswith("#" + PREFIX):
                yield from entries(root, key[1:], (*trail, tag))
        elif key.startswith(PREFIX):
            yield value


def key(value):
    return value if isinstance(value, str) else value["id"]


def validate(expected, actual):
    expected_map = {key(v): v for v in expected}
    actual_map = {key(v): v for v in actual}
    errors = []
    if len(expected_map) != len(expected):
        errors.append("duplicate source entries")
    if len(actual_map) != len(actual):
        errors.append("duplicate explicit entries")
    for k in sorted(expected_map.keys() - actual_map.keys()):
        errors.append("missing " + k)
    for k in sorted(actual_map.keys() - expected_map.keys()):
        errors.append("unexpected " + k)
    for k in sorted(expected_map.keys() & actual_map.keys()):
        if expected_map[k] != actual_map[k]:
            errors.append("changed required metadata: " + k)
    return errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[2])
    args = parser.parse_args()
    expected = list(entries(args.root, PREFIX + "chunkload_weapons"))
    # Legacy ticket membership stays intact. The flight card also requires every
    # first-party Projectile to be classified without granting it a chunk ticket.
    import test_far_visible_tag as audit
    required = {t for t, c in audit.registrations().items() if audit.projectile(c) is True}
    exempt = {key(v) for v in entries(args.root, PREFIX + "far_visible_exempt")}
    missing = sorted(required - exempt - {key(v) for v in expected})
    expected.extend({"id": t, "required": False} for t in missing)
    path = args.root / TAG_ROOT / "radaraddon/tags/entity_types/chunk_free_weapons.json"
    obj = json.loads(path.read_text(encoding="utf-8"))
    actual = obj["values"]
    errors = validate(expected, actual)
    if obj.get("replace") is not False:
        errors.append("replace must be false")
    if not expected:
        errors.append("source tag must not be empty")
    if errors:
        raise SystemExit("\n".join(errors))
    # Ensure the check detects omission, duplication, and external/nested entries.
    for mutated in (actual[1:], actual + [actual[0]],
                    actual + ["othermod:test"], actual + ["#radaraddon:missile"]):
        if not validate(expected, mutated):
            raise SystemExit("mutation not detected")
    print(f"HSE tag parity: {len(actual)} entries; 4 negative mutations rejected")


if __name__ == "__main__":
    main()
