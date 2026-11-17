"""SFX-HIT-1 acceptance 3: the built hit / flyby sounds and their registration.

- every manifest output exists and its sha256 matches; mono 44.1 kHz; not silent in the first 20 ms (trimmed);
  decoded peak <= -2.5 dBFS; integrated loudness (2 s silence appended) within +-1.5 LU of its target
- sounds.json: every new event's files exist, >= 3 variants each; every HitSfxSounds name is in sounds.json;
  the entries that existed at the base commit are unchanged (compared with git)
- budget: <= 240 outputs, <= 6 MB
Needs ffmpeg/ffprobe. Usage: python3 tools/ai/verify_hit_audio.py [base-commit]
"""
import hashlib, json, os, re, subprocess, sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
BASE = sys.argv[1] if len(sys.argv) > 1 else "733533d63"
fails = []


def fail(m):
    fails.append(m)


def probe(path):
    r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=channels,sample_rate", "-of", "csv=p=0", path],
                       capture_output=True, text=True)
    return r.stdout.strip()


def measure(path):
    e = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-i", path, "-af", "apad=pad_dur=2,ebur128=peak=sample", "-f", "null", "-"],
                       capture_output=True, text=True).stderr
    i = re.findall(r"I:\s+(-?[\d.]+) LUFS", e)
    p = re.findall(r"Peak:\s+(-?[\d.]+|-inf) dBFS", e)
    return (float(i[-1]) if i else None), (float(p[-1]) if p and p[-1] != "-inf" else None)


def head_level(path):
    e = subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-i", path, "-af", "atrim=0:0.02,volumedetect", "-f", "null", "-"],
                       capture_output=True, text=True).stderr
    m = re.findall(r"max_volume:\s+(-?[\d.]+|-inf) dB", e)
    return float(m[-1]) if m and m[-1] != "-inf" else -200.0


man = json.load(open(os.path.join(ROOT, "art/hit_audio/manifest.json")))
total = 0
for m in man:
    p = os.path.join(ROOT, m["output"])
    if not os.path.exists(p):
        fail("missing " + m["output"])
        continue
    b = open(p, "rb").read()
    total += len(b)
    if hashlib.sha256(b).hexdigest() != m["sha256"]:
        fail("sha256 " + m["output"])
    if probe(p) != "44100,1":
        fail("not mono 44.1k " + m["output"] + " " + probe(p))
    lufs, peak = measure(p)
    if peak is None or peak > -2.5:
        fail("peak %s %s" % (peak, m["output"]))
    if lufs is None or abs(lufs - m["target_lufs"]) > 1.5:
        fail("loudness %s vs %s %s" % (lufs, m["target_lufs"], m["output"]))
    if head_level(p) < -55.0:
        fail("silent head " + m["output"])
if len(man) > 240:
    fail("outputs %d > 240" % len(man))
if total > 6 * 1024 * 1024:
    fail("size %d > 6 MB" % total)

sj = json.load(open(os.path.join(ROOT, "src/main/resources/assets/radaraddon/sounds.json"), encoding="utf-8"))
base = json.loads(subprocess.run(["git", "-C", ROOT, "show", BASE + ":src/main/resources/assets/radaraddon/sounds.json"],
                                 capture_output=True, text=True, check=True).stdout)
for k, v in base.items():
    if sj.get(k) != v:
        fail("old sounds.json entry changed: " + k)
src = open(os.path.join(ROOT, "src/main/java/com/yourname/radaraddon/sfx/hit/HitSfxRules.java"), encoding="utf-8").read()
names = []
for c in ("small", "medium", "large"):
    for l in ("near", "mid", "far"):
        names += ["hit_ricochet_%s_%s" % (c, l), "hit_penetrate_%s_%s" % (c, l), "hit_nonpen_%s_%s" % (c, l)]
        names += ["hit_surface_%s_%s_%s" % (c, mat, l) for mat in ("wood", "earth", "water", "concrete")]
        names += ["flyby_%s_sub_%s" % (c, l), "flyby_%s_super_%s" % (c, l)]
for n in names:
    e = sj.get(n)
    if e is None:
        fail("sounds.json lacks " + n)
        continue
    files = [s["name"] if isinstance(s, dict) else s for s in e["sounds"]]
    if len(files) < 3:
        fail("fewer than 3 variants " + n)
    for f in files:
        ns, path = f.split(":", 1)
        if not os.path.exists(os.path.join(ROOT, "src/main/resources/assets", ns, "sounds", path + ".ogg")):
            fail("missing file %s for %s" % (f, n))
new = [k for k in sj if k not in base]
if sorted(new) != sorted(names):
    fail("new sounds.json keys differ from the registered names: extra %s missing %s" % (sorted(set(new) - set(names))[:5], sorted(set(names) - set(new))[:5]))
print("outputs=%d bytes=%d events=%d" % (len(man), total, len(names)))
print("FAIL\n  " + "\n  ".join(fails) if fails else "verify_hit_audio PASS")
sys.exit(1 if fails else 0)
