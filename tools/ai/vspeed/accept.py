"""VSPEED-1 section 4: the acceptance table from the container runs (3 runs a cell, mean and each run).

  python3 tools/ai/vspeed/accept.py [results dir, default /home/user/rg/results]

Reads the runs' vspeed.log through realvs/summarize.py.txt (same parsing) and prints, for each row of section 4 that the bench
measures, the 3-run means, every run, the control and PASS / FAIL against the thresholds written in the card. Rows it cannot
judge from numbers alone are printed with their raw values (MANUAL)."""
import importlib.util
import os
import re
import statistics as st
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_loader("summarize", loader=None)
summ = importlib.util.module_from_spec(spec)
exec(open(os.path.join(HERE, "realvs", "summarize.py.txt"), encoding="utf-8").read(), summ.__dict__)

RES = sys.argv[1] if len(sys.argv) > 1 else "/home/user/rg/results"


def legs(tag):
    p = os.path.join(RES, tag, "vspeed.log")
    if not os.path.exists(p):
        return None
    rows = summ.parse(p)
    return {1: summ.summary(rows, 1), 3: summ.summary(rows, 3)}, p


def runs(prefix, n=3):
    out = []
    for i in range(1, n + 1):
        r = legs("%s-%d" % (prefix, i))
        if r:
            out.append(r[0])
    return out


def mean(rs, leg, k):
    xs = [r[leg][k] for r in rs if r.get(leg) and r[leg].get(k) is not None]
    return st.mean(xs) if xs else float("nan")


def each(rs, leg, k, d=1):
    return "/".join(("%." + str(d) + "f") % r[leg][k] if r.get(leg) and r[leg].get(k) is not None else "-" for r in rs)


def overspeed_lines(tag):
    p = os.path.join(RES, tag, "vspeed.log")
    return [l for l in open(p, encoding="utf-8", errors="replace")] if os.path.exists(p) else []


def lane_tickets_max(tag):
    m = 0
    for l in overspeed_lines(tag):
        mm = re.search(r"radaraddon_vs_lane=(\d+)", l)
        if mm:
            m = max(m, int(mm.group(1)))
    return m


def limited_total(tag):
    t = 0.0
    for l in overspeed_lines(tag):
        mm = re.search(r"limited (\d+)% ", l)
        if l.startswith("O ") and mm:
            t += int(mm.group(1))
    return t


def notices(tag):
    m = 0
    for l in overspeed_lines(tag):
        mm = re.search(r"notices (\d+)", l)
        if mm:
            m = max(m, int(mm.group(1)))
    return m


def max_decel(tag):
    m = 0.0
    for l in overspeed_lines(tag):
        mm = re.search(r"decel max ([\d.]+)", l)
        if mm:
            m = max(m, float(mm.group(1)))
    return m


def fast_switches(tag):
    p = os.path.join(RES, tag, "latest.log")
    if not os.path.exists(p):
        return -1
    return sum(1 for l in open(p, encoding="utf-8", errors="replace") if "[Overspeed]" in l and ("is fast and crewed" in l or "no longer" in l))


def verdict(ok):
    return "PASS" if ok else "FAIL"


def block(title, on, off, checks):
    print("\n== " + title)
    for leg, name in ((1, "OUT"), (3, "BACK")):
        if not on or not on[0].get(leg):
            continue
        print("  %s: vEff %.1f (%s) | walls %.1f (%s) | TPS %.1f min %.1f | MSPT %.1f p95 %.1f | steps %.1f min %.0f gap %.0f | vdFull %.0f"
              % (name, mean(on, leg, "vEff"), each(on, leg, "vEff"), mean(on, leg, "drops"), each(on, leg, "drops", 0), mean(on, leg, "tps"),
                 min(r[leg]["tpsMin"] for r in on if r.get(leg)), mean(on, leg, "mspt"), mean(on, leg, "mspt95"), mean(on, leg, "steps"),
                 min(r[leg]["stepsMin"] for r in on if r.get(leg) and r[leg].get("stepsMin") is not None),
                 max(r[leg]["gap"] for r in on if r.get(leg) and r[leg].get("gap") is not None), mean(on, leg, "vdFull")))
        if off and off[0].get(leg):
            print("  %s control: vEff %.1f (%s) | walls %.1f (%s) | TPS %.1f | MSPT %.1f p95 %.1f | vdFull %.0f"
                  % (name, mean(off, leg, "vEff"), each(off, leg, "vEff"), mean(off, leg, "drops"), each(off, leg, "drops", 0), mean(off, leg, "tps"),
                     mean(off, leg, "mspt"), mean(off, leg, "mspt95"), mean(off, leg, "vdFull")))
    for name, ok in checks:
        print("  [%s] %s" % (verdict(ok), name))


def main():
    a250, o250 = runs("acc-250"), runs("off-250")
    if a250:
        c = []
        for leg in (1, 3):
            c.append(("4.1/4.2 walls <= 5 per leg (%s, every run)" % ("OUT" if leg == 1 else "BACK"), all(r[leg]["drops"] <= 5 for r in a250 if r.get(leg))))
            c.append(("TPS mean >= 19.5, min >= 17 (%s)" % ("OUT" if leg == 1 else "BACK"),
                      mean(a250, leg, "tps") >= 19.5 and min(r[leg]["tpsMin"] for r in a250 if r.get(leg)) >= 17))
            c.append(("MSPT mean <= 30, p95 <= 45 (%s)" % ("OUT" if leg == 1 else "BACK"), mean(a250, leg, "mspt") <= 30 and mean(a250, leg, "mspt95") <= 45))
            c.append(("4.3 physics steps mean >= 57, min >= 50, gap <= 150 ms (%s)" % ("OUT" if leg == 1 else "BACK"),
                      mean(a250, leg, "steps") >= 57 and min(r[leg]["stepsMin"] for r in a250 if r.get(leg)) >= 50 and max(r[leg]["gap"] for r in a250 if r.get(leg)) <= 150))
        if o250:
            c.append(("4.1 OUT vEff >= control", mean(a250, 1, "vEff") >= mean(o250, 1, "vEff")))
            c.append(("4.14 vdFull OUT >= 95% of control (raw, different speeds)", mean(a250, 1, "vdFull") >= 0.95 * mean(o250, 1, "vdFull")))
        c.append(("4.2 BACK vEff >= 180 m/s", mean(a250, 3, "vEff") >= 180))
        c.append(("4.10 notices sent", all(notices("acc-250-%d" % i) > 0 for i in range(1, 4))))
        block("ship 250 (4.1-4.3, 4.10, 4.14; control = same driver, overspeed off = 4.19)", a250, o250, c)
        if o250:
            print("  4.19 default off: lane tickets max %s, limited %%-sum %s" % ([lane_tickets_max("off-250-%d" % i) for i in range(1, 4)],
                                                                                [limited_total("off-250-%d" % i) for i in range(1, 4)]))
    for prefix, title, extra in (("acc-400", "ship 400 (4.4)", "back"), ("acc-100", "ship 100 (4.5)", "100"), ("acc-c2me", "C2ME conc 10 ship 250 (4.6)", "c2me")):
        rs = runs(prefix)
        if not rs:
            continue
        c = [("walls <= 5 per leg", all(r[l]["drops"] <= 5 for r in rs for l in (1, 3) if r.get(l))),
             ("TPS min >= 17", min(r[l]["tpsMin"] for r in rs for l in (1, 3) if r.get(l)) >= 17)]
        if extra == "100":
            c.append(("BACK vEff >= 90", mean(rs, 3, "vEff") >= 90))
        if extra == "c2me":
            c.append(("BACK vEff >= 150", mean(rs, 3, "vEff") >= 150))
            c.append(("MSPT mean <= 30, p95 <= 45", all(mean(rs, l, "mspt") <= 30 and mean(rs, l, "mspt95") <= 45 for l in (1, 3))))
        ctl = {"acc-400": "ctl-ship400", "acc-100": "ctl-ship100", "acc-c2me": "ctl-c2me250"}[prefix]
        block(title, rs, runs(ctl), c)
    ax, ox = runs("acc-x2"), runs("off-x2")
    if ax:
        block("3 ships, two of them pilotless (4.7b)", ax, ox,
              [("crewed ship walls <= 5 per leg", all(r[l]["drops"] <= 5 for r in ax for l in (1, 3) if r.get(l))),
               ("TPS min >= 15", min(r[l]["tpsMin"] for r in ax for l in (1, 3) if r.get(l)) >= 15),
               ("MSPT p95 <= 60", all(mean(ax, l, "mspt95") <= 60 for l in (1, 3) if ax[0].get(l)))])
    a45 = runs("acc-45")
    if a45:
        sw = [fast_switches("acc-45-%d" % i) for i in range(1, 4)]
        block("ship 45 (4.13)", a45, runs("off-45", 1),
              [("walls <= 5", all(r[l]["drops"] <= 5 for r in a45 for l in (1, 3) if r.get(l))), ("fast on/off switches <= 2 (%s)" % sw, all(0 <= x <= 2 for x in sw))])
    a30, o30 = runs("acc-30"), runs("off-30")
    if a30:
        lt = [lane_tickets_max("acc-30-%d" % i) for i in range(1, 4)]
        lim = [limited_total("acc-30-%d" % i) for i in range(1, 4)]
        block("ship 30 (4.8)", a30, o30, [("lane tickets 0 (%s)" % lt, all(x == 0 for x in lt)), ("limited steps 0 (%s)" % lim, all(x == 0 for x in lim)),
                                          ("MSPT within 15%% of control", o30 and all(abs(mean(a30, l, "mspt") - mean(o30, l, "mspt")) <= 0.15 * mean(o30, l, "mspt") for l in (1, 3)))])
    for tag, title in (("acc-unmanned", "pilotless (4.15)"), ("acc-ai", "AI hull (4.16)")):
        if legs(tag):
            print("\n== %s: lane tickets max %d, limited %%-sum %.0f -> [%s]" % (title, lane_tickets_max(tag), limited_total(tag),
                                                                             verdict(lane_tickets_max(tag) == 0 and limited_total(tag) == 0)))
    for tag, title in (("acc-circle", "circle 400 m (4.17)"), ("acc-thrust120", "thrust 120 (4.20)"), ("acc-laneonly", "lane only (4.23)"), ("fix3-seated-250", "seated on a VS seat (C2)")):
        r = legs(tag)
        if r:
            d = r[0]
            print("\n== %s: walls OUT %s BACK %s | vEff %s / %s | TPS min %s | max net decel %.1f | limited %%-sum %.0f | notices %d"
                  % (title, d[1]["drops"] if d.get(1) else "-", d[3]["drops"] if d.get(3) else "-", "%.1f" % d[1]["vEff"] if d.get(1) else "-",
                     "%.1f" % d[3]["vEff"] if d.get(3) else "-", min(d[l]["tpsMin"] for l in (1, 3) if d.get(l)), max_decel(tag), limited_total(tag), notices(tag)))
    p = os.path.join(RES, "acc-relog", "vspeed.log")
    if os.path.exists(p):
        txt = open(p, encoding="utf-8", errors="replace").read()
        part = txt.split("second session", 1)[1] if "second session" in txt else ""
        lane = max([int(x) for x in re.findall(r"radaraddon_vs_lane=(\d+)", part)] or [0])
        print("\n== relog (4.18): second session seen %s, lane tickets after %d, 'no fast crewed ship' %s -> [%s]"
              % (bool(part), lane, "no fast crewed ship" in part, verdict(bool(part) and lane == 0 and "no fast crewed ship" in part)))
    for a, b in (("acc-eq30-on", "acc-eq30-off"),):
        ra, rb = legs(a), legs(b)
        if ra and rb:
            print("\n== equal speed (4.14 check, both ~30 m/s, lane active at onSpeed 10): vdFull OUT %.0f vs %.0f (%.0f%%), vEff %.1f vs %.1f"
                  % (ra[0][1]["vdFull"], rb[0][1]["vdFull"], 100 * ra[0][1]["vdFull"] / rb[0][1]["vdFull"], ra[0][1]["vEff"], rb[0][1]["vEff"]))


if __name__ == "__main__":
    main()
