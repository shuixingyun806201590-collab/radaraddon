#!/bin/sh
# BREAD-B2A 3.2a offline: BreadRpgBlockBreak.pick (javac with the Minecraft-free stand-in of the class's imports is not
# needed: pick is compiled out of the real file by stripping its world half).
set -e
ROOT=$(CDPATH= cd -- "$(dirname "$0")/../../.." && pwd)
OUT=$(mktemp -d); SRC=$OUT/src/com/yourname/radaraddon/bread/rpg; mkdir -p $SRC
R=$ROOT/src/main/java/com/yourname/radaraddon/bread/rpg
cp $R/BreadRpgCell.java $SRC/
# keep the class header, constants that need no Minecraft, and pick(); drop imports and the world half
python3 - "$R/BreadRpgBlockBreak.java" "$SRC/BreadRpgBlockBreak.java" <<'PY'
import re, sys
s = open(sys.argv[1], encoding="utf-8").read()
s = re.sub(r"^import (?!java\.util\.).*\n", "", s, flags=re.M)
s = re.sub(r"\n\tpublic static final TagKey<Block>[^\n]*", "", s)
i = s.index("\t/** Breaks what the hit takes")
s = s[:i].rstrip() + "\n}\n"
open(sys.argv[2], "w", encoding="utf-8").write(s)
PY
javac -encoding UTF-8 -d "$OUT" $SRC/*.java "$ROOT/tools/ai/bread_b2a/BreadRpgBlockBreakTest.java"
java -cp "$OUT" com.yourname.radaraddon.bread.rpg.BreadRpgBlockBreakTest
