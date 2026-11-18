#!/usr/bin/env python3
"""PA-3 card 3.7 (the paratrooper's jump animation), the pure part: para/ParaJumpPoses - the durations the server reads
(LAND_ROLL_TICKS, GATHER_TICKS) and the client's poses.
  1  the class alone through javac (no Minecraft import); every duration > 0;
  2  each duration equals the card's 3.7 table (and the 30-tick sway, the 3-tick blend);
  3  a harness through javac on the poses:
     - continuity: each pose starts where the one before it in a jump ends (STAND_UP from vanilla's sitting pose ... the
       count into PC-7's canopy pose, the risers into the roll ... GATHER back to standing), within 0.05 rad;
     - no joint, lean or roll moves more than 0.35 rad a tick inside any pose (CLIMB over 200 ticks of age);
     - the follow (the blend): a jump through every pose shown tick by tick, out of the model's walk into HOOK_UP and
       out of standing into CLIMB and back: never more than 0.35 a tick, a small gap closes within BLEND_TICKS, a joint
       handed back to the model is let go;
     - which(): carrier -> off it -> EXIT for EXIT_TICKS -> FREEFALL -> canopy -> the synced LAND_ROLL; pushed out of a
       cabin never on a carrier -> FREEFALL; the door states kept while on the carrier and dropped once out; standing
       up in the seat; LAND_ROLL / GATHER / CLIMB always win;
     - review 8.8 A1: target into one reused buffer = a fresh target, every pose and tick; the shared key poses unchanged;
     - out of the seat onto the carrier the tick STAND_UP comes: drawn from the seat's height straight up (the bench saw a
       pop up and a 0.6 dip); the body drop is on top of the renderer's seat drop, not as well as it;
  4  the shared numbers on the source: the count and the round canopy's grip are client.ParachutePose's, CLIMB is
     ParatrooperModel's ladder pose, the sitting pose vanilla's;
  5  mutants (card 3.7: the inference taken out, a duration 0, the blend taken out; and more), each must fail a check;
  6  the client part on the comment-stripped source: ParatrooperModel only gains the one call, last in setupAnim, and
     ParatrooperRenderer (staleCarrier) none; the new client classes are top-level, Dist.CLIENT, no packet / NBT, used
     only from para/client (a dedicated server never loads them); every ParaJumpAct number maps to the same-named pose;
     the body pose pushes nothing - the frame changed in place, put back by the same trooper's Post (review 8.8 A2);
     body() and the tick's target reuse the track's buffers (A1); in a troop seat he is aboard (sitting down is no EXIT),
     the drop on top of the seat's and taken from where he was drawn; mutants on these too.
Run: python tools/ai/para/test_para_jump_poses.py
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
J = ROOT / "src/main/java/com/yourname/radaraddon"
SRC = J / "para/ParaJumpPoses.java"
CARD = ROOT / "docs/ai/tasks/2026-11-18-para-p3-flow.md"
CHUTE_POSE = J / "client/ParachutePose.java"
TROOPER_MODEL = J / "para/client/ParatrooperModel.java"
NAMES = ["STAND_UP_TICKS", "HOOK_UP_TICKS", "EXIT_TICKS", "LAND_ROLL_TICKS", "GATHER_TICKS", "CANOPY_SWAY_TICKS", "BLEND_TICKS",
         "IN_DOOR_TICKS", "KNEEL_TICKS"]

HARNESS = r'''
import com.yourname.radaraddon.para.ParaJumpPoses;
import static com.yourname.radaraddon.para.ParaJumpPoses.*;
public class PoseHarness {
  static void ok(boolean c, String n) { System.out.println((c ? "ok   " : "FAIL ") + n); }
  static float[] at(int pose, float t) { return target(pose, t, 0F); }
  /** Largest difference over the slots both define (NaN in one but not the other: infinite). */
  static double gap(float[] a, float[] b, int from, int to) {
    double g = 0;
    for (int i = from; i < to; i++) {
      if (i == PIVOT) continue;
      boolean na = Float.isNaN(a[i]), nb = Float.isNaN(b[i]);
      if (na && nb) continue;
      if (na != nb) return Double.POSITIVE_INFINITY;
      g = Math.max(g, Math.abs(a[i] - b[i]));
    }
    return g;
  }
  static float[] standing() { float[] p = blank(); java.util.Arrays.fill(p, 0, PIVOT, 0F); return p; }
  /** A pose's model-left legs (NaN) as the model has them ({@code model}: standing on a carrier stopped at the door). */
  static float[] withLegs(float[] p, float[] model) {
    float[] q = p.clone();
    for (int i = RL_X; i <= LL_Z; i++) if (Float.isNaN(q[i])) q[i] = model[i];
    return q;
  }
  static float[] vanillaSit() {
    float[] p = standing();
    p[RA_X] = p[LA_X] = (float) (-Math.PI / 5.0);
    p[RL_X] = p[LL_X] = -1.4137167F; p[RL_Y] = (float) (Math.PI / 10.0); p[LL_Y] = -p[RL_Y];
    p[RL_Z] = 0.07853982F; p[LL_Z] = -p[RL_Z]; p[DROP] = 0.85F;   // + ParatrooperRenderer.SEATED_DROP
    return p;
  }
  /** client.ParachutePose: the count (round canopy, nothing filled yet) and the grip (full, no bank, no sway). */
  static float[] chuteCount() {
    float[] p = standing();
    p[RA_X] = p[LA_X] = -0.78F; p[RA_Z] = -0.4F; p[LA_Z] = 0.4F; p[RL_X] = p[LL_X] = -0.38F; p[HEAD_X] = 0.45F;
    return p;
  }
  static float[] chuteGrip() {
    float[] p = standing();
    p[RA_X] = p[LA_X] = -2.95F; p[RA_Z] = 0.10F; p[LA_Z] = -0.10F; p[RL_X] = p[LL_X] = 0.04F;
    return p;
  }
  static double maxStep(int pose, int from, int to, boolean byAge) {
    double m = 0;
    float[] prev = byAge ? target(pose, 0, from) : at(pose, from);
    for (int t = from + 1; t <= to; t++) {
      float[] cur = byAge ? target(pose, 0, t) : at(pose, t);
      for (int i = 0; i < N; i++) {
        if (i == PIVOT || Float.isNaN(cur[i]) || Float.isNaN(prev[i])) continue;
        double lim = i == DROP ? MAX_DROP_STEP : 0.35;
        m = Math.max(m, Math.abs(cur[i] - prev[i]) / lim * 0.35);
      }
      prev = cur;
    }
    return m;
  }
  static final int[] ALL = {NONE, STAND_UP, HOOK_UP, IN_DOOR, EXIT, FREEFALL, CANOPY, LAND_ROLL, GATHER, CLIMB};
  /** Every pose at ticks 0..60 (and the age), as fresh targets. */
  static float[][] every() {
    float[][] r = new float[ALL.length * 61][];
    for (int i = 0; i < ALL.length; i++) for (int t = 0; t <= 60; t++) r[i * 61 + t] = target(ALL[i], t, t * 1.3F);
    return r;
  }
  public static void main(String[] a) {
    double e = 0.05;
    // review 8.8 A1: one buffer reused for every pose = a fresh target each time
    float[][] fresh = every();
    float[] buf = new float[N];
    boolean same = true;
    for (int i = 0; i < ALL.length; i++) for (int t = 0; t <= 60; t++) {
      java.util.Arrays.fill(buf, 123.0F);
      same &= target(ALL[i], t, t * 1.3F, buf) == buf && java.util.Arrays.equals(buf, fresh[i * 61 + t]);
    }
    ok(same, "3 the client's buffer: target into one array, every pose and tick = a fresh target");
    // continuity along a jump
    double[] g = {
      gap(at(STAND_UP, 0), vanillaSit(), 0, N),
      gap(at(STAND_UP, STAND_UP_TICKS), standing(), 0, N),
      gap(withLegs(at(HOOK_UP, 0), standing()), standing(), 0, N),
      gap(withLegs(at(HOOK_UP, HOOK_UP_TICKS), standing()), at(IN_DOOR, 0), 0, N),
      gap(at(IN_DOOR, IN_DOOR_TICKS), at(EXIT, 0), 0, N),
      gap(at(EXIT, EXIT_TICKS), at(FREEFALL, 0), 0, N),
      gap(at(FREEFALL, 50), chuteCount(), 0, N),
      gap(at(CANOPY, 0), at(FREEFALL, 0), JOINTS, N),
      gap(at(CANOPY, CANOPY_SWAY_TICKS), standing(), JOINTS, N),
      gap(at(LAND_ROLL, 0), chuteGrip(), 0, N),
      gap(at(LAND_ROLL, LAND_ROLL_TICKS), at(GATHER, 0), 0, N),
      gap(at(GATHER, 0), standing(), 0, N),
      gap(at(GATHER, GATHER_TICKS), standing(), 0, N),
    };
    String[] gn = {"vanilla sitting -> STAND_UP", "STAND_UP -> standing", "standing -> HOOK_UP", "HOOK_UP (legs: the carrier standing at the door) -> IN_DOOR",
      "IN_DOOR -> EXIT", "EXIT -> FREEFALL", "FREEFALL = PC-7's count", "FREEFALL -> CANOPY (body)", "the sway dies out",
      "PC-7's grip -> LAND_ROLL", "LAND_ROLL -> GATHER", "GATHER starts standing", "GATHER ends standing"};
    double worst = 0; String where = "";
    for (int i = 0; i < g.length; i++) if (g[i] > worst) { worst = g[i]; where = gn[i]; }
    System.out.printf("  continuity: worst %.4f rad (%s)%n", worst, where);
    for (int i = 0; i < g.length; i++) ok(g[i] <= e, "3 continuity " + gn[i] + String.format(" (%.4f)", g[i]));
    // no more than 0.35 a tick inside a pose
    int[][] spans = {{STAND_UP, STAND_UP_TICKS + 3}, {HOOK_UP, HOOK_UP_TICKS + 5}, {IN_DOOR, IN_DOOR_TICKS + 5},
      {EXIT, EXIT_TICKS}, {FREEFALL, 20}, {CANOPY, CANOPY_SWAY_TICKS + 5}, {LAND_ROLL, LAND_ROLL_TICKS}, {GATHER, GATHER_TICKS}};
    String[] sn = {"STAND_UP", "HOOK_UP", "IN_DOOR", "EXIT", "FREEFALL", "CANOPY", "LAND_ROLL", "GATHER"};
    for (int i = 0; i < spans.length; i++) {
      double m = maxStep(spans[i][0], 0, spans[i][1], false);
      ok(m <= 0.35 + 1e-6, "3 a tick inside " + sn[i] + String.format(" <= 0.35 (%.3f)", m));
    }
    double mc = maxStep(CLIMB, 0, 200, true);
    ok(mc <= 0.35 + 1e-6, String.format("3 a tick inside CLIMB <= 0.35 (%.3f)", mc));
    // the follow: a whole jump tick by tick, with the model's own values where a pose leaves a joint to it
    float[] shown = blank();
    float[] model = standing();
    int[][] seq = {{NONE, 12}, {STAND_UP, STAND_UP_TICKS}, {NONE, 20}, {HOOK_UP, 25}, {IN_DOOR, 8}, {EXIT, EXIT_TICKS},
      {FREEFALL, 30}, {CANOPY, 60}, {LAND_ROLL, LAND_ROLL_TICKS}, {GATHER, GATHER_TICKS}, {NONE, 15}, {CLIMB, 30}, {NONE, 20}};
    double worstFollow = 0; int tick = 0; boolean released = false, walkTaken = false;
    float[] prev = shown.clone();
    for (int[] s : seq) {
      for (int t = 0; t < s[1]; t++, tick++) {
        // the model: sitting before STAND_UP, a walk cycle on the carrier, PC-7's canopy pose under the canopy
        if (s[0] == NONE && tick < 12) model = vanillaSit();
        else if (s[0] == CANOPY) model = chuteGrip();
        else if (s[0] == NONE) { model = standing(); float w = 0.7F * (float) Math.cos(tick * 0.6662F * 0.62F) * 1.4F;
          model[RA_X] = w * 0.5F; model[LA_X] = -w * 0.5F; model[RL_X] = -w; model[LL_X] = w; }
        float[] tg = target(s[0], t, tick);
        float[] m = model.clone();
        if (s[0] == CANOPY && t == 0) m = chuteCount();
        step(shown, tg, m);
        for (int i = 0; i < N; i++) {
          if (i == PIVOT || Float.isNaN(shown[i]) || Float.isNaN(prev[i])) continue;
          double lim = i == DROP ? MAX_DROP_STEP : 0.35;
          worstFollow = Math.max(worstFollow, Math.abs(shown[i] - prev[i]) / lim * 0.35);
        }
        if (s[0] == NONE && tick > 140 && Float.isNaN(shown[RA_X])) released = true;
        prev = shown.clone();
      }
    }
    System.out.printf("  follow over a whole jump: worst %.3f rad a tick, %d ticks%n", worstFollow, tick);
    ok(worstFollow <= 0.35 + 1e-6, String.format("3 the follow never moves more than 0.35 a tick (%.3f)", worstFollow));
    ok(released, "3 joints handed back to the model are let go");
    ok(Float.isNaN(shown[DROP]) && Float.isNaN(shown[LEAN]), "3 the body handed back too (NONE leaves it to the renderer)");
    // a small gap closes within BLEND_TICKS
    float[] s2 = at(FREEFALL, 0); float[] tg2 = at(FREEFALL, 0); tg2[RA_X] += 0.9F;
    for (int k = 0; k < BLEND_TICKS; k++) step(s2, tg2, standing());
    ok(Math.abs(s2[RA_X] - tg2[RA_X]) < 1e-5, "3 a gap of BLEND_TICKS * MAX_STEP closes within BLEND_TICKS");
    // a joint taken from the model starts at the model's value
    float[] s3 = blank(); float[] m3 = standing(); m3[RA_X] = -0.5F;
    step(s3, at(HOOK_UP, 0), m3);
    ok(Math.abs(s3[RA_X] - (-0.5F + 0.35F)) < 1e-5, "3 a joint taken from the model starts at its value");
    // user 11-18 ("伞兵在飞机上没有脚步动画"): STAND_UP is kept by the server until HOOK_UP; HOOK_UP while shuffling up
    float[] su = at(STAND_UP, STAND_UP_TICKS + 1), hu = at(HOOK_UP, 40);
    boolean suFree = true, huLegs = true;
    for (int i = 0; i < PIVOT; i++) suFree &= Float.isNaN(su[i]);
    for (int i = RL_X; i <= LL_Z; i++) huLegs &= Float.isNaN(hu[i]);
    ok(suFree, "3 STAND_UP held past STAND_UP_TICKS: every joint and the body back to the model (the carrier's walk)");
    ok(huLegs && !Float.isNaN(hu[RA_X]) && !Float.isNaN(hu[LA_X]) && !Float.isNaN(hu[HEAD_X]),
       "3 HOOK_UP: the arms and head held, the legs the model's (walking up the queue)");
    // which()
    int[] w = new int[12];
    w[0] = which(NONE, true, false, false, 0, -1);              // on the carrier
    w[1] = which(NONE, false, false, false, -0.02, 0);          // first tick off it, not falling yet
    w[2] = which(NONE, false, false, false, -0.5, EXIT_TICKS - 1);
    w[3] = which(NONE, false, false, false, -0.5, EXIT_TICKS);
    w[4] = which(NONE, false, true, false, -0.3, 30);           // the canopy
    w[5] = which(LAND_ROLL, false, false, true, 0, 200);
    w[6] = which(NONE, false, false, false, -0.4, -1);          // pushed out of a cabin, never on a carrier
    w[7] = which(IN_DOOR, true, false, false, 0, -1);           // in the door, on the carrier
    w[8] = which(IN_DOOR, false, false, false, -0.1, 1);        // out: the clear has not come yet
    w[9] = which(STAND_UP, false, false, false, 0, -1);         // still in the seat (riding it, not falling)
    w[10] = which(GATHER, false, false, true, 0, 300);
    w[11] = which(CLIMB, false, false, false, 0.15, -1);
    int[] want = {NONE, EXIT, EXIT, FREEFALL, CANOPY, LAND_ROLL, FREEFALL, IN_DOOR, EXIT, STAND_UP, GATHER, CLIMB};
    String[] wn = {"on the carrier: NONE", "first tick off the carrier: EXIT", "EXIT for EXIT_TICKS", "then FREEFALL",
      "riding the canopy: CANOPY", "landed: the synced LAND_ROLL", "pushed out, never on a carrier: FREEFALL",
      "IN_DOOR on the carrier: kept", "IN_DOOR once out: dropped for EXIT", "STAND_UP in the seat: kept",
      "GATHER: kept", "CLIMB: kept"};
    for (int i = 0; i < want.length; i++) ok(w[i] == want[i], "3 which " + wn[i] + " (" + w[i] + ")");
    // the key poses are built once and shared: none written by all of the above
    ok(java.util.Arrays.deepEquals(every(), fresh), "3 the shared key poses unchanged by use");
    // 11-18 bench probe (STAND_UP's drop peaked at 0.600): out of the seat (the renderer's own drop 0.85) onto the carrier
    // (own 0) the tick STAND_UP comes - drawn from the seat's height and straight up, never a pop or a dip
    final float SEAT = 0.85F;                                // ParatrooperRenderer.SEATED_DROP (= SIT_DROP, check 4)
    float[] st = blank(), sm = standing(), tg = new float[N];
    sm[DROP] = SEAT;
    step(st, target(NONE, 0, 0F, tg), sm, Float.NaN);        // seated, nothing taken
    float last = SEAT, own = SEAT, first = Float.NaN, worstUp = 0F, worstJump = 0F;
    sm[DROP] = 0F;
    for (int t = 0; t <= STAND_UP_TICKS + 10; t++) {
      step(st, target(STAND_UP, t, t, tg), sm, own);
      own = sm[DROP];
      float drawn = own + bodyDrop(st[DROP], own);
      if (t == 0) first = drawn;
      worstUp = Math.max(worstUp, drawn - last);
      worstJump = Math.max(worstJump, Math.abs(drawn - last));
      last = drawn;
    }
    ok(Math.abs(first - SEAT) <= 0.05F && worstUp <= 1e-4F && worstJump <= MAX_DROP_STEP + 1e-4F && last == 0F,
       String.format("3 STAND_UP out of the seat: from the seat's height straight up (first %.3f, worst dip %.3f, worst step %.3f, end %.3f)",
         first, worstUp, worstJump, last));
    // the body pose's drop is on top of the renderer's own (the seat's): drawn in all = the shown drop, or the own one
    ok(SEAT + bodyDrop(0.3F, SEAT) == 0.3F && 0F + bodyDrop(0.3F, 0F) == 0.3F && bodyDrop(Float.NaN, SEAT) == 0F,
       "3 the body drop on top of the seat's: drawn = the shown drop (not the seat's as well)");
  }
}
'''


def compile_run(src):
    jc, jv = shutil.which("javac"), shutil.which("java")
    if not jc or not jv:
        raise SystemExit("javac / java not found")
    with tempfile.TemporaryDirectory(prefix="pa3poses-") as tmp:
        t = Path(tmp)
        pk = t / "src/com/yourname/radaraddon/para"
        pk.mkdir(parents=True)
        (pk / "ParaJumpPoses.java").write_text(src, encoding="utf-8")
        (t / "src/PoseHarness.java").write_text(HARNESS, encoding="utf-8")
        (t / "src/PrintPoses.java").write_text(
            "public class PrintPoses { public static void main(String[] a) throws Exception { for (String n : a) "
            "System.out.println(n + \"=\" + com.yourname.radaraddon.para.ParaJumpPoses.class.getField(n).getInt(null)); } }",
            encoding="utf-8")
        c = subprocess.run([jc, "-d", str(t / "out"), *map(str, (t / "src").rglob("*.java"))], capture_output=True, text=True)
        if c.returncode:
            return None, {}
        r = subprocess.run([jv, "-cp", str(t / "out"), "PrintPoses", *NAMES], capture_output=True, text=True, timeout=60)
        v = {k: int(x) for k, x in (l.split("=") for l in r.stdout.split())} if r.returncode == 0 else None
        h = subprocess.run([jv, "-cp", str(t / "out"), "PoseHarness"], capture_output=True, text=True, timeout=120)
        res = {"3 harness ran": h.returncode == 0}
        for line in h.stdout.splitlines():
            if line.startswith("  "):
                res.setdefault("_print", []).append(line)
            if line.startswith(("ok ", "FAIL ")):
                res[line[5:].split(" (")[0].strip()] = line.startswith("ok")
        return v, res


def card_table(card):
    sec = card[card.find("### 3.7"):card.find("### 3.8")]
    rows = {}
    for line in sec.splitlines():
        m = re.match(r"\|\s*([A-Z_]+)\s*\|[^|]*\|\s*([^|]+?)\s*\|", line)
        if m:
            rows[m.group(1)] = m.group(2)
    sway = re.search(r"最初 (\d+) tick 有开伞冲击晃动", sec)
    blend = re.search(r"推断出的状态之间用 (\d+) tick 混合", sec)
    return rows, sway and int(sway.group(1)), blend and int(blend.group(1))


def num(src, name):
    m = re.search(r"\b" + name + r"\s*=\s*(-?[\d.]+)F?", src)
    return float(m.group(1)) if m else None


def shared(src):
    """4: the numbers shared with ParachutePose (the count, the round grip), ParatrooperModel (the ladder)."""
    chute, model = CHUTE_POSE.read_text(encoding="utf-8"), TROOPER_MODEL.read_text(encoding="utf-8")
    res = {}
    for n in ("COUNT_ARM_X", "COUNT_ARM_IN", "COUNT_LEG_X", "COUNT_HEAD_X"):
        res[f"4 {n} = ParachutePose's"] = num(src, n) is not None and num(src, n) == num(chute, n)
    grip = re.search(r"float up = \(round \? (-?[\d.]+)F", chute), re.search(r"float out = \(round \? ([\d.]+)F", chute)
    res["4 the grip = ParachutePose.arms, round"] = bool(grip[0] and grip[1]) and num(src, "GRIP_ARM_X") == float(grip[0].group(1)) \
        and num(src, "GRIP_ARM_OUT") == float(grip[1].group(1)) and "round ? 0.04F + sway" in chute and num(src, "GRIP_LEG_X") == 0.04
    climb = model[model.find("ACT_CLIMB) {"):]
    nums = {k: re.search(p, climb) for k, p in {
        "rate": r"Mth\.sin\(age \* ([\d.]+)F\)", "arm": r"rightArm\.xRot = (-[\d.]+)F \+ s \* ([\d.]+)F",
        "out": r"rightArm\.zRot = ([\d.]+)F", "leg": r"rightLeg\.xRot = (-[\d.]+)F - s \* ([\d.]+)F", "head": r"head\.xRot = (-[\d.]+)F"}.items()}
    res["4 CLIMB = ParatrooperModel's ladder pose"] = all(nums.values()) \
        and num(src, "CLIMB_RATE") == float(nums["rate"].group(1)) and num(src, "CLIMB_ARM_X") == float(nums["arm"].group(1)) \
        and num(src, "CLIMB_SWING") == float(nums["arm"].group(2)) == float(nums["leg"].group(2)) \
        and num(src, "CLIMB_ARM_OUT") == float(nums["out"].group(1)) and num(src, "CLIMB_LEG_X") == float(nums["leg"].group(1)) \
        and num(src, "CLIMB_HEAD_X") == float(nums["head"].group(1))
    res["4 the sitting pose is vanilla's (PI / 5, 1.4137167, PI / 10, 0.07853982)"] = (
        "SIT_ARM_X = (float) (-Math.PI / 5.0)" in src and "SIT_LEG_X = -1.4137167F" in src
        and "SIT_LEG_Y = (float) (Math.PI / 10.0)" in src and "SIT_LEG_Z = 0.07853982F" in src)
    renderer = (J / "para/client/ParatrooperRenderer.java").read_text(encoding="utf-8")
    seat = re.search(r"SEATED_DROP = ([\d.]+)f", renderer)
    res["4 STAND_UP's drop = ParatrooperRenderer.SEATED_DROP"] = bool(seat) and num(src, "SIT_DROP") == float(seat.group(1))
    return res


def checks(src, card):
    v, h = compile_run(src)
    res = {"1 compiles alone, no Minecraft import": v is not None and "import net.minecraft" not in src and "net.minecraft." not in src}
    if v is None:
        return res
    res["1 every duration > 0 (" + ", ".join(f"{k}={v[k]}" for k in NAMES) + ")"] = all(v[k] > 0 for k in NAMES)
    rows, sway, blend = card_table(card)
    for state in ("STAND_UP", "HOOK_UP", "EXIT", "LAND_ROLL", "GATHER"):
        cell = rows.get(state, "")
        n = re.match(r"(\d+)", cell)
        res[f"2 {state}_TICKS = card 3.7 ({cell!r})"] = bool(n) and v[state + "_TICKS"] == int(n.group(1))
    res[f"2 CANOPY_SWAY_TICKS = card 3.7 ({sway})"] = sway is not None and v["CANOPY_SWAY_TICKS"] == sway
    res[f"2 BLEND_TICKS = card 3.7 ({blend})"] = blend is not None and v["BLEND_TICKS"] == blend
    pr = h.pop("_print", [])
    res.update(h)
    res.update(shared(src))
    res["_print"] = pr
    return res


MUTANTS = [
    ("card 3.7: the inference taken out", "        boolean out = onChute || leftCarrier || falling;\n        if (act == LAND_ROLL",
     "        boolean out = onChute || leftCarrier || falling;\n        if (true) return act;\n        if (act == LAND_ROLL"),
    ("card 3.7: a duration 0", "STAND_UP_TICKS = 10;", "STAND_UP_TICKS = 0;"),
    ("card 3.7: the blend taken out", "shown[i] = approach(Float.isNaN(s) ? (Float.isNaN(m) ? t : m) : s, t, limit(i));", "shown[i] = t;"),
    ("off the card", "GATHER_TICKS = 40;", "GATHER_TICKS = 20;"),
    ("a client import", "package com.yourname.radaraddon.para;", "package com.yourname.radaraddon.para;\nimport net.minecraft.client.Minecraft;"),
    ("no EXIT", "        if (leftCarrier) {\n            return EXIT;", "        if (false) {\n            return EXIT;"),
    ("the door states kept once out", "&& !out) {", ") {"),
    ("the exit lean thrown too far", "EXIT_LEAN = (float) Math.toRadians(35.0)", "EXIT_LEAN = (float) Math.toRadians(80.0)"),
    ("the count off PC-7's", "COUNT_ARM_X = -0.78F", "COUNT_ARM_X = -0.9F"),
    ("the roll not squeezed into LAND_ROLL", "double s = t * PC6_ROLL_TICKS / LAND_ROLL_TICKS;", "double s = t;"),
    ("never let go", "shown[i] = Math.abs(n - m) <= RELEASE ? Float.NaN : n;", "shown[i] = n;"),
    ("faster than 0.35", "MAX_STEP = 0.35F", "MAX_STEP = 0.6F"),
    ("the pulls do not come back to the kneel", "PULL_TICKS = 12.0F", "PULL_TICKS = 10.0F"),
    ("STAND_UP holds the legs while the carrier walks", "                if (t <= STAND_UP_TICKS) {\n", "                if (true) {\n"),
    ("HOOK_UP locks the legs", "                legsToModel(p);                          // shuffling", "                // shuffling"),
    ("review 8.8 A1: the buffer not cleared", "        clear(p);\n        float t", "        float t"),
    ("review 8.8 A1: a shared key pose written", "case FREEFALL -> copy(p, COUNT);", "case FREEFALL -> { copy(p, COUNT); COUNT[RA_X] += 0.01F; }"),
    ("the stand-up drop starts at this tick's (pop up, dip)", "            model[DROP] = drawnDrop;\n", ""),
    ("the seat's drop twice", "return Float.isNaN(shownDrop) ? 0.0F : shownDrop - own;", "return Float.isNaN(shownDrop) ? 0.0F : shownDrop;"),
]


CLIENT = ["para/client/ParatrooperPoses.java", "para/client/ParatrooperPoseTrack.java", "para/client/ParatrooperBodyPose.java"]
MODEL, RENDERER, ACT = "para/client/ParatrooperModel.java", "para/client/ParatrooperRenderer.java", "para/ParaJumpAct.java"


def code(text):
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r"//[^\n]*", "", text)


def client_checks(F, poses_src):
    """6: F = {rel: source} of the client files, ParatrooperModel / Renderer, ParaJumpAct."""
    res = {}
    model = code(F[MODEL])
    sa = model[model.find("public void setupAnim("):]
    sa = sa[:sa.find("\n    }\n")]
    res["6 ParatrooperModel: the one call, last in setupAnim"] = (
        model.count("ParatrooperPoses") == 1 and sa.rstrip().endswith("ParatrooperPoses.apply(this, t, age);"))
    rend = code(F[RENDERER])
    res["6 ParatrooperRenderer untouched by the animation (staleCarrier as it was)"] = (
        "ParatrooperPoses" not in rend and "ParatrooperBodyPose" not in rend
        and "if (!(t.getVehicle() instanceof ParaCarrierEntity c) || c.tickCount > 3) return false;" in rend)
    for rel in CLIENT:
        c = code(F[rel])
        tops = re.findall(r"^(?:public |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
        nested = re.findall(r"^\s+(?:public |private |protected |static |final |abstract )*(?:class|interface|record|enum) \w+", c, flags=re.M)
        name = Path(rel).stem
        res[f"6 {name}: one top-level type, nothing nested"] = len(tops) == 1 and not nested
        res[f"6 {name}: Dist.CLIENT"] = "@OnlyIn(Dist.CLIENT)" in c or "value = Dist.CLIENT" in c
        res[f"6 {name}: no packet / NBT"] = not re.search(r"SimpleChannel|FriendlyByteBuf|CompoundTag|NetworkRegistry", c)
    users = [str(f.relative_to(J)) for f in J.rglob("*.java")
             if not str(f.relative_to(J)).startswith("para/client/")
             and re.search(r"\b(ParatrooperPoses|ParatrooperBodyPose|ParatrooperPoseTrack)\b", code(f.read_text(encoding="utf-8")))]
    res[f"6 the client classes used only from para/client ({users or 'none outside'})"] = not users
    act = F.get(ACT)
    if act is None:
        res["6 ParaJumpAct exists (CREW)"] = False
        return res
    nums = dict((k, int(v)) for k, v in re.findall(r"\b([A-Z_]+) = (\d+)", code(act)))
    pose_nums = dict((k, int(v)) for k, v in re.findall(r"\b([A-Z_]+) = (\d+)", poses_src[poses_src.find("public static final int NONE"):]))
    names = ["NONE", "STAND_UP", "HOOK_UP", "IN_DOOR", "LAND_ROLL", "GATHER", "CLIMB"]
    res["6 ParaJumpAct's numbers = the poses' (" + ", ".join(f"{n}={nums.get(n)}" for n in names) + ")"] = all(
        n in nums and nums[n] == pose_nums.get(n) for n in names)
    fa = code(F[CLIENT[0]])
    fa = fa[fa.find("static int fromAct("):]
    fa = fa[:fa.find("\n    }\n")]
    res["6 fromAct maps every ParaJumpAct to the same-named pose"] = all(
        f"case ParaJumpAct.{n} -> {n};" in fa for n in names[1:]) and "default -> NONE;" in fa
    ap = code(F[CLIENT[0]])
    ap = ap[ap.find("public static void apply("):]
    ap = ap[:ap.find("\n    }\n")]
    res["6 hooked up / in the door on a carrier: shown to the cable as hooked up in the cabin (its shipyard block)"] = (
        "if ((k.pose == HOOK_UP || k.pose == IN_DOOR) && t.getVehicle() instanceof ParaCarrierEntity c) {" in ap
        and "com.yourname.radaraddon.client.StaticLineCabinHooks.show(t.level(), t, c.blockPosition());" in ap
        and ap.index("advance(t, k,") < ap.index("StaticLineCabinHooks.show("))
    bp = code(F[CLIENT[2]])
    pre, post = bp[bp.find("public static void pre("):], bp[bp.find("public static void post("):]
    pre, post = pre[:pre.find("\n    }\n")], post[:post.find("\n    }\n")]
    # review 8.8 A2 (replaces "pops only what it pushed"): a Pre cancelled after this listener has no Post, so nothing
    # may be pushed; the frame is changed in place and put back by the same trooper's Post only
    res["6 the body pose pushes nothing: the frame changed in place, put back by his own Post, a new frame forgets"] = (
        "pushPose" not in bp and "popPose" not in bp
        and "k.drawnPose.set(top.pose());" in pre and "k.drawnNormal.set(top.normal());" in pre and "k.drawnOn = top;" in pre
        and pre.index("k.drawnOn = top;") < pre.index("ms.translate(") and "DRAWN.push(k);" in pre
        and "if (k == null || !DRAWN.contains(k)) {" in post and "while (DRAWN.pop() != k) {" in post
        and "k.drawnOn.pose().set(k.drawnPose);" in post and "k.drawnOn.normal().set(k.drawnNormal);" in post
        and "Stage.AFTER_SKY" in bp and "forget();" in bp)
    pz = code(F[CLIENT[0]])
    pz = pz[pz.find("public static float[] body("):]
    pz = pz[:pz.find("\n    }\n")]
    adv = code(F[CLIENT[0]])
    adv = adv[adv.find("static void advance("):]
    adv = adv[:adv.find("\n    }\n")]
    res["6 in a troop seat he is aboard (sitting down is no EXIT); the drop on top of the seat's, from where he was drawn"] = (
        "boolean aboard = t.getVehicle() instanceof ParaCarrierEntity || t.getVehicle() instanceof CrewSeatEntity;" in adv
        and "ParaJumpPoses.which(fromAct(t.jumpAct()), aboard," in adv and "aboard ? -1 : off);" in adv
        and "k.model, k.lastOwnDrop);" in adv and "k.lastOwnDrop = k.model[DROP];" in adv and "k.lastOwnDrop = Float.NaN;" in adv
        and "b[2] = ParaJumpPoses.bodyDrop(drop, ownDrop(t));" in pz and "out[DROP] = ownDrop(t);" in code(F[CLIENT[0]]))
    res["6 review 8.8 A1: body() and the tick's target reuse the track's buffers"] = (
        "new float" not in pz and "float[] b = k.body;" in pz
        and "ParaJumpPoses.target(pose, k.tick - k.since, k.tick, k.target)" in code(F[CLIENT[0]]))
    return res


CLIENT_MUTANTS = [
    ("the model's call taken out", MODEL, "        ParatrooperPoses.apply(this, t, age);\n", ""),
    ("CLIMB not mapped", CLIENT[0], "            case ParaJumpAct.CLIMB -> CLIMB;\n", ""),
    ("a nested class", CLIENT[1], "    final float[] model = new float[ParaJumpPoses.N];", "    final float[] model = new float[ParaJumpPoses.N];\n    static final class X {}"),
    ("pushed (a cancelled Pre leaves it on the stack)", CLIENT[2], "            PoseStack.Pose top = ms.last();\n",
     "            ms.pushPose();\n            PoseStack.Pose top = ms.last();\n"),
    ("put back on another trooper's Post", CLIENT[2], "if (k == null || !DRAWN.contains(k)) {", "if (k == null || DRAWN.isEmpty()) {"),
    ("not put back", CLIENT[2], "            k.drawnOn.pose().set(k.drawnPose);\n", ""),
    ("a new body array a frame", CLIENT[0], "        float[] b = k.body;\n", "        float[] b = new float[4];\n"),
    ("sitting down is going out of the door", CLIENT[0],
     "boolean aboard = t.getVehicle() instanceof ParaCarrierEntity || t.getVehicle() instanceof CrewSeatEntity;",
     "boolean aboard = t.getVehicle() instanceof ParaCarrierEntity;"),
    ("the seat's drop as well (client)", CLIENT[0], "b[2] = ParaJumpPoses.bodyDrop(drop, ownDrop(t));", "b[2] = nz(drop);"),
    ("no cabin line", CLIENT[0], "            com.yourname.radaraddon.client.StaticLineCabinHooks.show(t.level(), t, c.blockPosition());\n", ""),
]


def main():
    src, card = SRC.read_text(encoding="utf-8"), CARD.read_text(encoding="utf-8")
    F = {rel: (J / rel).read_text(encoding="utf-8") for rel in CLIENT + [MODEL, RENDERER] if (J / rel).exists()}
    if (J / ACT).exists():
        F[ACT] = (J / ACT).read_text(encoding="utf-8")
    res = checks(src, card)
    for line in res.pop("_print", []):
        print(line)
    caught = []
    for name, a, b in MUTANTS:
        if src.count(a) != 1:
            res[f"5 mutant anchor unique: {name} ({src.count(a)})"] = False
            continue
        m = checks(src.replace(a, b), card)
        m.pop("_print", None)
        caught.append(not all(m.values()))
        if not caught[-1]:
            print("  mutant missed:", name)
    res[f"5 mutants caught {sum(caught)}/{len(MUTANTS)}"] = len(caught) == len(MUTANTS) and all(caught)
    if not all(rel in F for rel in CLIENT):
        res["6 the client classes exist"] = False
    else:
        res.update(client_checks(F, src))
        cc = []
        for name, rel, a, b in CLIENT_MUTANTS:
            if F[rel].count(a) != 1:
                res[f"6 mutant anchor unique: {name} ({F[rel].count(a)})"] = False
                continue
            m = dict(F)
            m[rel] = F[rel].replace(a, b)
            cc.append(not all(client_checks(m, src).values()))
            if not cc[-1]:
                print("  mutant missed:", name)
        res[f"6 client mutants caught {sum(cc)}/{len(CLIENT_MUTANTS)}"] = len(cc) == len(CLIENT_MUTANTS) and all(cc)
    bad = [k for k, ok in res.items() if not ok]
    for k, ok in res.items():
        print(("ok   " if ok else "FAIL ") + k)
    print(f"{len(res) - len(bad)}/{len(res)} passed")
    sys.exit(1 if bad else 0)


if __name__ == "__main__":
    main()
