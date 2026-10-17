# Strip DsJProbe call sites and unused imports.
from pathlib import Path
import re

ROOTS = [Path(r"D:/5-deploy/src/main/java"), Path(r"D:/5/src/main/java")]
REGION = re.compile(r"\n[ \t]*// #region agent log\n.*?// #endregion\n", re.S)
CALL = re.compile(
    r"\n[ \t]*(?:com\.yourname\.radaraddon\.(?:debug|deadlystrike)\.)?DsJProbe\.(?:log|sparse)\([^;]*\);\n",
    re.S,
)
IMP = re.compile(r"\nimport com\.yourname\.radaraddon\.debug\.DsJProbe;\r?\n")


def strip_text(text: str) -> str:
    prev = None
    while prev != text:
        prev = text
        text = REGION.sub("\n", text)
        text = CALL.sub("\n", text)
    text = IMP.sub("\n", text)
    return text


def main():
    n = 0
    for root in ROOTS:
        if not root.exists():
            continue
        for p in root.rglob("*.java"):
            if p.name == "DsJProbe.java":
                continue
            raw = p.read_text(encoding="utf-8")
            out = strip_text(raw)
            if out != raw:
                p.write_text(out, encoding="utf-8", newline="\n")
                n += 1
                print("stripped", p)
    print("files", n)


if __name__ == "__main__":
    main()
