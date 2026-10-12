"""Assembly map v1. Gameplay masses, not a warhead retune. Minecraft is not loaded."""
import subprocess
import tempfile
from pathlib import Path
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2] / "src/main/java/com/yourname/radaraddon"
HARNESS = r'''
import com.yourname.radaraddon.ordnance.OrdinanceModuleMap;
import com.yourname.radaraddon.flight.MunitionProfile;
public class AssemblyMapHarness {
 static int checks;
 static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); checks++; }
 static boolean bad(Runnable task) { try { task.run(); return false; } catch (IllegalArgumentException ex) { return true; } }
 public static void main(String[] args) {
  int[] body = {OrdinanceModuleMap.MOTOR, OrdinanceModuleMap.CHARGE, OrdinanceModuleMap.NOSE};
  MunitionProfile he = OrdinanceModuleMap.profile(body, 1000, 1, 1);
  check(he.id.equals("radaraddon:prototype_ordinance") && he.version==1, "template identity");
  check(Math.abs(he.dryMassKg-85)<1e-9, "dry sum motor+tank+nose");
  check(Math.abs(he.initialFuelMassKg-1)<1e-9, "1000 diesel units are 1 kg, not the quota");
  check(Math.abs(he.massCenters.dryZ()-(117.5/85))<1e-9, "mass center follows the heavier tail");
  check(Math.abs(he.massCenters.fuelZ()-1.5)<1e-9, "fuel sits in the tank");
  check(he.stageCount()==2, "motor with fuel has two stages");
  check(Math.abs(he.stageThrustNewtons(0)-86*OrdinanceModuleMap.BOOST_ACCEL)<1e-6, "boost force uses wet mass");
  check(Math.abs(he.stageMassFlowKgPerSecond(0)-OrdinanceModuleMap.BOOST_FUEL_FRACTION/OrdinanceModuleMap.BOOST_SECONDS)<1e-9, "boost burns the stated fraction");
  MunitionProfile empty = OrdinanceModuleMap.profile(body, 0, 1, 1);
  check(empty.stageCount()==0 && empty.initialFuelMassKg==0, "explicit empty tank is unpowered");
  int[] ap = {OrdinanceModuleMap.MOTOR, OrdinanceModuleMap.FILLER, OrdinanceModuleMap.NOSE_AP};
  check(Math.abs(OrdinanceModuleMap.profile(ap, 0, 1, 1).dryMassKg-105)<1e-9, "AP nose and filler masses");
  check(bad(() -> OrdinanceModuleMap.profile(new int[]{OrdinanceModuleMap.MOTOR, OrdinanceModuleMap.CORE, OrdinanceModuleMap.NOSE}, 0, 1, 1)), "guided core stays off this map");
  check(bad(() -> OrdinanceModuleMap.profile(new int[]{OrdinanceModuleMap.NOSE, OrdinanceModuleMap.NOSE_AP}, 0, 1, 1)), "two noses rejected");
  check(bad(() -> OrdinanceModuleMap.profile(new int[]{OrdinanceModuleMap.MOTOR, OrdinanceModuleMap.NOSE}, 10, 1, 1)), "fuel without a tank rejected");
  check(bad(() -> OrdinanceModuleMap.profile(body, -1, 1, 1)), "negative fuel rejected");
  check(bad(() -> OrdinanceModuleMap.profile(new int[]{99}, 0, 1, 1)), "unknown code is not a charge");
  int[] many = new int[17];
  java.util.Arrays.fill(many, OrdinanceModuleMap.NOSE);
  check(bad(() -> OrdinanceModuleMap.profile(many, 0, 1, 1)), "17 segments rejected");
  System.out.println("PASS "+checks+" ordinance assembly-map assertions");
 }
}
'''

def main():
    names = ["ordnance/OrdinanceModuleMap.java", "seal/SealLoad.java"]
    for name in ("FlightSample", "FlightWrite", "FlightKernelWork", "FlightKernel", "FlightSeal",
                 "MunitionProfile", "MunitionState", "FlightCommand", "FlightGuidance",
                 "ControlSurfaceProfile", "FlightMassCenters", "FlightAssemblyInput",
                 "FlightAssemblyModule", "FlightAssemblyEngine", "EnvironmentSnapshot",
                 "FlightStepResult", "FlightScratch"):
        names.append(f"flight/{name}.java")
    names += [str(p.relative_to(ROOT)).replace("\\", "/") for p in (ROOT / "flight/prediction").glob("*.java")]
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix="ordinance-map-") as folder:
        work = Path(folder)
        (work / "AssemblyMapHarness.java").write_text(HARNESS, encoding="utf-8")
        sources = [str(ROOT / name) for name in names] + [str(work / "AssemblyMapHarness.java")]
        subprocess.run([javac, "-encoding", "UTF-8", "-d", str(work / "out")] + sources, check=True)
        subprocess.run([java, "-cp", str(work / "out"), "AssemblyMapHarness"], check=True)

if __name__ == "__main__":
    main()
