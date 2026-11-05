"""Kinetic drive (KD-1, user 11-03: "别的只需要通入转速和应力就能控制旋转和转速，我们却是点 GUI 这种低级想法").
- javac harness on the real KineticDriveMath: Create's bearing / piston rates, caps, limits, no power no movement;
  mutations must fail.
- source contracts: a shaft into the turret's back face drives it like a bearing (aim capped by the shaft), stress,
  sequenced gearshift; the GUI shows the shaft speed instead of target / speed; the turret drive block (one channel,
  wrench, links through touching drives) drives the levels riding the turret; registration, renderer, resources.
Run: python tools/ai/test_kinetic_drive.py
"""
from pathlib import Path
import json
import shutil
import subprocess
import sys
import tempfile

from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
MATH = (J / "ordnance/KineticDriveMath.java").read_text(encoding="utf-8")
TELBE = (J / "ordnance/OrdinanceTelBlockEntity.java").read_text(encoding="utf-8")
OPS = (J / "ordnance/OrdinanceTelNestOps.java").read_text(encoding="utf-8")
DATA = (J / "menu/OrdinanceTelData.java").read_text(encoding="utf-8")
MENU = (J / "menu/OrdinanceTelMenu.java").read_text(encoding="utf-8")
SCREEN = (J / "client/screen/OrdinanceTelScreen.java").read_text(encoding="utf-8")
DBLOCK = (J / "crane/CraneDriveBlock.java").read_text(encoding="utf-8")
DBE = (J / "crane/CraneDriveBlockEntity.java").read_text(encoding="utf-8")
CHAN = (J / "crane/CraneDriveChannel.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
CLIENT = (J / "client/screen/ClientSetup.java").read_text(encoding="utf-8")
TABS = (J / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0] if sig in src else ""


HARNESS = r"""
import com.yourname.radaraddon.ordnance.KineticDriveMath;
public class DriveHarness {
    static int fails = 0;
    static void ok(boolean c, String m) { if (!c) { fails++; System.out.println("FAIL " + m); } }
    static boolean eq(double a, double b) { return Math.abs(a - b) < 1e-5; }
    public static void main(String[] a) {
        // Create: KineticBlockEntity.convertToAngular(speed) = speed * 3 / 10 deg per tick; convertToLinear = speed / 512
        ok(eq(KineticDriveMath.degPerTick(16), 4.8) && eq(KineticDriveMath.degPerTick(-256), -76.8), "bearing rate (deg/tick)");
        ok(eq(KineticDriveMath.degPerSecond(16, 180), 96) && eq(KineticDriveMath.degPerSecond(-100, 180), 180)
                && eq(KineticDriveMath.degPerSecond(-10, 180), 60), "deg/s unsigned, capped");
        ok(eq(KineticDriveMath.blocksPerSecond(16, 8), 0.625) && eq(KineticDriveMath.blocksPerSecond(-512, 8), 8)
                && eq(KineticDriveMath.blocksPerSecond(128, 8), 5), "piston rate (blocks/s), capped");
        // free turning: bearing rate, stopped at limits only when limited
        ok(eq(KineticDriveMath.freeStep(85, 32, -90, 90, true), 5), "stops at the upper limit");
        ok(eq(KineticDriveMath.freeStep(-88, -32, -90, 90, true), -2), "stops at the lower limit");
        ok(eq(KineticDriveMath.freeStep(170, 32, -180, 180, false), 9.6), "unlimited turret keeps turning");
        ok(eq(KineticDriveMath.freeStep(10, 0, -90, 90, true), 0), "no power, no movement");
        // aiming: never faster than the shaft, never without it
        ok(eq(KineticDriveMath.aimStep(10, 0, 180), 0), "aim without power does not move");
        ok(eq(KineticDriveMath.aimStep(10, 10, 180), 3) && eq(KineticDriveMath.aimStep(-10, -10, 180), -3), "aim capped by the shaft (either sign)");
        ok(eq(KineticDriveMath.aimStep(-1, 10, 180), -1), "aim settles on the target");
        ok(eq(KineticDriveMath.aimStep(100, 256, 180), 9), "aim capped by the turret's max slew");
        ok(KineticDriveMath.direction(3) == 1 && KineticDriveMath.direction(-0.5f) == -1 && KineticDriveMath.direction(0) == 0, "direction");
        ok(KineticDriveMath.STRESS_IMPACT == 4.0f, "stress like Create's mechanical bearing (4 SU/RPM)");
        // LIFT-3: hoist drive stress grows a little with the load, no cap; nothing odd for no / bad load
        ok(eq(KineticDriveMath.driveStress(0), 4) && eq(KineticDriveMath.driveStress(-5), 4)
                && eq(KineticDriveMath.driveStress(Double.NaN), 4) && eq(KineticDriveMath.driveStress(Double.POSITIVE_INFINITY), 4),
                "no load: the bearing default");
        ok(eq(KineticDriveMath.driveStress(100000), 6.5) && KineticDriveMath.driveStress(100000) - 4 <= 2.5f + 1e-4,
                "100 t adds at most 2.5 SU/RPM");
        ok(eq(KineticDriveMath.driveStress(2000), 4.05) && KineticDriveMath.driveStress(1e7) > KineticDriveMath.driveStress(1e6)
                && eq(KineticDriveMath.driveStress(1e7), 254), "grows with the load, no limit");
        System.out.println("HARNESS fails=" + fails);
    }
}
"""

MUTATIONS = [
    ("bearing rate wrong", "return rpm * 3.0F / 10.0F;", "return rpm * 3.0F / 20.0F;"),
    ("deg/s not capped", "return Math.min(Math.abs(degPerTick(rpm)) * 20.0F, max);", "return Math.abs(degPerTick(rpm)) * 20.0F;"),
    ("piston rate wrong", "return Math.min(Math.abs(rpm) / 512.0F * 20.0F, max);", "return Math.min(Math.abs(rpm) / 256.0F * 20.0F, max);"),
    ("free turning ignores limits", "if (!limited) {\n\t\t\treturn step;", "if (true) {\n\t\t\treturn step;"),
    ("aim ignores the shaft", "float cap = degPerSecond(rpm, maxDps) / 20.0F;", "float cap = maxDps / 20.0F;"),
    ("hoist stress ignores load", "return STRESS_IMPACT + (float) (HOIST_STRESS_PER_10T * loadKg / 10000.0);", "return STRESS_IMPACT;"),
    ("hoist stress per kg not per 10 t", "HOIST_STRESS_PER_10T * loadKg / 10000.0", "HOIST_STRESS_PER_10T * loadKg / 1000.0"),
    ("hoist stress capped", "return STRESS_IMPACT + (float) (HOIST_STRESS_PER_10T * loadKg / 10000.0);", "return STRESS_IMPACT + (float) Math.min(1.0, HOIST_STRESS_PER_10T * loadKg / 10000.0);"),
    ("direction flipped", "return rpm > 0.0F ? 1 : rpm < 0.0F ? -1 : 0;", "return rpm > 0.0F ? -1 : rpm < 0.0F ? 1 : 0;"),
]


def run(src):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        return None
    with tempfile.TemporaryDirectory() as tmp:
        t = Path(tmp)
        pkg = t / "com/yourname/radaraddon/ordnance"
        pkg.mkdir(parents=True)
        (pkg / "KineticDriveMath.java").write_text(src, encoding="utf-8")
        (t / "DriveHarness.java").write_text(HARNESS, encoding="utf-8")
        r = subprocess.run([javac, "-d", str(t / "out"), str(pkg / "KineticDriveMath.java"), str(t / "DriveHarness.java")],
                           capture_output=True, text=True)
        if r.returncode != 0:
            return "compile:" + r.stderr[-300:]
        return subprocess.run([java, "-cp", str(t / "out"), "DriveHarness"], capture_output=True, text=True, timeout=60).stdout


res = run(MATH)
if res is None:
    print("skip: no javac/java")
else:
    for line in res.splitlines():
        if line.startswith("FAIL"):
            print("  harness", line)
    check("HARNESS fails=0" in res, "KineticDriveMath harness passes")
    for name, a, b in MUTATIONS:
        check(a in MATH, "mutation site present: " + name)
        out = run(MATH.replace(a, b))
        check(out is not None and "HARNESS fails=0" not in out, "mutation caught: " + name)

# ---- turret (root, a Create bearing underneath) ----
kd = body(TELBE, "public boolean kineticDrive() {")
check("facing().getOpposite()" in kd and "IRotate r" in kd and "r.hasShaftTowards(level, at, st, back.getOpposite())" in kd,
      "driven when a shaft meets its back face (the bearing input) - block states, same on both sides")
ga = body(TELBE, "public float getAngularSpeed() {")
check(ga.strip().startswith("if (running && kineticDrive()) {") and "return kineticStep();" in ga,
      "a driven turret turns by the shaft; without a shaft the old servo path is unchanged")
ks = body(TELBE, "private float kineticStep() {")
check("kineticAiming()" in ks and "KineticDriveMath.aimStep(diff, rpm, MAX_SLEW_DPS)" in ks
      and "KineticDriveMath.freeStep(angle, rpm, minAngle, maxAngle, isLimited())" in ks
      and "ServerSpeedProvider.get()" in ks and "clientAngleDiff / 3.0F" in ks,
      "aim mode capped by the shaft; free mode = Create bearing (client speed provider + drift correction)")
st = body(TELBE, "public void setTargetAngle(float deg) {")
check("aimUntil = level.getGameTime() + KineticDriveMath.AIM_HOLD_TICKS;" in st, "every aim command (seat, CC, controller, AI, GUI) holds aim mode")
check('compound.putLong("TelAimUntil", aimUntil);' in TELBE and 'aimUntil = compound.getLong("TelAimUntil");' in TELBE,
      "aim mode synced to clients (both sides pick the same step)")
cs = body(TELBE, "public float calculateStressApplied() {")
check("KineticDriveMath.STRESS_IMPACT" in cs and "lastStressApplied" in cs, "takes stress like a Create bearing")
osc = body(TELBE, "public void onSpeedChanged(float previousSpeed) {")
check("super.onSpeedChanged" not in osc and "SequencerInstructions.TURN_ANGLE" in osc and "sequencedAngleLimit" in osc,
      "speed changes never auto-assemble / disassemble; a sequenced gearshift's turn-by-angle works")
# ---- GUI ----
check("public static final int COUNT = 9;" in DATA and "case KINETIC -> tel.kineticDrive() ? 1 : 0;" in DATA
      and "case RPM -> Math.round(tel.shaftRpm() * 10.0F);" in DATA, "menu data: kinetic flag + RPM (2 new slots)")
check("public boolean kinetic() {" in MENU and "public float rpm() {" in MENU, "menu accessors")
init = body(SCREEN, "protected void init() {")
check("targetBox = kineticShown ? null" in init and "speedBox = kineticShown ? null" in init and "minBox = box(" in init,
      "driven: no target / speed boxes, limits stay")
check("rebuildWidgets();" in body(SCREEN, "protected void containerTick() {") and "if (targetBox != null) {" in SCREEN,
      "layout follows a shaft added / removed while open; apply skips the hidden boxes")
check('"gui.radaraddon.ordinance_tel.kinetic"' in SCREEN and "kinetic_stopped" in SCREEN, "shows the shaft speed and when it is stopped")
# ---- drive block ----
check("extends RotatedPillarKineticBlock" in DBLOCK and "if (face.getAxis() != state.getValue(AXIS)) {\n\t\t\treturn false;" in DBLOCK
      and 'EnumProperty.create("channel", CraneDriveChannel.class)' in DBLOCK, "a Create shaft block (both ends) with a channel")
hst = body(DBLOCK, "public boolean hasShaftTowards(")
check("world.getBlockState(pos.relative(face)).getBlock();" in hst
      and "!(next instanceof com.yourname.radaraddon.ordnance.OrdinanceTelBlock)" in hst
      and "!(next instanceof com.yourname.radaraddon.crane.rig.CraneBaseBlock)" in hst,
      "never a shaft into a turret (user 11-03: under the turret it just spun the turret whatever the channel), nor a crane base (RIG-3)")
ow = body(DBLOCK, "public InteractionResult onWrenched(BlockState state, UseOnContext context) {")
check("state.getValue(CHANNEL).next()" in ow and "setValue(CHANNEL, next)" in ow, "wrench cycles the channel (axis stays)")
check("if (level.isClientSide || type != RadarAddonMod.CRANE_DRIVE_BE.get()) {" in DBLOCK, "server ticker only")
check('LUFF("luff")' in CHAN and 'BOOM("boom")' in CHAN and 'HOIST("hoist")' in CHAN and 'TURRET("turret")' in CHAN, "four channels")
tk = body(DBE, "public void tick() {")
check("float rpm = getSpeed();" in tk and "if (rpm == 0.0F && lastRpm == 0.0F) {" in tk
      and "OrdinanceTelNestOps.driveChannel(tel.getMovedContraption(), ch, rpm);" in tk
      and "OrdinanceTelNestOps.warnDrive(t);" in tk and "tel.taov$isAssembled()" in tk,
      "drives while turning, holds once when stopped, then leaves the seat keys / GUI alone; failures logged")
ft = DBE.split("public static BlockPos findTurret(", 1)[1].split("\n\t}\n", 1)[0]
check("seen.size() <= MAX_CHAIN" in ft and "level.isLoaded(n)" in ft and "if (isTarget(level.getBlockEntity(n))) {" in ft
      and "return be instanceof OrdinanceTelBlockEntity || be instanceof CraneBaseBlockEntity;" in DBE
      and "CraneDriveBlock.isDrive(" in ft, "links to a touching turret (RIG-3: or crane base), or through touching drives (bounded, loaded chunks only)")
csd = body(DBE, "public float calculateStressApplied() {")
check("private float stressImpact = KineticDriveMath.STRESS_IMPACT;" in DBE and "return stressImpact;" in csd
      and "this.lastStressApplied = stressImpact;" in csd, "drive takes stress (bearing default until a load says otherwise)")
check("level.isClientSide() && lastStressApplied > 0.0F" in csd, "client goggles show the server's figure (Create syncs AddedStress)")
rs = body(DBE, "private void refreshStress(")
check("channel() == CraneDriveChannel.HOIST" in rs and "CraneLiftOps.liftedMass(level, tel)" in rs
      and "KineticDriveMath.driveStress(load)" in rs and "getOrCreateNetwork().updateStressFor(this, next);" in rs
      and "0.05F * Math.max(stressImpact" in rs and "OrdinanceTelNestOps.warnDrive(t);" in rs,
      "LIFT-3: hoist channel stress follows the load; network told only on a change over 5%")
check("--stressCooldown <= 0" in tk and "refreshStress(tel, base);" in tk and tk.index("refreshStress(tel, base);") < tk.index("float rpm = getSpeed();"),  # RIG-5: + the crane base
      "stress refreshed once a second, also while the shaft stands")
check("if (ch == CraneDriveChannel.TURRET) {\n\t\t\t\t// the turret itself turns too" in tk and "tel.driveTurret(rpm);" in tk,
      "turret channel turns the main turret too (any side, no shaft into it)")
dt = body(TELBE, "public void driveTurret(float rpm) {")
check("kineticDrive()" in dt and "setTargetAngle(angle);" in dt and "KineticDriveMath.degPerSecond(rpm, MAX_SLEW_DPS)" in dt
      and "want = dir > 0 ? maxAngle : minAngle;" in dt and "ahead > 60.0F ? targetAngle : Mth.wrapDegrees(angle + dir * 150.0F)" in dt
      and "if (slewChanged || Math.abs(Mth.wrapDegrees(want - targetAngle)) > 1.0E-3F) {" in dt,
      "main turret by drive: own shaft wins; 0 holds; RPM rate; limit by sign or keeps turning; packets only on change")
gg = body(DBE, "public boolean addToGoggleTooltip(")
check("CraneDriveStatus.lines(tel, ch)" in gg and '"radaraddon.crane_drive.dir." + ch.getSerializedName()' in gg,
      "goggles: which way each direction goes, and every level the channel reaches")
STATUS = (J / "crane/CraneDriveStatus.java").read_text(encoding="utf-8")
check("OrdinanceTelNestOps.driveMatches(ch, ctrl)" in STATUS and '"radaraddon.crane_drive.none"' in STATUS
      and '"radaraddon.crane_drive.not_assembled"' in STATUS and "net.minecraft.client" not in STATUS,
      "status lists the same levels the drive works (or says there are none), no client classes")
for lang in ("zh_cn", "en_us"):
    d = json.loads((ROOT / f"src/main/resources/assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    miss = [k for k in ["radaraddon.crane_drive." + x for x in ("not_assembled", "turret_root", "turret_shaft", "level_deg",
            "level_len", "more", "none", "hoist_hint", "dir.luff", "dir.boom", "dir.hoist", "dir.turret")] if k not in d]
    check(not miss, f"{lang}: drive goggle keys {miss}")
dc = body(OPS, "public static void driveChannel(")
dm = body(OPS, "public static boolean driveMatches(")
check("if (!driveMatches(channel, ctrl)) {" in dc and "case LUFF -> ctrl.luff();" in dm and "case BOOM -> ctrl.boom();" in dm
      and "case HOIST -> ctrl.hoist();" in dm
      and "case TURRET -> !ctrl.boom() && !ctrl.hoist() && !ctrl.luff() && !ctrl.cargo();" in dm, "each channel picks its levels; cargo never")
check("ctrl.setHaul(dir > 0, p.level().getGameTime());" in dc and "ctrl.setHaul(dir > 0, p.level().getGameTime());" in body(OPS, "public static void driveHoists("),
      "LIFT: drive and seat keys both mark a haul-in (it lapses on its own)")
check("if (dir == 0) {\n\t\t\t\tctrl.clearStall();\n\t\t\t\tctrl.setTarget(ctrl.angle());" in dc, "stopped shaft: hold")
check("ctrl.boom() || ctrl.hoist() ? KineticDriveMath.blocksPerSecond(rpm, TelescopicBoomMath.MAX_SLEW)" in dc
      and "KineticDriveMath.degPerSecond(rpm, OrdinanceTelBlockEntity.MAX_SLEW_DPS)" in dc, "speed from the RPM (Create rates)")
check("case LUFF -> (dir > 0) == (luffUpSign(c) > 0);" in dc and "case HOIST -> dir < 0;" in dc,
      "forward raises a boom (whichever limit is up for it) and hauls a hook in")
check(OPS.count("new OrdinanceTelNestControl(") == 4, "still the four controller construction sites (TK-005)")
check(body(TELBE, "public void tick() {").count("sendData();") >= 1 and "KINETIC_RESYNC" in TELBE,
      "free shaft spin: periodic angle resync so clients do not drift")
# ---- registration / client ----
check('"crane_drive", com.yourname.radaraddon.crane.CraneDriveBlock::new' in MOD and "CRANE_DRIVE_BE" in MOD
      and "RadarAddonMod.CRANE_DRIVE_ITEM" in TABS, "new block / item / BE crane_drive, in the creative tab")
check("RadarAddonMod.CRANE_DRIVE_BE.get(),\n                com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer::new" in CLIENT
      and ".configure(RadarAddonMod.CRANE_DRIVE_BE.get())" in CLIENT and "ShaftInstance::new" in CLIENT,
      "shaft drawn by Create's renderer and Flywheel instance")
# ---- resources ----
bs = json.loads((RES / "assets/radaraddon/blockstates/crane_drive.json").read_text(encoding="utf-8"))
check(len(bs["variants"]) == 12 and all(k.startswith("axis=") and ",channel=" in k for k in bs["variants"]),
      "blockstate: 3 axes x 4 channels, full keys")
for ch in ("luff", "boom", "hoist", "turret"):
    check((RES / f"assets/radaraddon/models/block/crane_drive_{ch}.json").exists()
          and (RES / f"assets/radaraddon/textures/block/crane_drive_side_{ch}.png").exists(), f"model + icon: {ch}")
end = Image.open(RES / "assets/radaraddon/textures/block/crane_drive_end.png").convert("RGBA")
check(all(end.getpixel((x, y))[3] == 0 for x in (6, 7, 8, 9) for y in (6, 7, 8, 9)) and end.getpixel((0, 0))[3] == 255,
      "end plate has a hole the 4 px shaft shows through")
for p in ("assets/radaraddon/models/item/crane_drive.json", "data/radaraddon/loot_tables/blocks/crane_drive.json",
          "data/radaraddon/recipes/crane_drive.json"):
    check((RES / p).exists(), "resource " + p)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["block.radaraddon.crane_drive", "radaraddon.crane_drive.tooltip", "message.radaraddon.crane_drive.channel",
            "radaraddon.crane_drive.goggles", "radaraddon.crane_drive.linked", "radaraddon.crane_drive.unlinked",
            "gui.radaraddon.ordinance_tel.kinetic", "gui.radaraddon.ordinance_tel.kinetic_hint",
            "gui.radaraddon.ordinance_tel.kinetic_stopped", "block.radaraddon.ordinance_tel.description_kinetic"]
    keys += [f"radaraddon.crane_drive.channel.{c}" for c in ("luff", "boom", "hoist", "turret")]
    missing = [k for k in keys if k not in d]
    check(not missing, f"{lang}: drive / GUI strings {missing}")
check((ROOT / "docs/ai/tasks/2026-11-03-kinetic-drive.md").exists(), "task card KD-1")

print(f"test_kinetic_drive: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
