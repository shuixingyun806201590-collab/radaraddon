"""Reuse radaraddon particle PNGs byte-for-byte; no texture repainting."""
from pathlib import Path
import hashlib
import json
import shutil


def import_mod_particles(output):
    source = Path(__file__).resolve().parents[2] / "src/main/resources/assets/radaraddon"
    index = output / "particle_sequences.json"
    if not source.exists():
        if index.exists():
            return
        raise FileNotFoundError("radaraddon assets or packaged particle_sequences.json required")
    target = output / "particle_assets"
    target.mkdir(exist_ok=True)
    sequences = {}
    specs = {
        "rocketmissiletrail_4": dict(lifetime=.5, frame_ticks=2, frame_divisor=40, fullbright=True),
        "newsmoke_3": dict(lifetime=6.7, frame_ticks=5, frame_divisor=67, fullbright=False),
        "newsmoke_4": dict(lifetime=9, frame_ticks=3, frame_divisor=67, fullbright=False),
    }
    for name, settings in specs.items():
        definition = source / "particles" / (name + ".json")
        textures = json.loads(definition.read_text(encoding="utf8"))["textures"]
        frames, hashes = [], {}
        for texture in textures:
            filename = texture.split(":", 1)[1] + ".png"
            src = source / "textures/particle" / filename
            dest = target / filename
            shutil.copyfile(src, dest)
            frames.append(dest.relative_to(output).as_posix())
            hashes[filename] = hashlib.sha256(src.read_bytes()).hexdigest()
        sequences[name] = dict(settings, frames=frames, sha256=hashes)
    index.write_text(json.dumps({
        "source": "radaraddon bread particle assets; byte-identical copies",
        "reference": "GroundMissile3trailProcedure, Rocketmissiletrail4Particle, Newsmoke3Particle, Newsmoke4Particle",
        "preview_note": "Browser replay of existing sprite sequences; Minecraft particle collision/light sampling is not executed here.",
        "sequences": sequences,
    }, indent=2), encoding="utf8")
