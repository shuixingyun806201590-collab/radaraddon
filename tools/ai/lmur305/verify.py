"""Verify one TK-017 receipt and its frame set. Visual quality still needs inspection."""
from hashlib import sha256
from pathlib import Path
import re
import struct
import sys

if len(sys.argv) != 2:
    raise SystemExit("python -B tools/ai/lmur305/verify.py <task output dir>")
directory = Path(sys.argv[1]).resolve(strict=True)
task = directory.name
log = (directory / f"{task}.log").read_text("utf-8", errors="replace")
shots = directory / f"{task}-screenshots"
views = re.findall(r'"(\d\d-[a-z-]+)"', Path(__file__).with_name("LmurProbe.java").read_text("utf-8"))
errors = []

if len(set(views)) != 13:
    raise ValueError("Invalid LMUR shot list")
for marker in ("START", "LOAD PASS", "REJECT PASS", "TV PASS", "IR PASS",
               "HMD PASS selected=0", "HMD PASS selected=1", "DONE PASS shots=13"):
    if log.count("LMUR305_" + marker) != 1:
        errors.append(f"Expected one LMUR305_{marker}")
pod = [line for line in log.splitlines() if "LMUR305_POD PASS" in line]
if len(pod) != 2 or "LOBL READY" not in pod[0] or "LOAL DL" not in pod[1]:
    errors.append("Missing ordered pod confirmations")
for line in log.splitlines():
    if "LMUR305_FAIL" in line:
        errors.append(line)
if re.findall(r"LMUR305_VIEW (\S+)", log) != views:
    errors.append("Incomplete or unordered sequence")
hashes = set()
for name in views:
    path = shots / f"{name}.png"
    if not path.is_file():
        errors.append(f"Missing {path.name}")
        continue
    data = path.read_bytes()
    if not data.startswith(b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR" + struct.pack(">II", 1280, 720)) \
            or not data.endswith(b"IEND\xaeB\x60\x82"):
        errors.append(f"Invalid or truncated 1280x720 PNG {path.name}")
    digest = sha256(data).digest()
    if digest in hashes:
        errors.append(f"Repeated frame {path.name}")
    hashes.add(digest)
if errors:
    raise SystemExit("\n".join(errors))
print(f"{task} passed state and file checks. Visually review the 13 frames under {shots}.")
