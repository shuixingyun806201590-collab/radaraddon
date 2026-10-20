"""AI ship damage (10-20): weapons take a fixed share of the TAOV HP bar (mixin reports initialMass - deadline),
block loss still lowers VS mass on top; ship-domain armour toughness scaled so hulls tear open.
Source contracts. Run: python tools/ai/test_ai_ship_damage.py
"""
from pathlib import Path
import sys

J = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


rd = lambda rel: (J / rel).read_text(encoding="utf-8")
acm = rd("munitions/AiCombatMass.java")
mix = rd("mixin/taov/MixinAIManagerCombatMass.java")
wds = rd("destruction/WeaponDestructionService.java")
dm = rd("destruction/DestructionMath.java")

check("double unit = span != null ? span : base;" in acm and "prev + unit * fraction" in acm, "hit = fraction of the TAOV bar when known")
check("span != null ? unit * SPAN_CAP : base * CAP" in acm and "SPAN_CAP = 1.05" in acm, "bar debit may cross the sink line")
check("applyFraction(shipId, vsMass, SPAN_CAP" in acm, "sinkNow still sinks")
check("HP_SPAN.remove(shipId);" in acm and "HP_SPAN.clear();" in acm, "span forgotten with the ship / on stop")
check("return Math.max(1.0, vsMass - d.debit());" in acm, "block loss (lower VS mass) still counts on top of the debit")
for p, f in (("28.0F) return 0.50", "28+"), ("20.0F) return 0.40", "anti-ship"), ("15.0F) return 0.34", "heavy"), ("10.0F) return 0.22", "AGM"), ("6.0F) return 0.20", "medium bomb")):
    check(p in acm, f"fraction table: {f}")
check('mass.getMethod("noteHpSpan", long.class, double.class)' in mix and "initial - this.massDeadline() * initial" in mix, "mixin reports the bar span (reflection, no hard ref)")
check(mix.index("radar$noteSpan();") < mix.index("private void radar$noteSpan()"), "span refreshed from tickAI")
check("if(domain.shipId!=0)toughness*=DestructionMath.HULL_TOUGHNESS_SCALE;" in wds, "ship cells only")
check(wds.index("toughness*=DestructionMath.HULL_TOUGHNESS_SCALE") < wds.index("hardness=DestructionMath.blastHardness(hardness,toughness);"), "scaled before attenuation / break line")
check("HULL_TOUGHNESS_SCALE=.2;" in dm, "hull scale 0.2")

print(f"{'PASS' if FAIL == 0 else 'FAIL'} ai_ship_damage {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
