"""FM2-1a guard (11-25, bench C): every name DhGroundDhTerrain reflects on DH must be one Check.java.txt checked against the
DH 2.4.5-b jar. A global rename (Column -> DhGroundDhColumn) once broke a string literal and no compile could see it.
Run: python tools/ai/farmesh/dhcheck/names.py (exit 1 on a name the jar check does not have)."""
import re, sys, pathlib
root = pathlib.Path(__file__).resolve().parents[4]
src = (root / "src/main/java/com/yourname/radaraddon/dhground/client/DhGroundDhTerrain.java").read_text(encoding="utf-8")
chk = (pathlib.Path(__file__).parent / "Check.java.txt").read_text(encoding="utf-8")
pat = r'(?:forName|getMethod|getField)\("([^"]+)"'
used, checked = set(re.findall(pat, src)), set(re.findall(pat, chk)) | set(re.findall(r'"([A-Za-z$.]+)"', chk))
missing = sorted(n for n in used if n not in checked)
print("reflected names:", len(used), "not in the jar check:", missing or "none")
sys.exit(1 if missing else 0)
