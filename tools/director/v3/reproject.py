"""Prepare a new projection of the sealed V3m take for shoot_v3.py --project --refresh."""
import argparse
from pathlib import Path

from audit_take import fingerprint, gate
from march_replay import march
from pickup_gate import issue, shot
from release import require
from wing_replay import supplement


# Camera positions, actor identities and the replay particle clock belong to this recording.
TAKE = "5e9034ede55d563b4733574303c09e80314627fe05f1a0ffcb497b1f81ff2f53"
FIELD = "7a4f732f6c8cea8ca3b90fe3f0885e4ec5495ae78a76fa6cce865f8697076e18"
PACKETS = "1da01870d91c9ce8c09a63df94e8df13803b98dc3540d8e3c5439d2cd65ffbe2"


def at(x, y, z):
    """Horizontal offsets from the centre of the two trenches, absolute eye height."""
    return [22976 + x, y, 6376 + z]


def cameras():
    # Time intervals are half open. Keep shooting the muzzle through the flash.
    # The six original V3q bridge frames can be cut into that overlap in the edit.
    bomb = "proj_803a2a68-c4d2-4410-b882-d3a4572d69a1"
    shots = [
        shot("trench", 2, 111, 78, at(-82, 79, -52), at(82, 75.8, -52), at(0, 73, -19), -2),
        # Follow the aircraft and bomb from their west side, facing away from the armour.
        shot("strafe", 542, 569, 45, at(-58, 162, 198), at(-56, 154, 161), at(63, 147, 180), -2),
        shot("flight", 569, 585, 46, at(39, 149, 89), at(43, 146, 61), "ship_10", -2),
        shot("bomb", 585, 642, 55, at(62, 136, 65), at(65, 80, 4), bomb),
        shot("strike", 642, 686, 57, at(46, 79, 9), at(56, 76, 6), at(76, 74, -14)),
        # Two rifle teams fire west across the trench. Round 54b2aade spans t1864–1893.
        shot("shoulder", 1847, 1899, 61, at(-17.8, 72.4, 33.3), at(-19.3, 73.35, 32.1), at(-38, 72, 28)),
        # Adjacent shots in one pass keep the same particle clock across the chain reaction.
        shot("salvo", 2570, 2605, 49, at(2, 78, -18), at(-2, 75.5, -12), at(-14.5, 75.6, -3), -1),
        shot("wreck", 2605, 2655, 49, at(-1, 75, -26), at(-3, 77, -21), at(-18.5, 76.7, -32.5)),
        shot("column", 2655, 2725, 43, at(-3, 77, -21), at(10, 85, -21), at(-19, 78, -36)),
        shot("pull", 2725, 2805, 50, at(10, 85, -21), at(12, 130, -10), at(-19, 78, -46)),
    ]
    shots[-1][2]["archetype"] = "aftermath_pullback"
    require(sum(b - a for a, b, _ in shots) <= 550, "projection budget")
    require(all(prev[1] == nxt[0] for prev, nxt in zip(shots[-4:], shots[-3:])), "smoke clock gap")
    # V3's donor also drew the spare upright barrel behind the marching squad.
    return [[shot("high", 25, 93, 78, at(-119,125,-73), at(-72,80,-48), at(8,72,4)),
             shot("rush", 182, 257, 70, at(-34,72.52,128.1),at(-31.8,72.45,112.9),at(-24,72.3,79))], shots]


def inserts():
    shots=[
        shot("marching",51,109,68,at(-39.5,73.56,138.6),at(-39.1,72.68,127.8),at(-34,72.25,114)),
        shot("tubes",2570,2605,48,at(1,77,-14),at(-5,76,-10),at(-14.5,76,-3),-2),
        shot("ignition",2605,2655,53,at(-2,75,-21),at(2,77,-25),at(-18,77,-33)),
        shot("plume",2655,2725,48,at(2,77,-25),at(-11,80,-11),at(-18,80,-33)),
        shot("withdraw",2725,2810,53,at(-28,83,-12),at(-63,135,-14),at(-14,79,-46))
    ]
    shots[-1][2]["archetype"]="aftermath_pullback"
    return [shots]

def flank():
    # Keep the smoke behind the turret and the camera above the foreground grass.
    shots=[
        shot("squad",30,109,61,at(-43,75.1,145),at(-40,73.85,126),at(-35.5,72.6,117)),
        shot("impactSide",2596,2655,47,at(-43,76,-24),at(-39,77,-32),at(-17,77.5,-33)),
        shot("smokeSide",2655,2725,42,at(-39,77,-32),at(-47,81,-22),at(-17.5,79,-34)),
        shot("wholeLine",2725,2810,53,at(-47,81,-22),at(-65,140,-2),at(-12,78,-51))
    ]
    shots[-1][2]["archetype"]="aftermath_pullback"
    return [shots]

def prepare(game,extra=False,side=False,air=False,release=None):
    root = game / "config/radaraddon/director"
    require((game / "play-v3m").is_file() and (game / "column").is_file()
            and (game / "field92-isolated").is_file() and (game / "v3-session").is_file(),
            "expected an isolated V3m projection")
    require(not (game / "quit").exists() and not (root / "approved.txt").exists(), "set already closed or released")
    require(fingerprint(game / "original.bin") == PACKETS, "native packet stream changed")
    proof = gate(game,release) if release else gate(game)
    require(proof["ok"] and proof["sha256"] == TAKE and proof["notesSha256"] == FIELD,
            "unapproved V3m take or field records")
    wing = supplement(game)
    require(wing["sourceSha256"] == TAKE and wing["notesSha256"] == FIELD
            and wing["sha256"] == fingerprint(root / "takes" / wing["take"]), "inconsistent flight")
    column = march(game, wing)
    take = root / "takes" / column["take"]
    require(column["sourceSha256"] == wing["sha256"] and column["notesSha256"] == FIELD
            and column["sha256"] == fingerprint(take), "inconsistent infantry")
    if air:
        from air_v5 import cameras as air_shots
        issue(root,take,proof,air_shots())
    else:
        issue(root, take, proof, flank() if side else (inserts() if extra else cameras()))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("game", type=Path)
    angle=parser.add_mutually_exclusive_group()
    angle.add_argument('--inserts',action='store_true')
    angle.add_argument('--flank',action='store_true')
    angle.add_argument('--air',action='store_true')
    parser.add_argument('--release-sha256')
    args=parser.parse_args()
    prepare(args.game.resolve(),args.inserts,args.flank,args.air,args.release_sha256)
