"""Replay a contact leaving the scan volume, then returning along a pitched VS nose.

The game boundary supplies a transformed local +Z and an optional mounted array.
Compile the actual server raster adapter, direction helpers, raster and sensor kernel.
"""
from pathlib import Path
import tempfile

from contact_adapter_probe import java_block
from kernel_probe import SEAL_STUB, SENSOR, SOURCES
from tier_probe import java_sources
from track_probe import CLASSES, compile_probe, run
from unified_kernel_probe import PROBE


def methods(directory, path, *declarations):
    source = (directory / path).read_text(encoding="utf-8")
    return "\n".join(java_block(source, decl) for decl in declarations)


HARNESS = """
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.*;

public class PitchReentry {
    enum AirborneMode { TWS, SCR }
    static class ServerLevel {}
    static class Vec3 {
        final double x, y, z;
        Vec3(double x, double y, double z) { this.x=x; this.y=y; this.z=z; }
        double horizontalDistanceSqr() { return x*x+z*z; }
        double horizontalDistance() { return Math.sqrt(horizontalDistanceSqr()); }
        double lengthSqr() { return horizontalDistanceSqr()+y*y; }
        double length() { return Math.sqrt(lengthSqr()); }
        Vec3 scale(double s) { return new Vec3(x*s, y*s, z*s); }
        Vec3 normalize() { return scale(1/length()); }
        Vec3 add(Vec3 v) { return new Vec3(x+v.x, y+v.y, z+v.z); }
        Vec3 cross(Vec3 v) { return new Vec3(y*v.z-z*v.y, z*v.x-x*v.z, x*v.y-y*v.x); }
    }
    static class VS2ReflectionHelper {
        static Vec3 transformed;
        static Object getShipManagingPos(ServerLevel level, Object pos) { return transformed; }
        static Vec3 transformDirectionToWorld(Object ship, double x, double y, double z) {
            if (x!=0 || y!=0 || z!=1) throw new AssertionError("expected ship-local +Z");
            return (Vec3)ship;
        }
        @VS@
    }
    static class ScanContext {
        double headingDeg, pitchDeg, azHalf, elHalf;
        ScanContext withBeam(Vec3 v, float az, float el) {
            ScanContext c=new ScanContext();
            c.headingDeg=headingOf(v); c.pitchDeg=pitchOf(v); c.azHalf=az; c.elHalf=el;
            return c;
        }
        @SCAN@
    }
    static class AesaArrayBlockEntity {
        Vec3 boresightWorld() { return ScanContext.dirFromHeadingPitch(0,32); }
        double headingDeg() { return 0; }
    }
    static class AntennaIndex {
        static AesaArrayBlockEntity mounted;
        static AesaArrayBlockEntity findAesaForConsole(ServerLevel level, Object p) { return mounted; }
    }
    static class Cue {
        boolean following() { return false; }
        float az() { return 0; }
        float el() { return 0; }
    }
    final Object worldPosition=new Object();
    final Cue scanCue=new Cue();
    final AirborneTrackFile trackFile=new AirborneTrackFile();
    AirborneRadarProfile radarProfile=AirborneRadarProfile.MECHANICAL_PD;
    float scanAzHalf=radarProfile.defaultAzHalf, scanElHalf=radarProfile.defaultElHalf;
    float userAzWorld,userElWorld,volAzWorld,volElWorld,volAzHalfEff,volElHalfEff,scrScanAngle,scrScanEl;
    AirborneMode mode;
    boolean manualCueHeld,trackDwell;
    int rasterStagger() { return 0; }
    boolean interleavedSearch() { return false; }
    long getPrimaryRadarLockId() { return 0L; }
    @BE@
    long time;
    boolean see(double targetPitch) {
        RadarQuery q=UnifiedKernelProbe.q();
        q.oy=2000;
        Vec3 delta=ScanContext.dirFromHeadingPitch(0,targetPitch).scale(400);
        boolean seen=false;
        for (int elapsed=0; elapsed<80; elapsed+=radarProfile.dwellTicks) {
            ScanContext c=rasterContext(new ServerLevel(),new ScanContext(),time);
            q.worldTick=time;
            q.headingDeg=c.headingDeg; q.pitchDeg=c.pitchDeg;
            q.halfAzDeg=c.azHalf; q.halfElDeg=q.elBelowDeg=c.elHalf;
            q.trace=new RadarDetectionTrace(42);
            SensorBody target=UnifiedKernelProbe.body(q,42,delta.x,q.oy+delta.y,delta.z,80,48,0,0,time);
            seen |= UnifiedKernelProbe.frame(q,target).spanOf(42)!=null;
            time+=radarProfile.dwellTicks;
        }
        return seen;
    }
    public static void main(String[] args) {
        PitchReentry p=new PitchReentry();
        int passed=0, total=0;
        for (AirborneMode mode:AirborneMode.values()) {
            p.mode=mode;
            VS2ReflectionHelper.transformed=ScanContext.dirFromHeadingPitch(0,0);
            double previousPitch=0;
            for (double angle:new double[]{0,32,-32,0,-32,32}) {
                boolean before=p.see(angle);
                VS2ReflectionHelper.transformed=ScanContext.dirFromHeadingPitch(0,angle);
                boolean after=p.see(angle);
                boolean expectedBefore=angle==previousPitch;
                previousPitch=angle;
                if (before==expectedBefore && after) passed++;
                total++;
            }
            AntennaIndex.mounted=new AesaArrayBlockEntity();
            VS2ReflectionHelper.transformed=ScanContext.dirFromHeadingPitch(0,-32);
            if (p.see(32) && !p.see(-32)) passed++;
            total++;
            AntennaIndex.mounted=null;
            VS2ReflectionHelper.transformed=null;
            if (p.see(0) && !p.see(32)) passed++;
            total++;
        }
        System.out.println("Pitched search/re-entry cases: "+passed+"/"+total);
        if (passed!=total) throw new AssertionError("check mechanical scan direction");
    }
}
"""


def main():
    root = Path(__file__).resolve().parents[3]
    directory = root / "src/main/java/com/yourname/radaraddon"
    harness = HARNESS.replace("@VS@", methods(directory, "vs2/VS2ReflectionHelper.java",
        "public static Vec3 getShipNose(", "public static Vec3 getShipForward("))
    harness = harness.replace("@SCAN@", methods(directory, "radar/ScanContext.java",
        "public static Vec3 steer(", "public static Vec3 headingToDir(", "public static Vec3 dirFromHeadingPitch(",
        "public static double headingOf(", "public static double pitchOf(", "public static double normalizeAngle("))
    harness = harness.replace("@BE@", methods(directory, "block/entity/AirborneRadarBlockEntity.java",
        "private Vec3 noseDir(", "private ScanContext rasterContext("))
    sources = java_sources(root, SENSOR, (*SOURCES, "RadarJamRules", "JamLockState"))
    sources += java_sources(root, "com.yourname.radaraddon.radar", (*CLASSES, "AirborneScanRaster", "AirborneScanSchedule"))
    mth = "package net.minecraft.util; public class Mth { public static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));} }"
    with tempfile.TemporaryDirectory() as temp:
        output = compile_probe(Path(temp), sources, {
            "SealLoad": SEAL_STUB, "UnifiedKernelProbe": PROBE, "PitchReentry": harness, "Mth": mth})
        print(run(["java", "-cp", str(output), "PitchReentry"]).stdout.strip())


if __name__ == "__main__":
    main()
