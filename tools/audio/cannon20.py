"""Build or verify just the aircraft cannon sounds from the two supplied ZIPs.

python tools/audio/cannon20.py POST_SCRIPTUM.zip SQUAD.zip [--write]
Needs Python 3.11+, NumPy and FFmpeg with libvorbis (PATH or imageio-ffmpeg).
Only effects are read. Archive hashes and the recipes below are the source list.
"""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from zipfile import ZipFile

import numpy as np

FFMPEG = shutil.which("ffmpeg")
if not FFMPEG:
    from imageio_ffmpeg import get_ffmpeg_exe
    FFMPEG = get_ffmpeg_exe()
ROOT = Path(__file__).resolve().parents[2]
ASSETS = ROOT / "src/main/resources/assets/radaraddon"
OUT = ASSETS / "sounds/aircraft_cannon_20mm"
RATE = 44100
PS = "Post Scriptum (v1.0.641.9927) Sound, VO & Music/Game/"
SQ = "Squad (Alpha v11.2) Sound, VO & Music/"
AXIS = PS + "PostScriptum/Vehicles/Axis/"
FIRE = SQ + "Vehicles/Emplaced_ZU23-2_Antiaircannon/ZU23-2_Antiaircannon/Sounds/Fire/"
ARCHIVES = ("44878e7dedeed911688f34b667060c632c1e5c7a0effec1deaaf7c2375ead529",
            "f8f58d6efc12525e52dfd909e798254e9e166108bc1effb77c716a0064272c5b")


def ffmpeg(data, *args):
    return subprocess.run([FFMPEG, "-v", "error", *args, "pipe:1"], input=data,
                          stdout=subprocess.PIPE, check=True).stdout


def samples(ms):
    return round(RATE * ms / 1000)


def decode(data, filters="anull"):
    pcm = ffmpeg(data, "-i", "pipe:0", "-af", filters, "-ac", "1", "-ar", str(RATE), "-f", "f32le")
    return np.frombuffer(pcm, dtype="<f4").astype(float)


def layer(archive, name, start, length, delay, fade, highpass, gain):
    x = decode(archive.read(name + ".ogg"), f"highpass=f={highpass}:p=2")
    x = x[samples(start):samples(start + length)]
    x[:12] *= np.linspace(0, 1, 12)
    x[-samples(fade):] *= np.linspace(1, 0, samples(fade)) ** 2
    return np.pad(x * gain / np.max(np.abs(x)), (samples(delay), 0))


def mix(*layers):
    raw = sum(np.pad(x, (0, max(map(len, layers)) - len(x))) for x in layers)
    # Round transient spikes, retain headroom when three tails overlap at 600 RPM.
    pcm = (0.56 * np.tanh(raw * 1.55)).astype("<f4")
    return ffmpeg(pcm.tobytes(), "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0",
                  "-map_metadata", "-1", "-c:a", "libvorbis", "-q:a", "5",
                  "-fflags", "+bitexact", "-flags:a", "+bitexact", "-f", "ogg")


def recipes(ps, sq):
    # start / length / delay / fade in ms, highpass in Hz, linear gain
    for i in range(1, 4):
        yield f"fire_{i}", mix(
            layer(ps, AXIS + f"Cannons_sound/KwK30/EXT/Body/KwK30_body_EXT_single_0{i}", 0, 260, 0, 125, 42, 1),
            layer(sq, FIRE + f"1p/Initial/zu23_fire_initial_1p_0{i}", 0, 60, 1, 16, 145, 0.64),
            layer(sq, FIRE + f"Overheat/Mech/zu23_fire_mech_1p_0{i}", 0, 60, 48, 20, 390, 0.22))
    for i, click in enumerate(("50cal/Sounds/Reload/Split/Cocking/m2_reload_cocking_forward_01",
                               "_Dshk/Sounds/Foley/Deploy/Cocking/dshk_deploy_cockforward_01"), 1):
        yield f"bolt_{i}", mix(
            layer(ps, AXIS + "MG42_Lafette_StaticMG/Sound/Foley/Reloads/Dry/MG42_Emplaced_reload_dry_bolt_01",
                  282, 230, 0, 105, 280, 0.66),
            layer(sq, SQ + "Vehicles/Emplaced" + click, 70 if i == 1 else 34, 390, 7, 150, 90,
                  0.56 if i == 1 else 0.88))


def check_hits(ps, sq, events):
    # Original clips in these seven pools use byte-identical sources in both archives.
    # Subsequent contact extensions have individual source maps and may use either ZIP.
    proof = json.loads(Path(__file__).with_name("cannon_impacts_provenance.json").read_bytes())
    manifest = json.loads((ROOT / "art/hit_audio/manifest.json").read_text(encoding="utf-8"))
    by_path = {m["output"]: m for m in manifest}
    count = 0
    for event in ("hit_penetrate_medium_near", "flyby_medium_super_near", "flyby_medium_sub_near",
                  "hit_surface_medium_earth_near", "hit_surface_medium_concrete_near",
                  "hit_surface_medium_wood_near", "hit_surface_medium_water_near"):
        for sound in events[event]["sounds"]:
            path = ASSETS / "sounds" / (sound["name"].split(":")[1] + ".ogg")
            if sound["name"].startswith("radaraddon:cannon_mix/contact/"):
                item = proof["new_effects"][sound["name"].split("/", 1)[1]]
                assert item["sha256"] == hashlib.sha256(path.read_bytes()).hexdigest(), path
                for source in item["inputs"]:
                    archive,prefix = (ps,PS) if source.startswith("PS/") else (sq,SQ)
                    assert proof["source_hashes"][source] == hashlib.sha256(archive.read(prefix+source[3:])).hexdigest()
                count += 1
                continue
            entry = by_path[path.relative_to(ROOT).as_posix()]
            assert entry["sha256"] == hashlib.sha256(path.read_bytes()).hexdigest(), path
            for source in entry["sources"]:
                rel = source["file"].removeprefix("Game/")
                for archive, prefix in ((ps, PS), (sq, SQ)):
                    assert source["sha256"] == hashlib.sha256(archive.read(prefix + rel)).hexdigest(), rel
            count += 1
    print(f"HitSfx verified {count} variants against the supplied ZIPs")


def main():
    args = argparse.ArgumentParser(description=__doc__)
    args.add_argument("zips", nargs=2, type=Path)
    args.add_argument("--write", action="store_true", help="regenerate five Ogg files")
    options = args.parse_args()
    for path, expected in zip(options.zips, ARCHIVES):
        with path.open("rb") as f:
            if hashlib.file_digest(f, "sha256").hexdigest() != expected:
                raise ValueError(f"Unexpected archive or wrong argument order: {path}")
    events = json.loads((ASSETS / "sounds.json").read_text(encoding="utf-8"))
    with ZipFile(options.zips[0]) as ps, ZipFile(options.zips[1]) as sq:
        check_hits(ps, sq, events)
        if options.write:
            OUT.mkdir(exist_ok=True)
            for name, data in recipes(ps, sq):
                (OUT / f"{name}.ogg").write_bytes(data)
    shots = []
    for kind, count in (("fire", 3), ("bolt", 2)):
        event = events["aircraft_cannon_20mm_" + kind]
        assert len(event["sounds"]) == count
        for sound in event["sounds"]:
            name = sound["name"].split(":")[1]
            data = (ASSETS / "sounds" / (name + ".ogg")).read_bytes()
            fmt = data.index(b"\x01vorbis") + 11
            assert data[fmt] == 1 and int.from_bytes(data[fmt + 1:fmt + 5], "little") == RATE
            x = decode(data)
            peak = np.max(abs(x))
            assert peak < 0.74 and np.max(abs(x[:samples(20)])) > 0.02 and np.max(abs(x[-140:])) < 0.005
            print(f"{name} {len(x)/RATE:.3f}s peak {20*np.log10(peak):.2f} dBFS")
            if kind == "fire":
                assert len(x) <= samples(280)
                shots.append(x)
    # Up to three shots overlap at minimum pitch (0.94), 100 ms between shots.
    envelope = np.max(np.abs(shots), axis=0)
    step = samples(94)
    burst = sum(np.pad(envelope, (i * step, (2 - i) * step)) for i in range(3))
    print(f"600 RPM envelope peak {20*np.log10(max(burst)):.2f} dBFS")
    assert max(burst) < 1


if __name__ == "__main__":
    main()
