#!/usr/bin/env python3
"""Summarise a Radar Probe file (radar/probe-*.jsonl, tools/probe/radarprobe).

  python tools/ai/probe_summary.py radar/probe-20261103-101500.jsonl [--type substring] [--show N]

Prints: session, verdict counts per round type, cancelled impacts / explosion starts (who cancelled: a_listener /
before_highest), rounds that ended SILENT_END / IMPACTS_IGNORED / START_CANCELLED / TERMINAL_NO_START with their
last facts, TAOV HP before/after per ship (hits that took nothing), and Early Warning's own diagnostic lines grouped.
"""
import collections
import json
import sys


def load(path):
    out = []
    with open(path, encoding="utf-8", errors="replace") as f:
        for n, line in enumerate(f, 1):
            line = line.strip()
            if not line:
                continue
            try:
                out.append(json.loads(line))
            except ValueError:
                out.append({"ev": "bad_line", "line": n})
    return out


def summary(events, type_filter=None, show=8):
    lines = []
    sess = [e for e in events if e.get("ev") == "session"]
    for s in sess:
        lines.append(f"session: EW {s.get('earlyWarning')} vs={s.get('vs')} taov={s.get('taov')} cbc={s.get('cbc')} | {s.get('config')}")
    ends = [e for e in events if e.get("ev") == "end" and (not type_filter or type_filter in e.get("type", ""))]
    by = collections.defaultdict(collections.Counter)
    for e in ends:
        by[e.get("type", "?")][e.get("verdict", "?")] += 1
    lines.append(f"rounds ended: {len(ends)}")
    for t, c in sorted(by.items(), key=lambda kv: -sum(kv[1].values())):
        lines.append(f"  {t}: " + ", ".join(f"{v}={n}" for v, n in c.most_common()))
    imp = [e for e in events if e.get("ev") == "impact" and e.get("cancelled")]
    if imp:
        c = collections.Counter((e.get("type"), e.get("hit"), e.get("cancelledBy")) for e in imp)
        lines.append(f"cancelled impacts: {len(imp)}")
        for (t, h, b), n in c.most_common(10):
            lines.append(f"  {t} hit={h} by={b}: {n}")
    st = [e for e in events if e.get("ev") == "explosion_start"]
    stc = [e for e in st if e.get("cancelled")]
    lines.append(f"explosion starts: {len(st)}, cancelled {len(stc)}")
    for (x, b), n in collections.Counter((e.get("exploder"), e.get("cancelledBy")) for e in stc).most_common(10):
        lines.append(f"  cancelled {x} by={b}: {n}")
    bad = [e for e in ends if e.get("verdict") in ("SILENT_END", "IMPACTS_IGNORED", "START_CANCELLED", "TERMINAL_NO_START", "IMPACT_NO_BURST", "BURST_NO_EFFECT_SEEN")]
    if bad:
        lines.append(f"rounds without an effect: {len(bad)} (first {show})")
        for e in bad[:show]:
            lines.append(f"  #{e.get('id')} {e.get('type')} {e.get('verdict')} reason={e.get('reason')} age={e.get('age')} flown={e.get('flown')} "
                         f"impacts={e.get('impacts')}/{e.get('impactsCancelled')} starts={e.get('starts')}/{e.get('startsCancelled')} "
                         f"last={e.get('lastImpact')} ships={e.get('ships')} nbt={json.dumps(e.get('nbt'), ensure_ascii=False)[:200]}")
    hp = [e for e in events if e.get("ev") == "taov_hp"]
    if hp:
        def num(v):
            return v if isinstance(v, (int, float)) and abs(v) < 1e9 else None   # 1.1.4 wrote Long.MIN_VALUE/1e6 for "unknown"
        nochange = [e for e in hp if num(e.get("before")) is not None and num(e.get("after")) is not None and abs(e["before"] - e["after"]) < 1e-4]
        nobar = sum(1 for e in hp if num(e.get("before")) is None or num(e.get("after")) is None)
        lines.append(f"TAOV HP samples: {len(hp)}, unchanged after hit {len(nochange)}, bar unreadable {nobar}")
        for e in nochange[:show]:
            lines.append(f"  ship {e.get('ship')} hp {e.get('before')} -> {e.get('after')} taovAi={e.get('taovAi')}")
        led = [e for e in hp if num(e.get("ewDebitAfter")) is not None]
        if led:
            booked = [e for e in led if (num(e.get("ewDebitBefore")) or 0.0) < e["ewDebitAfter"] - 1e-6]
            lines.append(f"  Early Warning ledger: {len(booked)}/{len(led)} hits booked damage")
            for sid in sorted({e.get("ship") for e in led}):
                last = [e for e in led if e.get("ship") == sid][-1]
                span = num(last.get("ewSpan"))
                frac = f"{last['ewDebitAfter'] / span:.1%} of bar" if span else "span not reported"
                lines.append(f"  ship {sid}: booked {last['ewDebitAfter']:.1f} ({frac}), TAOV bar {last.get('after')}")
    logs = [e for e in events if e.get("ev") == "log"]
    if logs:
        def key(m):
            m = m or ""
            for k in ("reason=", "verdict", "-> "):
                if k in m:
                    i = m.find(k)
                    return m[:60] + " … " + m[i:i + 40]
            return m[:80]
        c = collections.Counter(key(e.get("msg")) for e in logs)
        lines.append(f"Early Warning diagnostic lines: {len(logs)}")
        for k, n in c.most_common(12):
            lines.append(f"  {n:4d}  {k}")
    diag = [e for e in events if e.get("ev") == "taov_hp_diag"]
    for e in diag:
        lines.append(f"TAOV HP read problem: {e.get('why')}")
    fw = [e for e in events if e.get("ev") == "fuze_watch"]
    if fw:
        lines.append(f"fuze watch (1.1.3): {len(fw)} rounds came within the watch radius of their target ship")
        for (t, f), n in sorted(collections.Counter((e.get("type"), e.get("fuze")) for e in fw).items()):
            lines.append(f"  {t}: {f}={n}")
        odd = [e for e in fw if e.get("fuze") in ("PASS_NO_BURST", "BURST_AFTER_PASS", "BURST_FAR")]
        for e in odd[:show]:
            lines.append(f"  #{e.get('id')} {e.get('type')} {e.get('fuze')} target={e.get('target')} closest box {e.get('minBoxSwept')} "
                         f"hull {e.get('minHull')} at age {e.get('minAge')}; burst age {e.get('burstAge')} box {e.get('burstBox')} "
                         f"hull {e.get('burstHull')}; starts={e.get('starts')}/{e.get('startsCancelled')}")
    if fw:
        ir = [e for e in fw if e.get("seekerKeys") is not None]
        if ir:
            decoyed = [e for e in ir if (e.get("decoyTicks") or 0) > 0]
            off_cue = [e for e in ir if e.get("cueShip") and e.get("target") != e.get("cueShip")]
            lines.append(f"  IR seeker (1.1.6): {len(decoyed)}/{len(ir)} chased a flare/sun at some point, {len(off_cue)} chased a ship other than the launch cue")
    aw = [e for e in events if e.get("ev") == "aim_watch"]
    if aw:
        lines.append(f"aim watch (1.1.6): {len(aw)} rounds with a target")
        for (t, a2), n in sorted(collections.Counter((e.get("type"), e.get("aim")) for e in aw).items()):
            lines.append(f"  {t}: {a2}={n}")
        for e in [x for x in aw if x.get("aim") in ("TARGET_POINT_RESET", "TARGET_LOST", "NEVER_CLOSED", "MISSED")][:show]:
            lines.append(f"  #{e.get('id')} {e.get('type')} {e.get('aim')} targets={e.get('targets')} launch {e.get('launchDist')} -> min {e.get('minDist')} "
                         f"@{e.get('minAge')} end {e.get('endDist')} @{e.get('endAge')} lost@{e.get('lostAge')} guidedOff@{e.get('guidedOffAge')} "
                         f"reset@{e.get('pointResetAge')} {e.get('resetPoint') or ''} flown {e.get('flown')}")
    cs = [e for e in events if e.get("ev") == "campaign_shot"]
    if cs:
        lines.append(f"campaign logical shots (1.1.7): {len(cs)}")
        for (t, r2), n in sorted(collections.Counter((e.get("type"), e.get("result")) for e in cs).items()):
            lines.append(f"  {t}: {r2}={n}")
        for e in [x for x in cs if x.get("result") not in ("HIT", "NEAR")][:show]:
            lines.append(f"  {e.get('type')} {e.get('result')} target={e.get('target')} {e.get('unitKind')} start {e.get('startDist')} -> min {e.get('minDist')} "
                         f"@{e.get('minAge')} end {e.get('endDist')} @{e.get('endAge')} hp {e.get('hpFirst')}->{e.get('hpLast')} blind {e.get('blindMax')} missed@{e.get('missedAge')}")
    cw = [e for e in events if e.get("ev") == "campaign_watch_off"]
    for e in cw:
        lines.append(f"campaign shot watch OFF: {e.get('why')}")
    hi = [e for e in events if e.get("ev") == "hotfix_ir_blind"]
    if hi:
        lines.append(f"HF-2 hotfix self-destructed {len(hi)} IR SAMs with no lock (hadLock {sum(1 for e in hi if e.get('hadLock'))})")
    hf = [e for e in events if e.get("ev") == "hotfix_blast_point"]
    if hf:
        lines.append(f"HF-1 hotfix kept {len(hf)} world blast points (would have been sent ~2.7e7 away); ships "
                     + ", ".join(sorted({str(e.get('ship')) for e in hf})))
    marks = [e for e in events if e.get("ev") == "mark"]
    for m in marks:
        lines.append(f"mark: {m.get('text')} @ {m.get('pos')}")
    return "\n".join(lines)


def main():
    if len(sys.argv) < 2:
        print(__doc__)
        return 2
    t = sys.argv[sys.argv.index("--type") + 1] if "--type" in sys.argv else None
    show = int(sys.argv[sys.argv.index("--show") + 1]) if "--show" in sys.argv else 8
    print(summary(load(sys.argv[1]), t, show))
    return 0


if __name__ == "__main__":
    sys.exit(main())
