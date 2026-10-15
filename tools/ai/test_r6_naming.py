"""R6: language VALUES match table A; keys unchanged vs baseline."""
from __future__ import annotations

import json
import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ZH = ROOT / "src/main/resources/assets/radaraddon/lang/zh_cn.json"
EN = ROOT / "src/main/resources/assets/radaraddon/lang/en_us.json"
BASELINE = os.environ.get("R6_BASELINE", "68c31a99fd727e5bfaa85a0699f8ec894e38b82d")
ZH_REL = "src/main/resources/assets/radaraddon/lang/zh_cn.json"
EN_REL = "src/main/resources/assets/radaraddon/lang/en_us.json"

TABLE_A = {
    "block.radaraddon.weaponcontrolsystem_2": {"zh": "机枪遥控武器站", "en": "MG Remote Weapon Station"},
    "item.radaraddon.weaponcontrolsystem_2": {"zh": "机枪遥控武器站", "en": "MG Remote Weapon Station"},
    "block.radaraddon.heavycannonweaponstation": {
        "zh": "重型机炮遥控武器站",
        "en": "Heavy Cannon Remote Weapon Station",
    },
    "item.radaraddon.heavycannonweaponstation": {
        "zh": "重型机炮遥控武器站",
        "en": "Heavy Cannon Remote Weapon Station",
    },
    "block.radaraddon.heavycannonweaponstationbarrel": {"zh": "重型机炮炮管", "en": "Heavy Cannon Barrel"},
    "item.radaraddon.heavycannonweaponstationbarrel": {"zh": "重型机炮炮管", "en": "Heavy Cannon Barrel"},
    "block.radaraddon.cannonturret": {"zh": "轻型机炮吊舱", "en": "Light Cannon Pod"},
    "item.radaraddon.cannonturret": {"zh": "轻型机炮吊舱", "en": "Light Cannon Pod"},
    "container.radaraddon.rcws": {"zh": "遥控武器站", "en": "Remote Weapon Station"},
    "block.radaraddon.laser_targeting_pod": {"zh": "激光瞄准吊舱（已弃用）", "en": "Laser Targeting Pod (Deprecated)"},
    "item.radaraddon.laser_targeting_pod": {"zh": "激光瞄准吊舱（已弃用）", "en": "Laser Targeting Pod (Deprecated)"},
    "block.radaraddon.laser_targeting_pod.tooltip": {
        "zh": "已弃用：新装请用光电吊舱II型；已放置的照常可用",
        "en": "Deprecated: use Electro-Optical Pod II for new builds; placed pods keep working",
    },
}


def git_show(rel: str) -> str:
    out = subprocess.check_output(["git", "show", f"{BASELINE}:{rel}"], cwd=ROOT)
    return out.decode("utf-8")


def load_pairs(text: str) -> tuple[dict, list[str], dict[str, int]]:
    order: list[str] = []
    counts: dict[str, int] = {}

    def hook(pairs):
        result = {}
        for key, value in pairs:
            order.append(key)
            counts[key] = counts.get(key, 0) + 1
            result[key] = value
        return result

    data = json.loads(text, object_pairs_hook=hook)
    return data, order, counts


def fail(msg: str) -> None:
    print("FAIL", msg)
    sys.exit(1)


def main() -> None:
    checks = 0
    zh_text = ZH.read_text(encoding="utf-8")
    en_text = EN.read_text(encoding="utf-8")
    zh, _, zh_counts = load_pairs(zh_text)
    en, _, en_counts = load_pairs(en_text)
    json.loads(zh_text)
    json.loads(en_text)
    checks += 2
    print("ok json.loads zh_cn.json en_us.json")

    for key, expected in TABLE_A.items():
        if key not in zh:
            fail(f"missing zh key {key}")
        if key not in en:
            fail(f"missing en key {key}")
        if zh[key] != expected["zh"]:
            fail(f"zh {key}: {zh[key]!r} != {expected['zh']!r}")
        if en[key] != expected["en"]:
            fail(f"en {key}: {en[key]!r} != {expected['en']!r}")
        checks += 2
    print(f"ok table A values ({len(TABLE_A)} keys x 2 langs)")

    for key in TABLE_A:
        if zh_counts.get(key, 0) != 1:
            fail(f"zh duplicate {key} count={zh_counts.get(key)}")
        if en_counts.get(key, 0) != 1:
            fail(f"en duplicate {key} count={en_counts.get(key)}")
        checks += 2
    print("ok table A keys unique in both files")

    base_zh, _, _ = load_pairs(git_show(ZH_REL))
    base_en, _, _ = load_pairs(git_show(EN_REL))
    if set(zh) != set(base_zh):
        extra = sorted(set(zh) - set(base_zh))
        missing = sorted(set(base_zh) - set(zh))
        fail(f"zh key set changed extra={extra[:8]} missing={missing[:8]}")
    if set(en) != set(base_en):
        extra = sorted(set(en) - set(base_en))
        missing = sorted(set(base_en) - set(en))
        fail(f"en key set changed extra={extra[:8]} missing={missing[:8]}")
    checks += 2
    print(f"ok key sets match baseline {BASELINE[:12]} zh={len(zh)} en={len(en)}")
    print(f"PASS {checks} R6 naming assertions")


if __name__ == "__main__":
    main()
