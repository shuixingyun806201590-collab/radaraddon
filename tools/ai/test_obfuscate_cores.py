"""B2 obfuscateCores: proves private core members are renamed, public/kept names
survive, behaviour is unchanged, the mapping file is correct, and output is
deterministic.

Needs javac/java (portable lookup like other cards) and an ASM core jar. If no ASM
jar is found anywhere (container without a Gradle/Maven ASM), the ASM-dependent half
SKIPs with a clear message and the pure-Java keep-list / selection logic is still
tested via ObfKeep.

Usage:
    python3 tools/ai/test_obfuscate_cores.py
    python3 tools/ai/test_obfuscate_cores.py --jdk /path/to/jdk17
"""
import glob
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OBF_SRC = ROOT / "tools/seal/obf"
KEEP_FILE = ROOT / "tools/seal/obfuscate-keep.txt"


def tool(name: str) -> str:
    """--jdk, then JAVA_HOME, then PATH; with or without .exe (W1/EW-10 convention)."""
    jdk = None
    if "--jdk" in sys.argv:
        jdk = sys.argv[sys.argv.index("--jdk") + 1]
    jdk = jdk or os.environ.get("JAVA_HOME")
    if jdk:
        for cand in (name, name + ".exe"):
            path = Path(jdk) / "bin" / cand
            if path.exists():
                return str(path)
    found = shutil.which(name)
    if found:
        return found
    raise SystemExit("No " + name + " found; pass --jdk <JDK 17> or set JAVA_HOME")


def find_asm() -> str:
    patterns = [
        "/opt/gradle*/lib/asm-9*.jar",
        "/opt/*gradle*/lib/asm-9*.jar",
        "/opt/apache-maven*/lib/asm-9*.jar",
        str(Path.home() / ".gradle/caches/**/org.ow2.asm/asm/**/asm-*.jar"),
        "/root/.gradle/caches/**/org.ow2.asm/asm/**/asm-*.jar",
        str(Path.home() / ".m2/**/org/ow2/asm/asm/**/asm-*.jar"),
        "/root/.m2/**/org/ow2/asm/asm/**/asm-*.jar",
    ]
    for pat in patterns:
        for hit in sorted(glob.glob(pat, recursive=True)):
            # asm core, not asm-tree/commons/analysis/util
            base = Path(hit).name
            if base.startswith("asm-9") and "-" not in base[4:].rstrip(".jar"):
                return hit
            if base.startswith("asm-") and base[4].isdigit():
                return hit
    return ""


# ---- sample sources (self-contained, no Minecraft imports) ---------------------

SENSOR = "com/yourname/radaraddon/sensor"
NONCORE = "com/yourname/radaraddon/client"

SAMPLES = {
    f"{SENSOR}/SampleCore.java": """
package com.yourname.radaraddon.sensor;
public final class SampleCore implements java.io.Serializable {
    private static final long serialVersionUID = 7L;   // kept by name
    private int secret = 40;                            // private field -> renamed
    public int api() { return helper() + new Inner().bump(this); }  // public -> kept
    private int helper() { return secret + 2; }         // private method -> renamed
    static final class Inner {                           // nestmate reads private field
        int bump(SampleCore c) { return c.secret - 40; }
    }
    public static int run() { return new SampleCore().api(); }
}
""",
    f"{SENSOR}/SampleRecord.java": """
package com.yourname.radaraddon.sensor;
public record SampleRecord(int a, int b) {   // record components must not change
    public int sum() { return a + b; }
}
""",
    f"{SENSOR}/SampleEnum.java": """
package com.yourname.radaraddon.sensor;
public enum SampleEnum { X, Y;            // constants must not change
    public int idx() { return ordinal(); }
}
""",
    f"{SENSOR}/KeptByName.java": """
package com.yourname.radaraddon.sensor;
public final class KeptByName {
    private int controllerPos() { return 11; }   // private but kept via `name` rule
    public int read() { return controllerPos(); }
}
""",
    f"{NONCORE}/NonCore.java": """
package com.yourname.radaraddon.client;
public final class NonCore {
    private int priv() { return 5; }     // private but NOT in a core package -> kept
    public int read() { return priv(); }
}
""",
}

PROBE = """
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Arrays;
import java.util.TreeSet;
public class Probe {
    public static void main(String[] a) throws Exception {
        URL u = new java.io.File(a[0]).toURI().toURL();
        try (URLClassLoader cl = new URLClassLoader(new URL[]{u}, ClassLoader.getSystemClassLoader())) {
            Class<?> core = cl.loadClass("com.yourname.radaraddon.sensor.SampleCore");
            System.out.println("run=" + core.getMethod("run").invoke(null));
            TreeSet<String> cm = new TreeSet<>();
            for (Method m : core.getDeclaredMethods()) cm.add(m.getName());
            System.out.println("coreMethods=" + cm);
            TreeSet<String> cf = new TreeSet<>();
            for (java.lang.reflect.Field f : core.getDeclaredFields()) cf.add(f.getName());
            System.out.println("coreFields=" + cf);

            Class<?> rec = cl.loadClass("com.yourname.radaraddon.sensor.SampleRecord");
            Object r = rec.getConstructor(int.class, int.class).newInstance(3, 4);
            System.out.println("recSum=" + rec.getMethod("sum").invoke(r));
            System.out.println("recA=" + rec.getMethod("a").invoke(r));
            TreeSet<String> rf = new TreeSet<>();
            for (java.lang.reflect.Field f : rec.getDeclaredFields()) rf.add(f.getName());
            System.out.println("recFields=" + rf);

            Class<?> en = cl.loadClass("com.yourname.radaraddon.sensor.SampleEnum");
            Object x = Enum.valueOf((Class) en, "X");
            System.out.println("enumIdx=" + en.getMethod("idx").invoke(x));

            Class<?> kept = cl.loadClass("com.yourname.radaraddon.sensor.KeptByName");
            System.out.println("kept=" + kept.getMethod("read").invoke(kept.getConstructor().newInstance()));
            TreeSet<String> km = new TreeSet<>();
            for (Method m : kept.getDeclaredMethods()) km.add(m.getName());
            System.out.println("keptMethods=" + km);

            Class<?> nc = cl.loadClass("com.yourname.radaraddon.client.NonCore");
            System.out.println("noncore=" + nc.getMethod("read").invoke(nc.getConstructor().newInstance()));
            TreeSet<String> nm = new TreeSet<>();
            for (Method m : nc.getDeclaredMethods()) nm.add(m.getName());
            System.out.println("noncoreMethods=" + nm);
        }
    }
}
"""

KEEPTEST = """
import java.nio.file.*;
import java.util.*;
import obftool.ObfKeep;
public class KeepTest {
    static int acc_PRIVATE = 0x0002, PUBLIC = 0x0001, SYNTH = 0x1000;
    public static void main(String[] a) throws Exception {
        check(ObfKeep.isCore("com/yourname/radaraddon/sensor/X"), "isCore sensor");
        check(ObfKeep.isCore("com/yourname/radaraddon/flight/prediction/Y"), "isCore flight.prediction");
        check(ObfKeep.isCore("com/yourname/radaraddon/guidance/aam/Z"), "isCore guidance.aam");
        check(!ObfKeep.isCore("com/yourname/radaraddon/client/C"), "client not core");
        check(!ObfKeep.isCore("com/yourname/radaraddon/network/N"), "network not core");

        check(ObfKeep.candidate(0).equals("a"), "cand0");
        check(ObfKeep.candidate(25).equals("z"), "cand25");
        check(ObfKeep.candidate(26).equals("aa"), "cand26");

        ObfKeep.KeepList k = ObfKeep.loadKeep(Paths.get(a[0]));
        check(k.names.contains("serialVersionUID"), "keep serialVersionUID");
        check(k.names.contains("controllerPos"), "keep controllerPos");

        String own = "com/yourname/radaraddon/sensor/SampleCore";
        check(ObfKeep.renamable(acc_PRIVATE, "helper", false, own, k), "private renamable");
        check(!ObfKeep.renamable(PUBLIC, "api", false, own, k), "public kept");
        check(!ObfKeep.renamable(acc_PRIVATE|SYNTH, "x", false, own, k), "synthetic kept");
        check(!ObfKeep.renamable(acc_PRIVATE, "serialVersionUID", false, own, k), "serialVersionUID kept");
        check(!ObfKeep.renamable(acc_PRIVATE, "lambda$foo$0", false, own, k), "lambda kept");
        check(!ObfKeep.renamable(acc_PRIVATE, "controllerPos", false, own, k), "name-keep");
        check(!ObfKeep.renamable(acc_PRIVATE, "anything", true, own, k), "record kept");
        check(!ObfKeep.renamable(acc_PRIVATE, "m", false, "com/yourname/radaraddon/sensor/RadarSeal", k), "class-keep");

        // assign deterministic + collision-aware
        List<String> olds = Arrays.asList("secret", "helper");
        Set<String> taken = new TreeSet<>(Arrays.asList("api", "a"));
        Map<String,String> m1 = ObfKeep.assign(olds, taken);
        Map<String,String> m2 = ObfKeep.assign(olds, taken);
        check(m1.equals(m2), "assign deterministic");
        for (String v : m1.values()) check(!taken.contains(v), "assign avoids taken: " + v);
        check(new HashSet<>(m1.values()).size() == m1.size(), "assign unique");
        System.out.println("KEEPTEST OK");
    }
    static void check(boolean c, String msg) { if (!c) throw new AssertionError(msg); }
}
"""


def run(cmd):
    p = subprocess.run(cmd, capture_output=True, text=True)
    if p.returncode != 0:
        raise SystemExit("cmd failed: " + " ".join(map(str, cmd)) + "\n" + p.stdout + "\n" + p.stderr)
    return p.stdout


def write_sources(base: Path, mapping):
    out = []
    for rel, body in mapping.items():
        p = base / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(body, encoding="utf-8")
        out.append(p)
    return out


def parse_probe(text):
    d = {}
    for line in text.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            d[k.strip()] = v.strip()
    return d


def main():
    javac, java = tool("javac"), tool("java")
    work = Path(tempfile.mkdtemp(prefix="obf-test-"))
    try:
        asm = find_asm()

        # ---- pure-Java ObfKeep test (always runs; compiles ObfKeep alone, no ASM) ----
        keepdir = work / "keep"
        keepdir.mkdir()
        run([javac, "--release", "17", "-encoding", "UTF-8", "-d", str(keepdir),
             str(OBF_SRC / "ObfKeep.java")])
        (work / "KeepTest.java").write_text(KEEPTEST, encoding="utf-8")
        run([javac, "--release", "17", "-cp", str(keepdir), "-d", str(keepdir),
             str(work / "KeepTest.java")])
        out = run([java, "-cp", str(keepdir), "KeepTest", str(KEEP_FILE)])
        assert "KEEPTEST OK" in out, out
        print("PASS ObfKeep policy/selection/determinism")

        if not asm:
            print("SKIP ASM half: no ASM core jar found "
                  "(looked under /opt gradle+maven, ~/.gradle, /root/.m2). "
                  "Pure-Java keep-list/selection still verified above.")
            return

        print("asm=" + asm)

        # ---- compile the obfuscator ----
        obfout = work / "obfout"
        obfout.mkdir()
        run([javac, "--release", "17", "-encoding", "UTF-8", "-cp", asm, "-d", str(obfout),
             str(OBF_SRC / "ObfKeep.java"), str(OBF_SRC / "ObfuscateCores.java")])

        # ---- compile sample classes + build the source jar ----
        srcdir = work / "src"
        srcs = write_sources(srcdir, SAMPLES)
        classes = work / "classes"
        classes.mkdir()
        run([javac, "--release", "17", "-encoding", "UTF-8", "-g", "-d", str(classes),
             *map(str, srcs)])
        orig_jar = work / "orig.jar"
        run([java.replace("java", "jar") if False else tool("jar"), "cf", str(orig_jar),
             "-C", str(classes), "."])

        def obfuscate_copy(dst_name):
            jar = work / dst_name
            shutil.copyfile(orig_jar, jar)
            run([java, "-cp", os.pathsep.join([str(obfout), asm]), "obftool.ObfuscateCores",
                 "--keep", str(KEEP_FILE), str(jar)])
            return jar

        obf_jar = obfuscate_copy("obf.jar")
        obf_jar2 = obfuscate_copy("obf2.jar")

        # ---- behaviour: run Probe on original and obfuscated ----
        (work / "Probe.java").write_text(PROBE, encoding="utf-8")
        probe_dir = work / "probe"
        probe_dir.mkdir()
        run([javac, "--release", "17", "-d", str(probe_dir), str(work / "Probe.java")])
        before = parse_probe(run([java, "-cp", str(probe_dir), "Probe", str(orig_jar)]))
        after = parse_probe(run([java, "-cp", str(probe_dir), "Probe", str(obf_jar)]))

        # behaviour unchanged everywhere
        for key in ("run", "recSum", "recA", "enumIdx", "kept", "noncore"):
            assert before[key] == after[key], f"behaviour changed {key}: {before[key]} -> {after[key]}"
        assert after["run"] == "42", after["run"]
        print("PASS behaviour unchanged (run/record/enum/kept/noncore)")

        # public kept, private renamed in core class
        assert "api" in after["coreMethods"], after["coreMethods"]
        assert "helper" not in after["coreMethods"], "private method not renamed: " + after["coreMethods"]
        assert "run" in after["coreMethods"], after["coreMethods"]
        assert "serialVersionUID" in after["coreFields"], after["coreFields"]
        assert "secret" not in after["coreFields"], "private field not renamed: " + after["coreFields"]
        print("PASS core: public/serialVersionUID kept, private field+method renamed")

        # record untouched, enum constants fine, keep-by-name honoured, non-core untouched
        assert after["recFields"] == "[a, b]", after["recFields"]
        assert "controllerPos" in after["keptMethods"], after["keptMethods"]
        assert "priv" in after["noncoreMethods"], "non-core private wrongly renamed: " + after["noncoreMethods"]
        print("PASS record components, keep-by-name, and non-core package all preserved")

        # ---- mapping file correctness ----
        mp = (obf_jar.parent / (obf_jar.name + ".obfmap.txt")).read_text(encoding="utf-8")
        assert "class com/yourname/radaraddon/sensor/SampleCore" in mp, mp
        assert "secret -> " in mp, mp
        assert "helper -> " in mp, mp
        assert "SampleRecord" not in mp, "record class should not appear in mapping"
        assert "NonCore" not in mp, "non-core class should not appear in mapping"
        assert "KeptByName" not in mp, "fully-kept class should not appear in mapping"
        print("PASS mapping file lists renamed core members only")

        # ---- determinism: core class bytes + mapping identical across two runs ----
        import zipfile
        def core_bytes(jarp):
            d = {}
            with zipfile.ZipFile(jarp) as z:
                for n in z.namelist():
                    if n.endswith(".class") and "/sensor/" in n:
                        d[n] = z.read(n)
            return d
        assert core_bytes(obf_jar) == core_bytes(obf_jar2), "non-deterministic class bytes"
        mp2 = (obf_jar2.parent / (obf_jar2.name + ".obfmap.txt")).read_text(encoding="utf-8")

        def strip_jar_line(text):  # the "# jar: <name>" comment reflects the filename
            return "\n".join(l for l in text.splitlines() if not l.startswith("# jar:"))
        assert strip_jar_line(mp) == strip_jar_line(mp2), "non-deterministic mapping"
        print("PASS deterministic (identical core bytes + mapping across runs)")

        print("ALL PASS")
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == "__main__":
    main()
