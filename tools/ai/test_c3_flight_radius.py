#!/usr/bin/env python3
"""C3: WeaponFlightTicketMath radius clamp. No game build."""
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon/WeaponFlightTicketMath.java"


def main():
    jdk = os.environ.get("JAVA_HOME")
    fallback = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
    javac = str(Path(jdk) / "bin" / "javac.exe") if jdk else str(fallback / "javac.exe")
    java = str(Path(jdk) / "bin" / "java.exe") if jdk else str(fallback / "java.exe")
    with tempfile.TemporaryDirectory(prefix="c3-radius-") as tmp:
        work = Path(tmp)
        dest = work / "com/yourname/radaraddon"
        dest.mkdir(parents=True)
        shutil.copy(SRC, dest / "WeaponFlightTicketMath.java")
        harness = work / "C3Radius.java"
        harness.write_text(
            "import com.yourname.radaraddon.WeaponFlightTicketMath;\n"
            "public class C3Radius {\n"
            " static void check(boolean b,String s){if(!b)throw new AssertionError(s);}\n"
            " public static void main(String[] a){\n"
            "  check(WeaponFlightTicketMath.radius(0,0,false)==4,\"missile radius stays 4\");\n"
            "  check(WeaponFlightTicketMath.radius(16,0,false)==4,\"missile radius ignores speed\");\n"
            "  check(WeaponFlightTicketMath.radius(48,0,false)==4,\"fast missile stays 4\");\n"
            "  check(WeaponFlightTicketMath.radius(0,0,true)==2,\"bomb radius stays 2\");\n"
            "  check(WeaponFlightTicketMath.radius(80,0,true)==2,\"bomb radius stays 2\");\n"
            "  check(WeaponFlightTicketMath.radius(Double.NaN,0,false)==4,\"nan missile stays 4\");\n"
            "  System.out.println(\"PASS 6 c3 radius\");\n"
            " }\n"
            "}\n",
            encoding="utf-8",
        )
        subprocess.check_call(
            [javac, "-encoding", "UTF-8", str(dest / "WeaponFlightTicketMath.java"), str(harness)],
            cwd=work,
        )
        subprocess.check_call([java, "-cp", str(work), "C3Radius"], cwd=work)


if __name__ == "__main__":
    main()
