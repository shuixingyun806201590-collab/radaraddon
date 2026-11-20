#!/usr/bin/env python3
"""Every radaraddon model: each '#key' a face uses resolves through the model's (and its parents') texture map,
and each radaraddon texture it names exists. Catches purple-black models before a build (BREAD-HMG 11-20:
split part models lost their texture map). Vanilla / other-mod textures and parents are not checked on disk.

Usage: python3 tools/ai/check_model_textures.py [path-filter]
"""
import json
import os
import sys

ROOT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets")


def load(ns, path):
    f = os.path.join(ROOT, ns, "models", path + ".json")
    if not os.path.exists(f):
        return None
    with open(f, encoding="utf-8-sig") as h:
        return json.load(h)


def split(ref, default_ns="minecraft"):
    return ref.split(":", 1) if ":" in ref else (default_ns, ref)


def chain_textures(ns, path, depth=0):
    """Texture map merged child-over-parent; None when a radaraddon parent is missing."""
    m = load(ns, path)
    if m is None:
        return {} if ns != "radaraddon" else None
    tex = {}
    parent = m.get("parent")
    if parent and depth < 16 and not parent.startswith("builtin/"):
        pns, ppath = split(parent)
        pt = chain_textures(pns, ppath, depth + 1)
        if pt is None:
            return None
        tex.update(pt)
    tex.update(m.get("textures") or {})
    return tex


def resolve(tex, key, seen=()):
    v = tex.get(key)
    if v is None or key in seen:
        return None
    return resolve(tex, v[1:], seen + (key,)) if v.startswith("#") else v


def main():
    flt = sys.argv[1] if len(sys.argv) > 1 else ""
    base = os.path.join(ROOT, "radaraddon", "models")
    bad = 0
    for dirpath, _, files in os.walk(base):
        for name in files:
            if not name.endswith(".json"):
                continue
            rel = os.path.relpath(os.path.join(dirpath, name), base)[:-5].replace(os.sep, "/")
            if flt and flt not in rel:
                continue
            try:
                m = load("radaraddon", rel)
            except ValueError as e:
                print("INVALID JSON", rel, e)
                bad += 1
                continue
            tex = chain_textures("radaraddon", rel)
            if tex is None:
                continue  # missing radaraddon parent: reported by the build, not this check
            problems = set()
            for el in m.get("elements") or []:
                for face in (el.get("faces") or {}).values():
                    t = face.get("texture", "")
                    if t.startswith("#") and resolve(tex, t[1:]) is None:
                        problems.add("undefined " + t)
            for v in (m.get("textures") or {}).values():
                if v.startswith("#"):
                    continue
                tns, tpath = split(v)
                if tns == "radaraddon" and not os.path.exists(os.path.join(ROOT, tns, "textures", tpath + ".png")):
                    problems.add("missing texture " + v)
            if problems:
                bad += 1
                print(rel, sorted(problems))
    print("model textures:", "ok" if bad == 0 else f"{bad} model(s) with problems")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
