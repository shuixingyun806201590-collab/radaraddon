#!/usr/bin/env python3
"""Compile the pool-only Forge client driver without touching the mod or a live instance."""
import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile

SOURCE = Path(__file__).resolve().parent / "driver"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--classpath-file", type=Path, default=os.getenv("TK017_CLASSPATH_FILE"),
                        help="Forge 1.20.1 and library classpath (colon-separated on Linux)")
    parser.add_argument("--srg-jar", type=Path, default=os.getenv("TK017_SRG_JAR"),
                        help="Prepend patched Forge 1.20.1 SRG client jar if cp.txt uses official names")
    parser.add_argument("--out", type=Path, default=Path("tk017-driver.jar"))
    args = parser.parse_args()
    if not args.classpath_file:
        parser.error("provide --classpath-file or TK017_CLASSPATH_FILE")
    cp = args.classpath_file.read_text(encoding="utf-8-sig").strip()
    if args.srg_jar:
        cp = str(args.srg_jar.resolve(strict=True)) + os.pathsep + cp
    if not cp or any(c in cp for c in '\n\r"'):
        parser.error("expected a plain, single-line classpath")
    out = args.out.absolute()
    if out.suffix != ".jar":
        parser.error("--out must be a test jar path")
    out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix=".tk017-build-", dir=out.parent) as d:
        stage = Path(d)
        classes = stage / "classes"
        classes.mkdir()
        src = stage / "PoolDriver.java"
        shutil.copyfile(SOURCE / "PoolDriver.java.txt", src)
        opts = stage / "classpath.args"
        opts.write_text('-cp "' + cp.replace("\\", "/") + '"', encoding="utf-8")
        # Use SRG directly. Do not remap this jar a second time with FART.
        subprocess.run(["javac", "-J-Dfile.encoding=UTF-8", "--release", "17", "-encoding", "UTF-8",
                        "-proc:none", "@" + str(opts), "-d", str(classes), str(src)], check=True)
        built = stage / "driver.jar"
        with zipfile.ZipFile(built, "w") as jar:
            for folder in (classes, SOURCE / "resources"):
                for path in sorted(folder.rglob("*")):
                    if path.is_file():
                        jar.writestr(zipfile.ZipInfo(path.relative_to(folder).as_posix()),
                                     path.read_bytes(), compress_type=zipfile.ZIP_DEFLATED)
        with zipfile.ZipFile(built) as jar:
            if jar.testzip() or not {"tk017/pool/PoolDriver.class", "META-INF/mods.toml"} <= set(jar.namelist()):
                raise RuntimeError("incomplete TK-017 driver")
        os.replace(built, out)
    print(out)


if __name__ == "__main__":
    main()
