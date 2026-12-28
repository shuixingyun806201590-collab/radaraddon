#!/usr/bin/env python3
"""Compile real BuildIdentity and check the identity line. No game build."""
import os
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/BuildIdentity.java"
VERSION = re.search(r"(?m)^version\s*=\s*'([^']+)'", (ROOT / "build.gradle").read_text(encoding="utf-8")).group(1)
EXPECTED = (
    f"Early Warning {VERSION} build=abc123def456 dirty=false protocols "
    "main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1"
)
HARNESS = r"""
import com.yourname.radaraddon.BuildIdentity;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Properties;

public class BuildIdentityHarness {
    static int n;
    static void check(boolean b, String s) {
        if (!b) throw new AssertionError(s);
        n++;
    }
    static Properties props(String text) {
        return BuildIdentity.load(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }
    static LinkedHashMap<String, String> proto() {
        LinkedHashMap<String, String> m = new LinkedHashMap<>();
        m.put("main", "356");
        m.put("eo", "4");
        m.put("munition", "6");
        m.put("ext", "1");
        m.put("rcws", "1");
        m.put("dsAsset", "7");
        m.put("dsFigurine", "5");
        m.put("dsPolicy", "11");
        m.put("bread", "1");
        return m;
    }
    public static void main(String[] args) {
        String expected = "Early Warning @VERSION@ build=abc123def456 dirty=false protocols main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1";
        Properties full = props("version=@VERSION@\ncommit=abc123def456\ndirty=false\nbuilt=2026-10-15T00:00:00Z\n");
        String line = BuildIdentity.line(full, proto());
        if (!expected.equals(line)) {
            throw new AssertionError("want=" + expected + " got=" + line);
        }
        n++;
        Properties missing = BuildIdentity.load(null);
        String miss = BuildIdentity.line(missing, proto());
        check(miss.startsWith("Early Warning @VERSION@ "), "missing resource version");
        check(BuildIdentity.line(new Properties(), proto()).startsWith("Early Warning @VERSION@ "), "empty properties version");
        check("@VERSION@".equals(props("version=   \n").getProperty("version")), "blank version");
        check(miss.contains("build=unknown"), "missing file commit");
        check(miss.contains("dirty=true"), "missing file dirty");
        Properties unk = props("version=0.9.0\ncommit=unknown\ndirty=false\n");
        String u = BuildIdentity.line(unk, proto());
        check(u.startsWith("Early Warning 0.9.0 "), "provided metadata takes precedence");
        check(u.contains("build=unknown"), "unknown commit");
        check(u.contains("dirty=true"), "unknown forces dirty");
        check(u.contains("main=356 eo=4 munition=6 ext=1 rcws=1 dsAsset=7 dsFigurine=5 dsPolicy=11 bread=1"), "protocol order");
        System.out.println("PASS " + n + " build identity");
    }
}
"""


def tools():
    jdk = os.environ.get("JAVA_HOME")
    if jdk:
        return str(Path(jdk) / "bin" / "javac.exe"), str(Path(jdk) / "bin" / "java.exe")
    return "javac", "java"


def compile_and_run(source: Path) -> subprocess.CompletedProcess:
    javac, java = tools()
    with tempfile.TemporaryDirectory(prefix="ew01-id-") as tmp:
        work = Path(tmp)
        dest = work / "src/com/yourname/radaraddon/BuildIdentity.java"
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy(source, dest)
        harness = work / "src/BuildIdentityHarness.java"
        harness.write_text(HARNESS.replace("@VERSION@", VERSION), encoding="utf-8")
        files = [str(p) for p in (work / "src").rglob("*.java")]
        subprocess.check_call(
            [javac, "-encoding", "UTF-8", "-d", str(work / "out")] + files,
            cwd=work,
        )
        return subprocess.run(
            [java, "-cp", str(work / "out"), "BuildIdentityHarness"],
            cwd=work,
            text=True,
            capture_output=True,
        )


def main() -> int:
    if not SRC.is_file():
        print("missing", SRC, file=sys.stderr)
        return 1
    result = compile_and_run(SRC)
    sys.stdout.write(result.stdout)
    sys.stderr.write(result.stderr)
    if result.returncode != 0:
        return result.returncode
    if EXPECTED.split(" protocols ")[1] not in result.stdout and "PASS" not in result.stdout:
        print("expected PASS", file=sys.stderr)
        return 1
    print("ok expected line:", EXPECTED)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
