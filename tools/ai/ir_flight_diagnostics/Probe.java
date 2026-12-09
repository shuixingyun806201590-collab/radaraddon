package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.guidance.aam.IrLaunchCueService;
import com.yourname.radaraddon.guidance.aam.IrShotTrace;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;

import java.util.List;
import java.util.Map;

/** Executable diagnostic behavior checks. No flight, scene-scan, ship, damage or terrain substitutes exist. */
public final class Probe {
    private static int checks;
    private static final Vec3 VELOCITY = new Vec3(0, 0, 5);
    private static final RadarAddonMod.Log LOG = RadarAddonMod.LOGGER;

    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static void reset() {
        IrFlightDiagnostics.clear();
        LOG.info.clear(); LOG.debug.clear(); LOG.infoEnabled = true; LOG.debugEnabled = false;
    }
    private static Entity shot(long id) {
        Entity e = new Entity();
        e.tag.putLong(IrLaunchCueService.NBT_SHOT, id);
        e.tag.putLong(IrSeekerFlight.NBT_CUE_SHIP, 77);
        return e;
    }
    private static IrSeekerState seeker() {
        IrSeekerState s = new IrSeekerState();
        s.axis = new Vec3(1, 0, 0);
        s.aimDir = new Vec3(0, 0, 1);
        return s;
    }
    private static void at(Entity e, int age) { e.tickCount = age; e.world.now = 1000 + age; }
    private static Map<String,Object> last() { return LOG.info.get(LOG.info.size() - 1); }
    private static boolean eq(String field, Object value) { return value.equals(last().get(field)); }
    private static double number(String field) { return ((Number) last().get(field)).doubleValue(); }
    private static int cached() throws Exception {
        var field = IrFlightDiagnostics.class.getDeclaredField("FLIGHTS");
        field.setAccessible(true);
        return ((Map<?,?>) field.get(null)).size();
    }
    private static long lines(long shot) {
        return LOG.info.stream().filter(row -> Long.valueOf(shot).equals(row.get("shot"))).count();
    }
    private static void sample(Entity e, IrSeekerState s, int age) {
        at(e, age); IrFlightDiagnostics.sample(e, s, VELOCITY);
    }

    public static void main(String[] args) throws Exception {
        reset();
        Entity e = new Entity(); e.forbidHeavyReads = true;
        IrSeekerState s = seeker();
        for (int i = 0; i < 1000; i++) IrFlightDiagnostics.sample(e, s, VELOCITY);
        IrFlightDiagnostics.waiting(e, "freefall");
        IrFlightDiagnostics.result(e, "direct_voxel", s, 77, 0);
        IrFlightDiagnostics.ended(e, true);
        check(LOG.info.isEmpty() && LOG.debug.isEmpty() && cached() == 0, "untagged/debug-off has no records");
        check(e.heavyReads == 0 && e.tag.writes == 0, "untagged/debug-off has no entity/world reads or writes");
        e = shot(1); e.forbidHeavyReads = true; LOG.infoEnabled = false;
        int writes = e.tag.writes;
        IrFlightDiagnostics.sample(e, s, VELOCITY);
        check(cached() == 0 && e.heavyReads == 0 && e.tag.writes == writes, "INFO-disabled skips state and world");
        LOG.infoEnabled = true; e.forbidHeavyReads = false; e.world.client = true;
        IrFlightDiagnostics.sample(e, s, VELOCITY);
        check(cached() == 0 && e.tag.writes == writes, "client does not emit automatic server diagnostics");

        reset();
        e = new Entity(); e.tag.putBoolean("ai_controlled", true); LOG.debugEnabled = true;
        for (int i = 1; i <= 220; i++) sample(e, s, i);
        check(LOG.debug.size() == 15 && LOG.info.isEmpty() && cached() == 0, "legacy AI DEBUG cadence unchanged");
        check(LOG.debug.get(5).get("age").equals(20) && LOG.debug.get(14).get("age").equals(200), "legacy DEBUG age bounds");
        e = new Entity(); e.tag.putBoolean("radaraddon_manpads", true); sample(e, s, 20);
        check(LOG.debug.size() == 16, "legacy MANPADS DEBUG remains");
        e = new Entity(); sample(e, s, 20);
        check(LOG.debug.size() == 16, "ordinary untagged missile still quiet");

        reset(); e = shot(2); s = seeker();
        for (int i = 0; i <= 60; i++) sample(e, s, i);
        check(LOG.info.size() == 4, "steady state emits first and every 20 ticks");
        check(LOG.info.stream().map(row -> row.get("age")).toList().equals(List.of(0,20,40,60)), "exact periodic cadence");
        check(e.world.timeReads == 4, "silent samples do not query game clock");
        check(eq("state", "SEARCH") && eq("stateSource", "provided") && Double.isNaN(number("observedRange")), "search has no measured range");
        check(number("speedBps") == 100 && Math.abs(number("axisVelocityDeg") - 90) < 1e-8, "world speed and head-axis angle, not aim angle");

        s.outcome = IrSeekerStep.TRACK; s.locked = true; s.key = "ship:77";
        s.fuzeShip = 77; s.aimRange = 642; s.minDist = 12; s.lastStep = 1061;
        sample(e, s, 61);
        check(LOG.info.size() == 5 && eq("state", "TRACK") && eq("lock", true), "state and lock transition immediate");
        check(number("observedRange") == 642 && number("minHull") == 12 && number("lastTrackAgeTicks") == 0, "TRACK observation fields");
        s.key = "ship:88"; s.fuzeShip = 88; s.lastStep = 1062;
        sample(e, s, 62);
        check(LOG.info.size() == 6 && eq("heatKey", "ship:88"), "target switch immediate");
        e.tag.putLong(IrSeekerFlight.NBT_CUE_SHIP, 99); sample(e, s, 63);
        check(LOG.info.size() == 7 && eq("cueShip", 99L), "cue change immediate");
        s.outcome = IrSeekerStep.MEMORY; s.lastStep = 1070; s.aimRange = 999;
        sample(e, s, 70);
        check(eq("state", "MEMORY") && number("observedRange") == 642, "MEMORY cannot replace the last measured range");
        check(number("observationAgeTicks") == 8 && number("lastTrackAgeTicks") == 8, "MEMORY sample does not renew TRACK age");
        s.outcome = IrSeekerStep.LOST; s.key = ""; s.locked = false; s.trackPoint = null; s.fuzeShip = 0; s.minDist = 1;
        sample(e, s, 71);
        check(number("lastTrackAgeTicks") == 9 && eq("observedHeatKey", "ship:88"), "last observation identity and TRACK age survive LOST");
        check(Double.isNaN(number("minHull")), "living/campaign surface distance never labelled hull measurement");

        reset(); e = shot(3);
        for (int i = 0; i < 20; i++) { at(e, i); IrFlightDiagnostics.waiting(e, "freefall"); }
        check(LOG.info.size() == 1 && eq("stage", "waiting") && eq("stateSource", "unknown"), "early waiting logs once and retains unknowns");
        check(eq("state", "unknown") && eq("lock", "unknown") && Double.isNaN(number("speedBps")), "waiting does not invent flight data");
        IrFlightDiagnostics.waiting(e, "rail");
        check(LOG.info.size() == 2 && eq("reason", "rail"), "waiting phase change immediate");
        s = seeker(); sample(e, s, 20);
        check(LOG.info.size() == 3 && eq("stage", "sample"), "waiting to active sample immediate");

        reset(); e = shot(4); s = seeker();
        sample(e, s, 0);
        IrFlightDiagnostics.result(e, "direct_voxel", s, 77, 0);
        check(eq("stage", "fuze_trigger") && eq("reason", "direct_voxel") && eq("terminalStarted", "unknown"), "fuze trigger does not claim detonation");
        check(eq("resultTarget", 77L) && number("resultHullDistance") == 0, "caller fuze evidence preserved");
        IrFlightDiagnostics.result(e, "hull", s, 77, 2);
        check(LOG.info.size() == 2, "fuze attempt deduplicated");
        IrFlightDiagnostics.ended(e, false);
        check(eq("stage", "declined_attempt") && eq("alive", true), "declined detonation remains nonterminal");
        for (int i = 1; i < 20; i++) { at(e, i); IrFlightDiagnostics.ended(e, false); }
        check(LOG.info.size() == 3, "repeated declined attempts throttled");
        at(e,20); IrFlightDiagnostics.ended(e, false);
        check(LOG.info.size() == 4, "declined attempts reuse periodic process budget");
        sample(e, s, 21);
        check(LOG.info.size() == 5 && eq("stage", "sample"), "flight sampling survives a declined trigger");
        at(e,22); IrFlightDiagnostics.ended(e, true);
        check(eq("stage", "end") && eq("terminalStarted", true) && eq("alive", true) && eq("removed", false), "end says marker started while entity can still be alive");
        check(eq("stateSource", "cached") && number("stateAgeTicks") == 1, "end explicitly labels cached snapshot age");
        IrFlightDiagnostics.ended(e, true); sample(e, s, 40); IrFlightDiagnostics.waiting(e, "dud");
        check(LOG.info.size() == 6, "end deduplicates and closes process records");

        reset(); e = shot(5); s = seeker();
        for (int i = 0; i < 100; i++) { s.outcome = i % 2; s.key = "ship:" + i; s.lastStep = 1000+i; sample(e,s,i); }
        check(lines(5) == 32, "state churn cannot exceed 32 process lines");
        IrFlightDiagnostics.result(e,"swept",s,77,1.25);
        check(lines(5) == 33 && eq("reason", "swept"), "trigger reserved beyond process ceiling");
        IrFlightDiagnostics.ended(e,false);
        check(lines(5) == 33, "declined attempt cannot exceed process ceiling");
        IrFlightDiagnostics.ended(e,true);
        check(lines(5) == 34, "end reserved beyond process and trigger ceilings");

        reset(); e = shot(6); s = seeker();
        for (int i=0;i<32;i++) {s.key="ship:"+i;sample(e,s,i);}
        for (int i=0;i<IrFlightDiagnostics.MAX_CACHED_SHOTS;i++) sample(shot(1000+i),s,0);
        check(cached() == IrFlightDiagnostics.MAX_CACHED_SHOTS, "cache hard bounded");
        sample(e,s,100);
        check(lines(6) == 32 && cached() == IrFlightDiagnostics.MAX_CACHED_SHOTS, "eviction cannot reset per-shot quota");
        IrFlightDiagnostics.result(e,"pass",s,77,2.5);
        IrFlightDiagnostics.clear();
        IrFlightDiagnostics.result(e,"pass",s,77,2.5);
        check(lines(6) == 33, "cache clear cannot duplicate trigger");
        IrFlightDiagnostics.ended(e,true);
        IrFlightDiagnostics.clear(); IrFlightDiagnostics.ended(e,true);
        check(lines(6) == 34, "cache clear cannot duplicate end");

        reset(); e = shot(7); sample(e,seeker(),0);
        IrShotTrace.setEnabled(false);
        check(cached() == 1, "manual trace switch cannot disable automatic flight cache");
        IrShotTrace.onUnload(new LevelEvent.Unload());
        check(cached() == 0, "actual world-unload entry clears cache");
        sample(e,seeker(),1); IrShotTrace.onStop(new ServerStoppingEvent());
        check(cached() == 0, "actual stop entry clears cache");
        for (var field : IrFlightDiagState.class.getDeclaredFields())
            check(field.getType().isPrimitive() || field.getType() == String.class, "snapshot contains primitive/string only: "+field.getName());

        reset(); e=shot(8);
        IrFlightDiagnostics.ended(e,true);
        check(LOG.info.size()==1 && eq("stage","end") && eq("stateSource","unknown"), "generic termination without prior samples remains visible");
        check(eq("fuzeShip","unknown") && Double.isNaN(number("observedRange")) && Double.isNaN(number("minHull")), "generic termination unknowns explicit");
        e=shot(9); e.alive=false; e.removed=true;
        IrFlightDiagnostics.ended(e,false);
        check(eq("stage","end") && eq("terminalStarted",false) && eq("removed",true), "removed entity end does not fabricate terminal flag");

        reset(); e=shot(10); s=seeker(); s.fuzeShip=77; s.minDist=Double.MAX_VALUE;
        s.axis=Vec3.ZERO; sample(e,s,0);
        check(Double.isNaN(number("minHull")) && Double.isNaN(number("axisVelocityDeg")), "unmeasured hull and absent axis are NaN");
        s.key="ship:modified_without_sampling"; at(e,5);
        IrFlightDiagnostics.result(e,"unknown_contact",null,0,Double.NaN);
        check(eq("heatKey","none") && eq("stateSource","cached") && number("stateAgeTicks")==5, "cache holds values, not mutable seeker references");
        check(Double.isNaN(number("resultHullDistance")), "unmeasured trigger range remains NaN");

        reset(); e=shot(11);
        MissileGuidanceSystem.mode=0; MissileGuidanceSystem.attempts=0;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(MissileGuidanceSystem.attempts==1 && eq("stage","declined_attempt") && eq("terminalStarted",false),
                "actual explodeNow records a declined boundary call without ending the shot");
        at(e,1); MissileGuidanceSystem.mode=1;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(MissileGuidanceSystem.attempts==2 && LOG.info.size()==2 && eq("stage","end") && eq("terminalStarted",true),
                "actual explodeNow calls detonation before diagnostics and allows a later accepted end");
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(MissileGuidanceSystem.attempts==3 && LOG.info.size()==2, "actual repeated explode entry preserves terminal deduplication");
        e=shot(12); MissileGuidanceSystem.mode=2;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(eq("stage","end") && eq("terminalStarted",true), "actual terminalBegan accepts the existing AAM detonation gate");
        e=shot(13); MissileGuidanceSystem.mode=3;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(eq("stage","end") && eq("terminalStarted",false) && eq("removed",true),
                "actual entry distinguishes removal from the terminal marker");
        int beforeNull=LOG.info.size();
        MissileGuidanceSystem.explodeNow(null,e.world);
        check(LOG.info.size()==beforeNull && MissileGuidanceSystem.attempts==6, "actual null entry never calls diagnostics with a null shot");
        System.out.println("PASS IR flight diagnostics " + checks + " checks; real diagnostics, cleanup and state classes compiled");
    }
}
