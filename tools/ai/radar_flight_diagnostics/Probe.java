package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.diag.RadarDiagGate;
import com.yourname.radaraddon.diag.RadarDiagWeapons;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.guidance.ir.IrFlightDiagnostics;
import com.yourname.radaraddon.radar.AirborneCaptureState;
import com.yourname.radaraddon.radar.RadarObservation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Executable diagnostic contract checks, not a flight or damage simulation. */
public final class Probe {
    private static final String DIAG = "radaraddon_rf_diag", CUE = "radaraddon_rf_source_target";
    private static final RadarAddonMod.Log LOG = RadarAddonMod.LOGGER;
    private static int checks;

    private static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError(label);
    }
    private static void reset() {
        LOG.lines.clear(); LOG.warnings.clear(); LOG.enabled = true;
        MissileGuidanceSystem.reset(); IrFlightDiagnostics.reset();
        RadarDiagGate.enabled = false; RadarDiagWeapons.calls = 0;
    }
    private static Map<String,Object> last() { return LOG.lines.get(LOG.lines.size() - 1); }
    private static boolean eq(String key, Object value) { return value.equals(last().get(key)); }
    private static double num(String key) { return ((Number) last().get(key)).doubleValue(); }
    private static void at(Entity e, int tick) { e.tickCount = tick; e.world.now = 1000L + tick; }
    private static Entity shot() { return mark(new Entity()); }
    private static Entity mark(Entity e) {
        e.tag.putBoolean(AamDropSafe.NBT_AAM, true);
        e.tag.putInt(RadarGuidanceLink.NBT_KIND, 1);
        e.tag.putLong(CUE, 118L);
        e.tag.putLong("target_ship", 118L);
        e.tag.putString(AamKind.NBT_KIND, AamKind.ARH_FOX3_FAR.name());
        return e;
    }
    private static RadarObservation observation(long target, long tick, byte state) {
        return new RadarObservation(target, tick, state, 4.5f);
    }
    private static void sample(Entity e, int tick, String state, RadarObservation o, double range) {
        at(e, tick);
        RadarFlightDiagnostics.sample(e, AamKind.fromEntity(e), state, 118L, o, range);
    }

    public static void main(String[] args) {
        reset();
        Entity e = new Entity();
        RadarFlightDiagnostics.sample(e, AamKind.ARH_FOX3_FAR, "OK", 118, null, 100);
        RadarFlightDiagnostics.result(e, "hull", 118, 0);
        RadarFlightDiagnostics.ended(e, true);
        RadarFlightDiagnostics.blastSubmitted(e, UUID.randomUUID(), true);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "untagged shot remains silent without ledger");
        e = shot(); e.tag.putBoolean("ai_controlled", true); sample(e, 0, "OK", null, 100);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "AI shot excluded");
        e = shot(); e.tag.putInt(RadarGuidanceLink.NBT_KIND, 2); sample(e, 0, "OK", null, 100);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "ACM receiver excluded");
        e = shot(); e.tag.putInt(RadarGuidanceLink.NBT_KIND, 3); sample(e, 0, "OK", null, 100);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "wingman receiver excluded");
        e = shot(); e.world.client = true; sample(e, 0, "OK", null, 100);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "client excluded");
        e = shot(); LOG.enabled = false; sample(e, 0, "OK", null, 100);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "INFO disabled has no ledger writes");
        LOG.enabled = true; e = shot(); e.tag.putString(AamKind.NBT_KIND, "IR_FOX2");
        sample(e, 0, "OK", null, 100); RadarFlightDiagnostics.result(e, "hull", 118, 0);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG), "IR does not join RF diagnostics");

        reset(); e = shot();
        var gameplay = Map.copyOf(e.tag.data);
        RadarObservation track = observation(118, 1000, AirborneCaptureState.TRACKING);
        for (int i = 0; i <= 60; i++) sample(e, i, "OK", track, 500);
        check(LOG.lines.size() == 4, "stable state has first plus every 20 ticks");
        check(LOG.lines.stream().map(row -> row.get("age")).toList().equals(List.of(0,20,40,60)), "cadence uses entity age");
        check(eq("entity", e.id) && eq("uuid", e.uuid), "full projectile identity in every sample");
        check(eq("kind", "ARH_FOX3_FAR") && eq("cueShip", 118L) && eq("currentShip", 118L), "actual kind and cue/current distinct fields");
        check(eq("observedShip", 118L) && eq("observationState", "TRACKING") && num("observationAgeTicks") == 60, "repeated estimate does not renew observation age");
        check(eq("stateSource", "provided") && num("stateAgeTicks") == 0 && num("range") == 500, "provided sample semantics");
        var gameplayAfter = e.tag.data;
        check(gameplayAfter.size() == gameplay.size() + 1 && gameplay.entrySet().stream().allMatch(x -> x.getValue().equals(gameplayAfter.get(x.getKey()))), "only diagnostic subtree is written");

        sample(e, 61, "OK", observation(118,1000,AirborneCaptureState.MEMORY), 550);
        check(LOG.lines.size() == 5 && eq("observationState", "MEMORY") && num("observationAgeTicks") == 61, "memory transition immediate and stale clock retained");
        RadarFlightDiagnostics.waiting(e, AamKind.ARH_FOX3_FAR, "no_observation", 118);
        check(eq("observationState", "none") && eq("observationAgeTicks", "unknown") && Double.isNaN(num("range")), "waiting cannot masquerade as a fresh old observation");
        at(e,62); RadarFlightDiagnostics.sample(e,AamKind.ARH_FOX3_FAR,"OK",72,observation(72,1062,AirborneCaptureState.TRACKING),80);
        check(eq("cueShip",118L) && eq("currentShip",72L) && eq("observedShip",72L), "target switch does not rewrite cue");
        at(e,63); RadarFlightDiagnostics.sample(e,AamKind.SARH_FOX1,"OK",72,observation(72,1065,AirborneCaptureState.TRACKING),Double.POSITIVE_INFINITY);
        check(eq("kind","SARH_FOX1") && eq("observationAgeTicks","unknown") && Double.isNaN(num("range")), "future timestamps and nonfinite range remain unknown");

        reset(); e = shot();
        for (int i = 0; i < 200; i++) sample(e, i, "STATE_" + i, track, 100);
        check(LOG.lines.size() == RadarFlightDiagnostics.MAX_PROCESS_LINES, "state churn obeys hard process cap");
        at(e,201); RadarFlightDiagnostics.result(e,"aam_radar_hull_proximity",118,Double.NaN);
        check(LOG.lines.size() == 33 && eq("stage","fuze_attempt") && eq("terminalStarted","unknown"), "one reserved fuze attempt is not detonation success");
        check(eq("stateSource","cached") && num("stateAgeTicks") == 170 && Double.isNaN(num("resultHullDistance")), "old snapshot and unavailable hull distance are explicit");
        RadarFlightDiagnostics.result(e,"second",118,1);
        RadarFlightDiagnostics.ended(e,false);
        check(LOG.lines.size() == 33, "repeat trigger and declined end cannot evade exhausted quota");
        RadarFlightDiagnostics.ended(e,true);
        check(LOG.lines.size() == 34 && eq("terminalStarted",true) && eq("alive",true), "reserved marker record does not claim removal or damage");
        UUID blast = new UUID(88,99);
        RadarFlightDiagnostics.blastSubmitted(e,blast,true);
        check(LOG.lines.size() == 35 && eq("blastId",blast) && eq("submitted",true) && eq("reason","job_accepted"), "native blast joins by full UUID and means queue acceptance");
        RadarFlightDiagnostics.ended(e,true); RadarFlightDiagnostics.blastSubmitted(e,blast,true);
        sample(e,300,"LATE",track,20);
        check(LOG.lines.size() == 35, "all three reserved events deduplicate");
        Entity reloaded = shot(); reloaded.uuid = e.uuid; reloaded.tag = e.tag.copy();
        sample(reloaded,0,"RELOADED",track,20); RadarFlightDiagnostics.result(reloaded,"again",118,0);
        RadarFlightDiagnostics.ended(reloaded,true); RadarFlightDiagnostics.blastSubmitted(reloaded,blast,true);
        check(LOG.lines.size() == 35, "NBT roundtrip and age reset preserve ceiling without a static cache");

        reset(); e = shot();
        for(int i=0;i<41;i++){at(e,i);RadarFlightDiagnostics.ended(e,false);}
        check(LOG.lines.size() == 3 && eq("stage","declined_attempt"), "live declined terminal attempts are periodically bounded");
        RadarFlightDiagnostics.ended(e,true);
        check(LOG.lines.size() == 4 && eq("stage","end"), "later accepted marker retains reserved record");

        reset(); e=shot(); at(e,1);
        RadarFlightDiagnostics.blastSubmitted(e,blast,false);
        RadarFlightDiagnostics.blastSubmitted(e,blast,false);
        check(LOG.lines.size()==1 && eq("reason","job_declined"), "failed submission throttles without consuming acceptance record");
        RadarFlightDiagnostics.blastSubmitted(e,blast,true);
        check(LOG.lines.size()==2 && eq("submitted",true) && eq("stateSource","unknown"), "native impact without prior sample remains attributable and unknown");
        check(eq("uuid",e.uuid) && eq("kind","ARH_FOX3_FAR") && eq("currentShip","unknown"), "native-only record never invents current target");

        reset(); e=shot(); e.alive=false; e.removed=true;
        RadarFlightDiagnostics.ended(e,false);
        check(eq("stage","end") && eq("terminalStarted",false) && eq("removed",true), "removal without marker is not labelled a detonation");
        e=shot(); e.tag.putString(AamKind.NBT_KIND,"ARH_FOX3_MED"); RadarFlightDiagnostics.result(e,"probe",118,Double.NaN);
        check(eq("kind","SARH_FOX1"), "native record uses actual AamKind mapping rather than raw enum tag");
        reset(); e=mark(new Groundmissile2Fixture());
        RadarFlightDiagnostics.result(e,"probe",118,0); RadarFlightDiagnostics.ended(e,true);
        check(LOG.lines.isEmpty() && "ARH_FOX3_FAR".equals(e.tag.getString(AamKind.NBT_KIND)), "diagnostics never invoke kind-cleanup mutation for VLS");

        // The new early-return overload resolves kinds only after the non-mutating eligibility/VLS guards.
        var vlsBefore = Map.copyOf(e.tag.data);
        RadarFlightDiagnostics.waiting(e,"no_observation",118);
        check(LOG.lines.isEmpty() && e.tag.data.equals(vlsBefore), "marked VLS waiting does not call mutating fromEntity or create ledger");
        e = new Groundmissile2Fixture(); e.tag.putString(AamKind.NBT_KIND,"SARH_FOX1");
        RadarFlightDiagnostics.waiting(e,"no_observation",118);
        check(LOG.lines.isEmpty() && "SARH_FOX1".equals(e.tag.getString(AamKind.NBT_KIND)) && !e.tag.contains(DIAG), "unrelated unmarked VLS early return leaves original kind intact");
        RadarFlightDiagnostics.waiting(null,"no_observation",118);
        check(LOG.lines.isEmpty(), "null early return remains a no-op");
        e = shot(); e.tag.putString(AamKind.NBT_KIND,"ARH_FOX3_MED"); at(e,12);
        RadarFlightDiagnostics.waiting(e,"active_reacquisition",118);
        check(eq("kind","SARH_FOX1") && eq("state","waiting:active_reacquisition")
                && eq("observationAgeTicks","unknown") && eq("cueShip",118L), "positive waiting overload resolves real kind without inventing observations");

        UUID source=new UUID(11,12),owner=new UUID(22,23),event=new UUID(33,34);
        String traceLine=NativeTraceFixture.line(new NativeTraceFixture.Request(event,source,owner));
        check(traceLine.contains("sourceUuid="+source) && traceLine.contains("blastId="+event), "damage result retains full source and event UUIDs");
        check(!traceLine.contains(owner.toString()), "projectile identity is never replaced with kill-credit owner");
        check(NativeTraceFixture.line(new NativeTraceFixture.Request(event,null,owner)).endsWith("sourceUuid=none"), "null source is not guessed from owner");

        // Production explodeNow + terminalBegan run unchanged. Only the actual explosion procedure is simulated.
        for (int mode : new int[]{1,2}) {
            reset(); e = shot(); at(e,15); MissileGuidanceSystem.mode = mode;
            MissileGuidanceSystem.explodeNow(e,e.world);
            check(MissileGuidanceSystem.attempts == 1 && eq("stage","end") && eq("terminalStarted",true)
                    && eq("_boundaryReturned",true), "real explodeNow observes accepted marker after boundary return mode="+mode);
            check(eq("uuid",e.uuid) && eq("alive",true) && eq("removed",false), "accepted diagnostic uses projectile identity without assuming damage/removal mode="+mode);
            check(IrFlightDiagnostics.calls == 1 && IrFlightDiagnostics.source == e && IrFlightDiagnostics.started
                    && IrFlightDiagnostics.boundaryReturned, "existing IR callback still sees accepted returned marker mode="+mode);
            MissileGuidanceSystem.explodeNow(e,e.world);
            check(LOG.lines.size() == 1 && MissileGuidanceSystem.attempts == 2 && IrFlightDiagnostics.calls == 2,
                    "RF end deduplication does not suppress original explosion entry or IR callback mode="+mode);
        }

        reset(); e = shot(); at(e,15);
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(eq("stage","declined_attempt") && eq("terminalStarted",false) && eq("_boundaryReturned",true)
                && eq("alive",true), "real declined return is observed after boundary without closing flight");
        check(IrFlightDiagnostics.calls == 1 && !IrFlightDiagnostics.started && IrFlightDiagnostics.boundaryReturned,
                "IR callback remains after declined return");
        at(e,16); MissileGuidanceSystem.explodeNow(e,e.world);
        check(LOG.lines.size() == 1 && MissileGuidanceSystem.attempts == 2, "integration retry throttles only diagnostics");
        MissileGuidanceSystem.mode = 1; at(e,17); MissileGuidanceSystem.explodeNow(e,e.world);
        check(LOG.lines.size() == 2 && eq("stage","end") && eq("terminalStarted",true)
                && IrFlightDiagnostics.calls == 3 && IrFlightDiagnostics.started, "declined attempt leaves later accepted end and IR callback observable");

        reset(); e = shot(); MissileGuidanceSystem.mode = 3;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(eq("stage","end") && eq("terminalStarted",false) && eq("removed",true) && eq("_boundaryReturned",true),
                "real callback preserves removal-only result without inventing terminal marker");
        reset(); MissileGuidanceSystem.explodeNow(null,new net.minecraft.server.level.ServerLevel());
        check(MissileGuidanceSystem.attempts == 1 && LOG.lines.isEmpty() && IrFlightDiagnostics.calls == 0,
                "real null guards preserve original boundary entry without callbacks");
        reset(); e = shot(); MissileGuidanceSystem.mode = 4; boolean failed = false;
        try { MissileGuidanceSystem.explodeNow(e,e.world); } catch (IllegalStateException expected) { failed = true; }
        check(failed && MissileGuidanceSystem.attempts == 1 && LOG.lines.isEmpty() && IrFlightDiagnostics.calls == 0,
                "neither callback fabricates completion if detonation boundary throws");
        reset(); e = shot(); e.tag.putString(AamKind.NBT_KIND,"IR_FOX2"); MissileGuidanceSystem.mode = 1;
        MissileGuidanceSystem.explodeNow(e,e.world);
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG) && IrFlightDiagnostics.calls == 1
                && IrFlightDiagnostics.started && IrFlightDiagnostics.source == e, "IR shot retains original callback and no RF ledger");

        // Production logMissileDetonate executes its real result call and its existing warning/legacy diagnostic.
        reset(); e = shot(); at(e,35); e.pos = new Vec3(10,0,0); e.velocity = new Vec3(3,0,0);
        RadarDiagGate.enabled = true;
        MissileGuidanceSystem.logDetonateForTest(e,"aam_radar_hull_proximity",new Vec3(2,0,0),Vec3.ZERO,2,2,2,118);
        check(eq("stage","fuze_attempt") && eq("reason","aam_radar_hull_proximity") && eq("resultTarget",118L)
                && eq("uuid",e.uuid), "real logMissileDetonate calls bounded result with source, reason and target");
        check(Double.isNaN(num("resultHullDistance")) && eq("terminalStarted","unknown")
                && MissileGuidanceSystem.attempts == 0, "AABB distance is not relabelled hull measurement or detonation success");
        Object[] warning = LOG.warnings.get(0);
        check(LOG.warnings.size() == 1 && "9.00".equals(warning[warning.length-2]) && RadarDiagWeapons.calls == 1
                && RadarDiagWeapons.surface == 9.0, "real existing warning and opt-in legacy probe retain computed AABB distance");
        MissileGuidanceSystem.logDetonateForTest(e,"aam_voxel_contact",new Vec3(2,0,0),Vec3.ZERO,2,2,2,118);
        check(LOG.lines.size() == 1 && LOG.warnings.size() == 2 && RadarDiagWeapons.calls == 2,
                "bounded RF attempt does not suppress existing warning/legacy diagnostic on retry");
        MissileGuidanceSystem.mode = 2; MissileGuidanceSystem.explodeNow(e,e.world);
        check(LOG.lines.size() == 2 && eq("stage","end") && eq("uuid",e.uuid) && eq("terminalStarted",true),
                "real result-to-end chain remains uniquely attributable");
        System.out.println("Radar flight diagnostics: "+checks+" checks passed.");
        System.out.println("Production MGS explodeNow/terminalBegan: accepted markers, declined retry, removal-only, null, exception and IR callback checks passed.");
        System.out.println("Production logMissileDetonate: bounded result, target/UUID, unknown hull distance and unchanged legacy diagnostics checks passed.");
        System.out.println("Native trace source/owner separation and waiting overload non-mutating VLS exclusions passed.");
        System.out.println("Scope: actual extracted methods with a simulated detonation boundary; no Forge flight/hit/damage simulation.");
    }
}
