"""Run changed scheduling and visibility methods with test doubles. No Forge launch or world access."""

from pathlib import Path
import shutil
import subprocess
import tempfile


ROOT = Path(__file__).resolve().parents[3]
BASE = ROOT / "src/main/java/com/yourname/radaraddon"


def method(source, signature):
    start = source.index(signature)
    depth = 0
    for i in range(source.index("{", start), len(source)):
        depth += (source[i] == "{") - (source[i] == "}")
        if not depth:
            return source[start:i + 1]
    raise ValueError(signature)


ADAPTERS = """
package com.yourname.radaraddon.ai.distant;
import java.util.*;

class CombatCadenceTest {
    static class ServerLevel { long tick; int band; long leased; long getGameTime() { return tick; } }
    static class CombatLease {
        ServerLevel level; int band; long lastWingAssessment; boolean revoked;
        CombatLease(ServerLevel l,int b){level=l;band=b;lastWingAssessment=-1;}
    }
    static class CombatRetention {
        static Map<Long,CombatLease> leases=new HashMap<>();
        static void fleet(ServerLevel l){
            leases.clear();
            for(long id=1;id<=8;id++)leases.put(id,new CombatLease(l,l.band));
        }
        // INSERT_WING_SCHEDULER
        static int cadenceBand(ServerLevel l, long id) { return l.band; }
        static boolean active(ServerLevel l, long id) { return l.leased == id; }
    }
    static class BlockPos { long ship; BlockPos(long id) { ship = id; } }
    static class VS2ReflectionHelper {
        static Object getShipManagingPos(ServerLevel l, BlockPos p) { return p.ship == 0 ? null : p; }
        static long getShipId(Object ship) { return ((BlockPos) ship).ship; }
    }
    static boolean active(long ship, long now) { return ship == 99; } // preexisting sensor lease
    static class Entity {
        long source;
        CompoundTag tag = new CompoundTag();
        CompoundTag getPersistentData() { return tag; }
    }
    static class BreadMissileVsSafety { static long launchShipId(Entity e) { return e.source; } }
    static class CompoundTag extends HashMap<String,Double> {
        boolean contains(String k) { return containsKey(k); }
        double getDouble(String k) { return getOrDefault(k, 0.0); }
    }
    record Vec3(double x, double y, double z) {}
    record AirborneRadarTarget(long shipId, Vec3 pos) {}
    List<AirborneRadarTarget> searchResults = new ArrayList<>();
    List<Long> lockedShipIds = new ArrayList<>();
    boolean isLocked, missileThreatActive;
    int tickCounter, pictures, heartbeats;
    void maybeSyncToClients(ServerLevel l, boolean heartbeat) { pictures++; if (heartbeat) heartbeats++; }
    static int scans;
    static long time(ServerLevel l) { return l.tick; }
    static String world(ServerLevel l) { return "overworld"; }
    static int friends(ServerLevel l, long id) { return ++scans; }
    enum TacticalOrder { CONTINUE, REGROUP }
    record TacticalSample(double ratio, int ammo, double fuel, double range, double speed, double recent, int friends) {}
    static class TacticalBrain {
        static TacticalOrder assess(String w, long id, long t, TacticalSample sample) { return TacticalOrder.CONTINUE; }
    }
    static class TacticalUtility { static TacticalOrder current(String w, long id) { return TacticalOrder.REGROUP; } }
    static class TacticalConfig { static int DISENGAGE_ENTER_AMMO = 0; }
    static class BvrRadarGate { static double SCAN_RANGE = 2500; }
    static class ShipDamageLedger {
        static double damage; static double damageRatio(String w, long id, long tick) { return damage; }
        static double recentMass(String w, long id, long tick) { return damage; }
    }
    static int checked;
    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checked++;
    }
"""

CASES = """
    public static void main(String[] args) {
        CombatCadenceTest radar = new CombatCadenceTest();
        ServerLevel l = new ServerLevel();
        for (int band = 0; band <= 2; band++) {
            l.band = band; CombatRetention.fleet(l); scans = 0;
            int expected = new int[]{8, 2, 1}[band];
            for (int t = 0; t < 80; t++) {
                l.tick = t;
                int before = scans;
                for (long id = 1; id <= 8; id++) {
                    TacticalOrder order = assess(l, id, 2, -1.0);
                    boolean due = band == 0 || t % (band == 1 ? 4 : 8) == id % (band == 1 ? 4 : 8);
                    check(order == (due ? TacticalOrder.CONTINUE : TacticalOrder.REGROUP), "hold prior order");
                }
                check(scans - before == expected, "fleet work spread across ticks");
            }
            radar.pictures = radar.heartbeats = 0;
            for (int t = 1; t <= 80; t++) {
                radar.tickCounter = t; if (t % 10 == 0) radar.periodicPicture(l, 5, 10);
            }
            check(radar.pictures == new int[]{8,4,2}[band], "routine sync");
            check(radar.heartbeats == 2, "keep 40-tick heartbeat");
        }
        for(int band : new int[]{1,2}) {
            l.band=band; CombatRetention.fleet(l); scans=0;
            for(int t=0;t<=80;t+=4){
                l.tick=t;
                assess(l,3,2,-1);
            }
            check(scans==(band==1?20:10), "four-tick caller catches every missed phase");
            l.tick=111;int before=scans;
            assess(l,3,2,-1);assess(l,3,2,-1);
            check(scans==before+1,"long sleep catches up once, no same-tick duplicate");
        }
        l.band = 2; CombatRetention.fleet(l); l.tick = 0; scans = 0;
        assess(l, 3, 1, 300); assess(l, 3, 0, -1);
        ShipDamageLedger.damage = .1; assess(l, 3, 1, -1);
        check(scans == 3, "contact, dry or recent damage gets normal decisions");
        radar.pictures = 0; radar.tickCounter = 10;
        radar.missileThreatActive = true; radar.periodicPicture(l, 5, 10); radar.missileThreatActive = false;
        radar.isLocked = true; radar.periodicPicture(l, 5, 10); radar.isLocked = false;
        radar.lockedShipIds.add(123L); radar.periodicPicture(l, 5, 10);
        check(radar.pictures == 3, "inbound, illuminated, or tracking uses normal picture cadence");

        BlockPos hull = new BlockPos(5);
        l.leased = 5;
        check(coversPos(l, hull), "managed hull with no nearby viewer");
        check(!coversPos(new ServerLevel(), hull), "other dimension");
        l.leased = 0;
        check(!coversPos(l,hull), "release does not silently renew sensor lease");
        check(coversPos(l,new BlockPos(99)), "existing sensor lease");
        check(!coversPos(l,new BlockPos(0)), "ordinary world block");

        Entity e = new Entity();
        Vec3 self = new Vec3(0,100,0), reported = new Vec3(11,12,13);
        radar.searchResults.add(new AirborneRadarTarget(44,reported));
        check(radar.reportedAim(5,self,e,44) == reported, "memory or noisy sensor sample exactly as shown");
        check(radar.reportedAim(5,self,e,123) == null, "live hidden hull not a track");
        check(radar.reportedAim(5,self,e,5) == self, "own-airframe warning");
        e.tag.put("target_x",1.0); e.tag.put("target_y",2.0); e.tag.put("target_z",3.0);
        check(radar.reportedAim(5,self,e,0) == null && radar.reportedAim(0,self,e,0) == null, "unknown author");
        e.source = 8; check(radar.reportedAim(5,self,e,0) == null, "third-party point");
        e.source = 5; check(new Vec3(1,2,3).equals(radar.reportedAim(5,self,e,0)), "own designated point");
        check(radar.reportedAim(5,self,e,123) == null, "raw point must not reveal a ship target");
        e.tag.remove("target_z"); check(radar.reportedAim(5,self,e,0) == null, "incomplete coordinate");
        System.out.println(checked + " cadence, scoped sensor and HUD visibility assertions passed");
    }
}
"""


def main():
    wing = (BASE / "ai/TacticalWing.java").read_text(encoding="utf-8")
    radar = (BASE / "block/entity/AirborneRadarBlockEntity.java").read_text(encoding="utf-8")
    sensor = (BASE / "radar/SensorAiLease.java").read_text(encoding="utf-8")
    scan = method(radar, "private void scanMissiles(")
    assert "long shownTarget = aimPos == null ? 0L : aim;" in scan
    assert "friendly, shownTarget, active, aimPos)" in scan
    assert radar.count("e.periodicPicture(sl,") == 2
    changes = [method(wing, "public static TacticalOrder assess("),
               method(sensor, "public static boolean coversPos("),
               method(radar, "private void periodicPicture("),
               method(radar, "private Vec3 reportedAim(")]
    with tempfile.TemporaryDirectory() as out:
        main_class = Path(out, "CombatCadenceTest.java")
        retention = (BASE / "ai/distant/CombatRetention.java").read_text()
        adapter = ADAPTERS.replace("// INSERT_WING_SCHEDULER", method(retention, "public static boolean assessWing("))
        main_class.write_text(adapter + "\n".join(changes).replace(
            "com.yourname.radaraddon.BreadMissileVsSafety.launchShipId", "BreadMissileVsSafety.launchShipId"
        ) + CASES, encoding="utf-8")
        javac = [shutil.which("javac")] if shutil.which("javac") else ["java", "-m", "jdk.compiler/com.sun.tools.javac.Main"]
        subprocess.run([*javac, "-source", "17", "-target", "17", "-Xlint:-options", "-encoding", "UTF-8", "-d", out,
                        str(BASE / "ai/distant/CombatCadence.java"), str(main_class)], check=True)
        subprocess.run(["java", "-cp", out, "com.yourname.radaraddon.ai.distant.CombatCadenceTest"], check=True)


if __name__ == "__main__":
    main()
