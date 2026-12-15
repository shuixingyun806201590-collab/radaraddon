"""DH reflection check (AIRC 11-25, after bench C found dhprobe bound a method DH does not have).

Every class, method (with its parameter types) and field our source reaches in Distant Horizons by reflection is resolved
against the DH jar itself with javap: no hand-kept list (the old dhcheck kept its own copy of the names and so passed while the
source was wrong). Run after any rename and before a bench jar:

    python tools/ai/farmesh/dhcheck/reflect_check.py --jar <DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar>
    python tools/ai/farmesh/dhcheck/reflect_check.py --fetch      (downloads it from Modrinth into the scratch dir, SHA checked)

Files: every source file that names com.seibel.distanthorizons. Resolved:
  Class.forName("..." or API + "...")                       the class is in the jar
  v = Class.forName(...)  then  v.getMethod("m", T.class..) the method with exactly those parameter types (supertypes walked)
  v.getField("f") / getConstructor(T.class..)               likewise
  p = <class>.getField("f").get(null)                       p's type the field's declared type, for p.getClass().getMethod(..)
  DhSettings' keys "Group.field"                             Config$Group has public static field `field`
Receivers known only at run time (x.getClass() of an unknown x, another mod's classes) are listed as not checked, never passed.
Exit 0 all resolved, 1 a name the jar does not have, 2 no jar. `workspace.py check` runs it with --auto (the jar from DH_JAR,
the --fetch cache or bench/pack-jars) and fails on 1; with no jar it says NOT RUN.
"""
import argparse, hashlib, pathlib, re, subprocess, sys, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[4]
SHA = "e29c5d6a47ce40ec174f96104ac3639605de30e3811b39907de7070feb230cc2"
URL = "https://cdn.modrinth.com/data/uCdwusMi/versions/lC6CwqPp/DistantHorizons-2.4.5-b-1.20.1-fabric-forge.jar"
DH = "com.seibel.distanthorizons."
CACHE = pathlib.Path.home() / ".cache" / "radaraddon" / "dh-2.4.5-b.jar"
PRIM = {"int", "long", "float", "double", "boolean", "byte", "short", "char", "void"}
JDK = {"String": "java.lang.String", "List": "java.util.List", "Color": "java.awt.Color", "Object": "java.lang.Object",
       "Map": "java.util.Map", "Collection": "java.util.Collection"}


class Jar:
    def __init__(self, path):
        self.path = str(path)
        self.names = {n[:-6].replace("/", ".") for n in zipfile.ZipFile(path).namelist() if n.endswith(".class")}
        self.cache = {}

    def has(self, cls):
        return cls in self.names

    def members(self, cls, declared=False):
        """(supertypes, methods {name: [param lists]}, fields {name: type}, constructors [param lists]) of a jar class."""
        key = (cls, declared)
        if key in self.cache:
            return self.cache[key]
        out = subprocess.run(["javap", "-private" if declared else "-public", "-cp", self.path, cls], capture_output=True, text=True).stdout
        sup, methods, fields, ctors = [], {}, {}, []
        simple = cls.split(".")[-1]
        for line in out.splitlines():
            line = re.sub(r"<[^<>]*(<[^<>]*>[^<>]*)*>", "", line).strip()
            m = re.match(r".*\b(class|interface)\s+\S+(.*)\{", line)
            if m:
                sup += [s.strip() for s in re.split(r"\bextends\b|\bimplements\b|,", m.group(2)) if s.strip()]
                continue
            m = re.match(r"(?:public\s+)?(?:[\w\s]*\s)?([\w.$\[\]]+)\s+([\w$]+)\(([^)]*)\)", line)
            if m and "(" in line:
                params = [p.strip() for p in m.group(3).split(",") if p.strip()]
                methods.setdefault(m.group(2), []).append(params)
                continue
            m = re.match(r"public\s+([\w.$]+)\(([^)]*)\)", line)
            if m and m.group(1).split(".")[-1] == simple.split("$")[-1] or (m and m.group(1) == cls):
                ctors.append([p.strip() for p in m.group(2).split(",") if p.strip()])
                continue
            m = re.match(r"[\w\s]*?([\w.$\[\]]+)\s+([\w$]+);", line)
            if m:
                fields[m.group(2)] = m.group(1)
        self.cache[key] = (sup, methods, fields, ctors)
        return self.cache[key]

    def find(self, cls, kind, name, params, *, declared=False):
        """True if cls or a supertype in the jar has it; java.* supertypes taken as having what Object has only."""
        seen, todo = set(), [cls]
        while todo:
            c = todo.pop()
            if c in seen or not self.has(c):
                continue
            seen.add(c)
            sup, methods, fields, ctors = self.members(c, declared)
            if kind == "field" and name in fields:
                return fields[name]
            if kind == "method" and name in methods and (params is None or params in methods[name]):
                return True
            if kind == "ctor":
                return params in ctors
            # getDeclared* sees non-public members but never inherits a member.
            if not declared:
                todo += sup
        return None


def expr(e, consts):
    """A Java string expression of literals and known constants, concatenated; None if not."""
    parts, s = [], e.strip()
    for tok in re.split(r"\s*\+\s*", s):
        if re.fullmatch(r'"[^"]*"', tok):
            parts.append(tok[1:-1])
        elif tok in consts:
            parts.append(consts[tok])
        else:
            return None
    return "".join(parts)


def ptype(t, classes):
    t = t.strip()
    m = re.fullmatch(r"([\w.]+)\.class", t)
    if m:
        n = m.group(1)
        return n if n in PRIM or "." in n else JDK.get(n, "?" + n)
    return classes.get(t, "?" + t)


def check_file(path, jar, report):
    src = path.read_text(encoding="utf-8")
    text = re.sub(r"//[^\n]*", "", src)
    consts = dict(re.findall(r'\b(\w+)\s*=\s*"([^"]*)"', text))
    classes, objects, fail, ok, skipped = {}, {}, [], 0, []
    fn = r'Class\.forName\(\s*((?:"[^"]*"|\w+)(?:\s*\+\s*(?:"[^"]*"|\w+))*)'
    # class variables and every forName
    for m in re.finditer(r"(?:(\w+)\s*=\s*)?" + fn, text):
        name = expr(m.group(2), consts)
        if name is None:
            skipped.append("Class.forName(" + m.group(2) + ")")
            continue
        if not name.startswith(DH):
            if m.group(1):
                classes[m.group(1)] = "!" + name
            continue
        if jar.has(name):
            ok += 1
        else:
            fail.append("class " + name)
        if m.group(1):
            classes[m.group(1)] = name
    # p = <class>.getField("f").get(null): p's type
    for m in re.finditer(r"(\w+)\s*=\s*(?:" + fn + r"[^)]*\)|(\w+))\.getField\(\"(\w+)\"\)\.get\(null\)", text):
        owner = expr(m.group(2), consts) if m.group(2) else classes.get(m.group(3))
        if owner and owner.startswith(DH):
            t = jar.find(owner, "field", m.group(4), None)
            if t:
                objects[m.group(1)] = t
    # lookups on a receiver
    look = r"((?:" + fn + r"[^)]*\))|\w+(?:\.getClass\(\))?)\.(getMethod|getField|getConstructor|getDeclaredMethod|getDeclaredField)\(([^;]*?)\)(?=[.;,)\s])"
    for m in re.finditer(look, text):
        recv, call, args = m.group(1), m.group(3), m.group(4)
        if recv.startswith("Class.forName"):
            owner = expr(re.match(fn, recv).group(1), consts)
        elif recv.endswith(".getClass()"):
            # (an object: only one whose declared type we know, a DH field's; its run-time class has at least that type's members)
            owner = objects.get(recv[:-len(".getClass()")])
        else:
            owner = classes.get(recv)
        alist = [a for a in re.split(r",(?![^(]*\))", args) if a.strip()]
        lit = re.fullmatch(r'\s*"(\w+)"\s*', alist[0]) if alist and call != "getConstructor" else None
        what = call + "(" + args.strip()[:60] + ")"
        if owner is None:
            if (recv.endswith(".getClass()") or recv in ("c", "type", "util")) and "distanthorizons" in text:
                skipped.append(recv + "." + what)
            continue
        if owner.startswith("!") or not owner.startswith(DH):
            continue
        if call != "getConstructor" and not lit:
            skipped.append(recv + "." + what + " (name not a literal)")
            continue
        if call in ("getField", "getDeclaredField"):
            found = jar.find(owner, "field", lit.group(1), None, declared=call == "getDeclaredField")
        else:
            ps = [ptype(a, classes) for a in (alist[1:] if lit else alist)]
            if any(p.startswith("?") or p.startswith("!") for p in ps):
                found = jar.find(owner, "method", lit.group(1), None, declared=call == "getDeclaredMethod") if lit else None
                skipped.append(owner + "." + (lit.group(1) if lit else "<init>") + " parameter types not resolved: " + ", ".join(ps)) if not found else None
            else:
                found = jar.find(owner, "ctor", None, ps) if call == "getConstructor" else jar.find(owner, "method", lit.group(1), ps, declared=call == "getDeclaredMethod")
        if found:
            ok += 1
        else:
            fail.append(owner + "." + (lit.group(1) if lit else "<init>") + ("" if call.endswith("Field") else "(" + ", ".join(ptype(a, classes) for a in (alist[1:] if lit else alist)) + ")"))
    # DhSettings: "Group.field" keys on Config$Group
    if "core.config.Config$" in text:
        # (the entries' methods: those named on an entry of run-time class, and those passed to call(key, "m"))
        entry_methods = set(re.findall(r'\b(?:c|entry\.getClass\(\))\.getMethod\("(\w+)"', text)) | set(re.findall(r'call\(\w+,\s*"(\w+)"\)', text))
        for key in re.findall(r'"((?:[A-Z]\w*[.$])+[a-z]\w*)"', text):
            group, field = key.rsplit(".", 1)
            cls = DH + "core.config.Config$" + group.replace(".", "$")
            t = jar.find(cls, "field", field, None)
            if not t:
                fail.append("config " + key + " (" + cls + "." + field + ")")
                continue
            ok += 1
            for em in sorted(entry_methods):
                if jar.find(t, "method", em, []):
                    ok += 1
                else:
                    fail.append("config entry " + t + "." + em + "() (for " + key + ")")
        skipped = [x for x in skipped if not re.search(r'(?:^c|entry\.getClass\(\))\.getMethod\("\w+"\)$', x)]
    report.append((path.relative_to(ROOT), ok, fail, skipped))
    return not fail


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--jar")
    ap.add_argument("--fetch", action="store_true")
    ap.add_argument("--auto", action="store_true", help="the jar from DH_JAR, the --fetch cache or bench/pack-jars; exit 2 if none")
    a = ap.parse_args()
    jar = a.jar
    if a.auto and not jar:
        import glob, os
        cands = [os.environ.get("DH_JAR", ""), str(CACHE)] + glob.glob(str(ROOT / "bench/pack-jars/*istant*orizons*.jar")) + glob.glob(str(ROOT.parent / "bench/pack-jars/*istant*orizons*.jar"))
        jar = next((c for c in cands if c and pathlib.Path(c).exists()), None)
    if a.fetch and not jar:
        jar = CACHE
        if not jar.exists():
            jar.parent.mkdir(parents=True, exist_ok=True)
            urllib.request.urlretrieve(URL, jar)
    if not jar or not pathlib.Path(jar).exists():
        print("no DH jar: --jar <path> or --fetch"); sys.exit(2)
    sha = hashlib.sha256(pathlib.Path(jar).read_bytes()).hexdigest()
    print("DH jar", jar, "sha256", sha[:16], "(the bench's 2.4.5-b)" if sha == SHA else "(NOT the bench's 2.4.5-b " + SHA[:16] + ")")
    j = Jar(jar)
    files = sorted(p for p in (ROOT / "src/main/java").rglob("*.java") if "com.seibel.distanthorizons" in p.read_text(encoding="utf-8"))
    report, good = [], True
    for f in files:
        good &= check_file(f, j, report)
    for path, ok, fail, skipped in report:
        print(f"{path}: {ok} resolved" + ("" if not fail else ", MISSING: " + "; ".join(fail)))
        for s in skipped:
            print("    not checked:", s)
    print("DH reflection: " + ("PASS" if good else "FAIL"))
    sys.exit(0 if good else 1)


if __name__ == "__main__":
    main()
