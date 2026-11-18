#!/usr/bin/env python3
"""CTAB-1 offline tests: compiles the production pure classes ctab/CreativeSubTab + ctab/CreativeSubTabRules with javac
and runs a Java harness against them (card section 4, items 1-6).

  python tools/ai/test_ctab1.py            # tests + per-category count table
  python tools/ai/test_ctab1.py --mutate   # tests + mutations (each must make a test fail)
  python tools/ai/test_ctab1.py --old      # regression: no classification at all (everything OTHER) -> must fail

Item list: docs/ai/evidence/ctab1/registry-items.txt (registry dump, one radaraddon item path per line, written by the
client command `/radar_ctab dump`) is the reference when present; otherwise the item model file names are used and the
output says so. The difference between the two lists is printed, never judged.

Prints RESULT pass=N fail=M (and MUTATIONS killed=K/N).
"""
import os
import json
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
PKG = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon/ctab")
SOURCES = ["CreativeSubTab.java", "CreativeSubTabRules.java"]
REGISTRY = os.path.join(ROOT, "docs/ai/evidence/ctab1/registry-items.txt")
MODELS = os.path.join(ROOT, "src/main/resources/assets/radaraddon/models/item")
DECO_SRC = os.path.join(ROOT, "src/main/java/com/yourname/radaraddon/bread/deco/BreadDecoBlocks.java")

# (path, expected) hand-written: every category at least twice, conflicts, short-word counterexamples.
CASES = [
    ("search_radar", "SENSORS"), ("tactical_radio", "SENSORS"), ("ew_pod", "SENSORS"), ("tracking_radar", "SENSORS"),
    ("console_part_knob", "SENSORS"), ("ai_esm", "SENSORS"),
    ("aim54c", "MISSILES"), ("kh31p", "MISSILES"), ("fab3000_umpk", "MISSILES"), ("s400_48n6", "MISSILES"),
    ("antitankmine", "MISSILES"), ("mortarammo", "MISSILES"), ("cannon_missile", "MISSILES"),
    ("medium_missile_rack", "LAUNCHERS"), ("kh31p_rack", "LAUNCHERS"), ("mk41_essm_cell", "LAUNCHERS"),
    ("smokelaunchersanxing", "LAUNCHERS"), ("mine_rail_rear", "LAUNCHERS"), ("rocketpod", "LAUNCHERS"),
    ("cannonscope_1", "GUNS"), ("naval_cannon_barrel", "GUNS"), ("mortar", "GUNS"), ("light_lance_muzzle", "GUNS"),
    ("heli_rotor", "VEHICLES"), ("track_heavy_vvss", "VEHICLES"), ("emals_track", "VEHICLES"),
    ("landing_gear_pod", "VEHICLES"), ("crane_hook", "VEHICLES"),
    ("ship_recycle_bin", "SHIPYARD"), ("company_hall", "SHIPYARD"), ("ammo_magazine", "SHIPYARD"),
    ("nerawhite", "ARMOR"), ("neralightgreen", "ARMOR"), ("compositearmourgreen", "ARMOR"), ("second_aps_1rounds", "ARMOR"),
    ("light_era_1", "ARMOR"), ("torpedo_net", "ARMOR"), ("sandbag_1", "ARMOR"),
    ("medicalkits", "INFANTRY"), ("portableantitankrocketlauncher", "INFANTRY"), ("antimangrenade_3", "INFANTRY"),
    ("scorchedland", "DECOR"), ("lightbeltred_4", "DECOR"), ("pla_sign_2", "DECOR"), ("redstar", "DECOR"),
    ("bulletshelldeco", "DECOR"), ("white_7", "DECOR"),
    # short words only as whole tokens / prefixes / suffixes
    ("fabric_x", "OTHER"), ("minecart_x", "OTHER"), ("khaki_x", "OTHER"), ("cellar_x", "OTHER"),
    ("esmerald_x", "OTHER"), ("starboard_x", "OTHER"), ("lighthouse_x", "OTHER"), ("old_white_9", "OTHER"),
    ("zz_new_widget", "OTHER"),
]

HARNESS = r'''
import com.yourname.radaraddon.ctab.*;
import java.nio.file.*;
import java.util.*;
public class CtabTest {
    static int pass, fail;
    static void check(String name, boolean ok, String detail) {
        if (ok) pass++; else fail++;
        System.out.println((ok ? "PASS " : "FAIL ") + name + (detail.isEmpty() ? "" : "  " + detail));
    }
    /** Item 1: everything classified, OTHER only via whitelist. */
    static Set<String> DECO = new HashSet<>();
    static CreativeSubTab cls(String id) { return CreativeSubTabRules.classify(id, DECO.contains(id)); }
    static List<String> uncovered(List<String> ids) {
        List<String> bad = new ArrayList<>();
        for (String id : ids) {
            CreativeSubTab t = cls(id);
            if (t == CreativeSubTab.ALL || (t == CreativeSubTab.OTHER && !CreativeSubTabRules.OTHER_ALLOWED.contains(id))) bad.add(id + "=" + t);
        }
        return bad;
    }
    public static void main(String[] a) throws Exception {
        List<String> ids = Files.readAllLines(Path.of(a[0]));
        ids.removeIf(String::isBlank);
        DECO.addAll(Files.readAllLines(Path.of(a[2])));
        DECO.removeIf(String::isBlank);
        // M6: every former bread_deco block is DECOR.
        List<String> decoWrong = new ArrayList<>();
        for (String d : DECO) if (cls(d) != CreativeSubTab.DECOR) decoWrong.add(d + "=" + cls(d));
        check("ctab_deco_all_decor", !DECO.isEmpty() && decoWrong.isEmpty(), DECO.size() + " deco, wrong " + decoWrong);
        List<String> bad = uncovered(ids);
        check("ctab_full_coverage", bad.isEmpty(), bad.size() + " unclassified " + (bad.size() > 20 ? bad.subList(0, 20) : bad));
        // Item 2: a new item falls into OTHER and the coverage test catches it.
        List<String> withNew = new ArrayList<>(ids); withNew.add("zz_new_widget");
        check("ctab_new_item_other", CreativeSubTabRules.classify("zz_new_widget") == CreativeSubTab.OTHER, "");
        check("ctab_new_item_caught", uncovered(withNew).contains("zz_new_widget=OTHER"), "");
        // Item 3: hand-written cases.
        String[] cases = a[1].split(";");
        for (String c : cases) {
            String[] kv = c.split("=");
            CreativeSubTab got = CreativeSubTabRules.classify(kv[0]);
            check("case " + kv[0], got.name().equals(kv[1]), "want " + kv[1] + " got " + got);
        }
        // Item 6: count table, OTHER share.
        Map<CreativeSubTab, Integer> n = new EnumMap<>(CreativeSubTab.class);
        for (String id : ids) n.merge(cls(id), 1, Integer::sum);
        StringBuilder sb = new StringBuilder();
        for (CreativeSubTab t : CreativeSubTab.values()) if (t != CreativeSubTab.ALL) sb.append(t).append('=').append(n.getOrDefault(t, 0)).append(' ');
        System.out.println("COUNTS total=" + ids.size() + " " + sb.toString().trim());
        // Sections (documents inside a folder): every item of a category with sections lands in one of them.
        Map<String, Integer> sec = new TreeMap<>();
        List<String> badSec = new ArrayList<>();
        for (String id : ids) {
            CreativeSubTab t = cls(id);
            String k = CreativeSubTabRules.section(t, id);
            List<String> all = CreativeSubTabRules.sections(t);
            if (all.isEmpty() ? k != null : (k == null || !all.contains(k))) badSec.add(id + "=" + t + "/" + k);
            if (k != null) sec.merge(t + "/" + k, 1, Integer::sum);
        }
        check("ctab_sections_cover", badSec.isEmpty(), badSec.size() + " " + (badSec.size() > 10 ? badSec.subList(0, 10) : badSec));
        List<String> empty = new ArrayList<>();
        for (CreativeSubTab t : CreativeSubTab.values())
            for (String k : CreativeSubTabRules.sections(t))
                if (!k.equals(CreativeSubTabRules.MISC) && !sec.containsKey(t + "/" + k)) empty.add(t + "/" + k);
        check("ctab_sections_nonempty", empty.isEmpty(), empty.toString());
        System.out.println("SECTIONS " + sec);
        for (CreativeSubTab t : CreativeSubTab.values())
            for (String k : CreativeSubTabRules.sections(t)) System.out.println("LANGKEY " + CreativeSubTabRules.sectionLangKey(t, k));
        int other = n.getOrDefault(CreativeSubTab.OTHER, 0);
        check("ctab_other_share", other * 50 <= ids.size(), "OTHER " + other + "/" + ids.size());
        System.out.println("RESULT pass=" + pass + " fail=" + fail);
    }
}
'''

# Each mutation: (name, file, regex, replacement). Every one must make at least one test fail.
MUTATIONS = [
    ("drop ARMOR rule", "CreativeSubTabRules.java", r'\t\trule\(CreativeSubTab\.ARMOR, "armour".*?\);\n', ""),
    ("MISSILES before LAUNCHERS", "CreativeSubTabRules.java",
     r'(\t\t// Prefixes: \^word[^\n]*\n)', r'\1\t\trule(CreativeSubTab.MISSILES, "missile", "rocket", "#mine");\n'),
    ("whitelist lets everything through", "CreativeSubTabRules.java",
     r'return CreativeSubTab\.OTHER;', 'return CreativeSubTab.ALL;'),
    ("short words as substrings", "CreativeSubTabRules.java",
     r'(private static void rule\(CreativeSubTab tab, String\.\.\. words\) \{.*?)if \(w\.startsWith\("#"\)\) whole\.add\(w\.substring\(1\)\);\n\t\t\telse sub\.add\(w\);',
     r'\1sub.add(w.replace("#", ""));'),
    ("prefix as substring", "CreativeSubTabRules.java",
     r"c == '\^' \? path\.startsWith\(s\.substring\(1\)\)", "c == '^' ? path.contains(s.substring(1))"),
    ("no split at digits", "CreativeSubTabRules.java", r' \|\| \(kind != -1 && k != kind\)', ''),
    ("no explicit table", "CreativeSubTabRules.java", r'CreativeSubTab hit = EXPLICIT\.get\(p\);', 'CreativeSubTab hit = null;'),
    ("no deco branch", "CreativeSubTabRules.java", r'if \(deco\) \{\n\t\t\treturn CreativeSubTab\.DECOR;\n\t\t\}', ''),
    ("sections: bomb before missile lost", "CreativeSubTabRules.java", r'\t\tsection\(CreativeSubTab\.MISSILES, "bomb"[^\n]*\n', ''),
    ("priority words dropped", "CreativeSubTabRules.java", r'\t\trule\(CreativeSubTab\.VEHICLES, "\^track_"\);\n', ''),
]

# Code review r1 M1: the coverage test calls classify(path, deco), so the regression stubs out that one.
OLD = ("everything OTHER", "CreativeSubTabRules.java",
       r'(public static CreativeSubTab classify\(String path, boolean deco\) \{)', r'\1 if (true) return CreativeSubTab.OTHER;')
OLD_MUST_FAIL = ("ctab_full_coverage", "ctab_other_share")


def deco_ids():
    """IDs registered by BreadDecoBlocks.boot(): lines like  h("frontlightlvse", ...)."""
    src = open(DECO_SRC, encoding="utf-8").read()
    body = src[src.index("private static void boot()"):]
    return sorted(set(re.findall(r'^\s+[a-z]+\("([a-z0-9_]+)"', body, flags=re.M)))


def item_list(tmp):
    models = sorted(f[:-5] for f in os.listdir(MODELS) if f.endswith(".json"))
    if os.path.exists(REGISTRY):
        reg = [l.strip() for l in open(REGISTRY, encoding="utf-8") if l.strip()]
        print("ITEMS registry dump %d (models %d)" % (len(reg), len(models)))
        only_reg, only_models = sorted(set(reg) - set(models)), sorted(set(models) - set(reg))
        print("DIFF registry-only %d %s" % (len(only_reg), only_reg[:15]))
        print("DIFF models-only %d %s" % (len(only_models), only_models[:15]))
        ids = reg
    else:
        print("ITEMS item models %d (no registry dump at %s yet)" % (len(models), os.path.relpath(REGISTRY, ROOT)))
        ids = models
    path = os.path.join(tmp, "ids.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(ids) + "\n")
    return path


def run(mutation=None, quiet=False):
    tmp = tempfile.mkdtemp(prefix="ctab1_")
    try:
        src = os.path.join(tmp, "src/com/yourname/radaraddon/ctab")
        os.makedirs(src)
        for name in SOURCES:
            text = open(os.path.join(PKG, name), encoding="utf-8").read()
            if mutation and mutation[1] == name:
                new, k = re.subn(mutation[2], mutation[3], text, count=1, flags=re.S)
                if k != 1:
                    raise SystemExit("mutation did not apply: " + mutation[0])
                text = new
            open(os.path.join(src, name), "w", encoding="utf-8").write(text)
        open(os.path.join(tmp, "src/CtabTest.java"), "w").write(HARNESS)
        out = os.path.join(tmp, "out")
        env = dict(os.environ, JAVA_TOOL_OPTIONS="", _JAVA_OPTIONS="")
        files = [os.path.join(src, n) for n in SOURCES] + [os.path.join(tmp, "src/CtabTest.java")]
        c = subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", out] + files, capture_output=True, text=True, env=env)
        if c.returncode != 0:
            if not quiet:
                print(c.stderr)
            return None
        ids = item_list(tmp) if not quiet else item_list_quiet(tmp)
        cases = ";".join("%s=%s" % kv for kv in CASES)
        deco = os.path.join(tmp, "deco.txt")
        with open(deco, "w", encoding="utf-8") as f:
            f.write("\n".join(deco_ids()) + "\n")
        r = subprocess.run(["java", "-cp", out, "CtabTest", ids, cases, deco], capture_output=True, text=True, env=env)
        lines = r.stdout.splitlines()
        # every section label exists in both language files
        keys = sorted({l.split()[1] for l in lines if l.startswith("LANGKEY ")})
        for lang in ("zh_cn", "en_us"):

            d = json.load(open(os.path.join(ROOT, "src/main/resources/assets/radaraddon/lang/%s.json" % lang), encoding="utf-8"))
            miss = [k for k in keys if k not in d]
            ok = bool(keys) and not miss
            lines.append(("PASS" if ok else "FAIL") + " ctab_lang_%s  %d keys, missing %s" % (lang, len(keys), miss[:10]))
        lines = [l for l in lines if not l.startswith("LANGKEY ")]
        res = re.search(r"RESULT pass=(\d+) fail=(\d+)", r.stdout)
        p_, f_ = int(res.group(1)), int(res.group(2))
        p_ += sum(1 for l in lines if l.startswith("PASS ctab_lang_"))
        f_ += sum(1 for l in lines if l.startswith("FAIL ctab_lang_"))
        lines = [l for l in lines if not l.startswith("RESULT")] + ["RESULT pass=%d fail=%d" % (p_, f_)]
        if not quiet:
            for line in lines:
                print(line)
        return (p_, f_, lines)
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


def item_list_quiet(tmp):
    stdout = sys.stdout
    sys.stdout = open(os.devnull, "w")
    try:
        return item_list(tmp)
    finally:
        sys.stdout.close()
        sys.stdout = stdout


def main():
    if "--old" in sys.argv:
        print("REGRESSION --old: classification removed, tests must fail")
        res = run(OLD)
        failed = {l.split()[1] for l in (res[2] if res else []) if l.startswith("FAIL ")}
        missing = [t for t in OLD_MUST_FAIL if t not in failed]
        ok = res is not None and not missing
        print("OLD %s" % ("FAILS as expected (%s)" % ", ".join(OLD_MUST_FAIL) if ok else "DID NOT FAIL: %s still pass" % missing))
        sys.exit(0 if ok else 1)
    res = run()
    ok = res is not None and res[1] == 0
    if "--mutate" in sys.argv:
        killed = 0
        for mut in MUTATIONS:
            r = run(mut, quiet=True)
            dead = r is None or r[1] > 0
            killed += dead
            print("MUTANT %-35s %s" % (mut[0], "killed" if dead else "SURVIVED"))
        print("MUTATIONS killed=%d/%d" % (killed, len(MUTATIONS)))
        ok = ok and killed == len(MUTATIONS)
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
