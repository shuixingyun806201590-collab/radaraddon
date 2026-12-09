package com.yourname.radaraddon.guidance.aam;

import com.yourname.radaraddon.AamDropSafe;
import com.yourname.radaraddon.MissileGuidanceSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.diag.RadarDiagGate;
import com.yourname.radaraddon.diag.RadarDiagWeapons;
import com.yourname.radaraddon.flight.FlightPublisher;
import com.yourname.radaraddon.guidance.GuidanceContract;
import com.yourname.radaraddon.guidance.RadarGuidanceLink;
import com.yourname.radaraddon.guidance.SeekerGLimit;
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
        LOG.lines.clear(); LOG.warnings.clear(); LOG.enabled = true; LOG.watch = null;
        MissileGuidanceSystem.reset(); IrFlightDiagnostics.reset();
        FlightPublisher.reset();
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

    private static void control(Entity e, String reason) {
        RadarFlightDiagnostics.controlExit(e, reason, 118L, new Vec3(100,200,300), new Vec3(3,4,0),
                new Vec3(100,250,300), new Vec3(0,20,0), Math.PI/3, Math.PI/2, 200);
    }

    private static Entity ownedShot() {
        Entity e=shot();
        e.tag.putLong("ai_target_ship",72L);
        e.tag.putString("target","fixture_target");
        e.tag.putBoolean("radaraddon_guided",true);
        e.tag.putBoolean(GuidanceContract.NBT_OWNS,true);
        e.tag.put(GuidanceContract.NBT_CONTRACT,new net.minecraft.nbt.CompoundTag());
        return e;
    }
    private static boolean guidanceCleared(Entity e) {
        return SeekerGLimit.overshot(e) && !e.tag.contains("target_ship")
                && !e.tag.contains("ai_target_ship") && !e.tag.contains("target")
                && !e.tag.getBoolean("radaraddon_guided") && !e.tag.getBoolean(GuidanceContract.NBT_OWNS)
                && !e.tag.contains(GuidanceContract.NBT_CONTRACT);
    }
    private static String reject(Entity e,long passId) {
        return MissileGuidanceSystem.recoverForTest(e,passId,new Vec3(100,200,300),new Vec3(15,0,0),
                new Vec3(-10,200,300),Vec3.ZERO,Math.PI,200,110);
    }

    private static void controlIntegrationChecks() {
        // Real markOvershoot, including its AI IR exemption and all target/contract clears.
        reset();Entity e=ownedShot();LOG.watch=e;
        SeekerGLimit.markOvershoot(e);
        check(LOG.lines.size()==1 && eq("stage","control_exit") && eq("reason","overshoot_mark")
                && eq("uuid",e.uuid) && eq("currentShip",118L),"actual marker emits identifiable central fallback");
        check(eq("_targetAtEmit",118L) && eq("_overshotAtEmit",false) && eq("_guidedAtEmit",true)
                && eq("_ownsAtEmit",true) && eq("_contractAtEmit",true),
                "actual marker records fallback before overshoot flag and all guidance clears");
        check(guidanceCleared(e) && e.alive && !e.removed && !e.tag.getCompound(DIAG).getBoolean("end")
                && FlightPublisher.calls==0,"marker preserves original clear behavior without inventing termination or hold");
        check(Double.isNaN(num("range")) && Double.isNaN(num("speedMps"))
                && e.positionReads==0 && e.velocityReads==0,"actual fallback leaves world kinematics unknown without querying entity");
        SeekerGLimit.markOvershoot(e);
        check(LOG.lines.size()==1,"actual repeated marker cannot duplicate fallback after targets were cleared");

        reset();e=ownedShot();e.tag.putBoolean("ai_controlled",true);e.tag.putString(AamKind.NBT_KIND,"IR_FOX2");
        var before=Map.copyOf(e.tag.data);SeekerGLimit.markOvershoot(e);
        check(LOG.lines.isEmpty() && before.equals(e.tag.data),"actual AI IR marker exemption preserves all original guidance state");
        for(boolean ai:new boolean[]{false,true}){
            reset();e=ownedShot();e.tag.putBoolean("ai_controlled",ai);
            if(!ai)e.tag.putString(AamKind.NBT_KIND,"IR_FOX2");
            SeekerGLimit.markOvershoot(e);
            check(LOG.lines.isEmpty() && !e.tag.contains(DIAG) && guidanceCleared(e),
                    "actual marker still clears excluded "+(ai?"AI radar":"player IR")+" without RF diagnostics");
        }
        reset();SeekerGLimit.markOvershoot(null);
        check(LOG.lines.isEmpty(),"actual null marker remains a no-op");

        // Execute the exact MGS rejection block with real AamRecover and the shared marker above.
        reset();e=ownedShot();sample(e,128,"OK",observation(118,1128,AirborneCaptureState.TRACKING),197.7);
        at(e,129);LOG.watch=e;
        String outcome=reject(e,118);
        check(outcome==null && FlightPublisher.calls==1 && FlightPublisher.source==e && guidanceCleared(e),
                "actual recovery rejection still marks, clears, holds and returns without continuing guidance");
        check(LOG.lines.size()==2 && eq("reason","recover_rejected") && eq("currentShip",118L)
                && eq("uuid",e.uuid),"actual detailed rejection suppresses central fallback and preserves target identity");
        check(eq("_targetAtEmit",118L) && eq("_overshotAtEmit",false) && eq("_guidedAtEmit",true)
                && eq("_ownsAtEmit",true) && eq("_contractAtEmit",true) && eq("_holdsAtEmit",0),
                "actual detailed event precedes target/contract clearing and hold");
        check(num("posX")==100 && num("aimX")==-10 && num("range")==110 && num("speedMps")==300
                && num("closingMps")==-300 && num("targetSpeedMps")==0 && num("losDeg")==180
                && num("limitDeg")==90 && num("availableAccelMps2")==200 && num("turnRadius")==450,
                "actual MGS argument wiring preserves world geometry, velocity units and acceleration threshold");
        check(eq("stateSource","cached") && num("stateAgeTicks")==1
                && !e.tag.getCompound(DIAG).getBoolean("end") && e.alive && !e.removed
                && e.positionReads==0 && e.velocityReads==0 && IrFlightDiagnostics.calls==0,
                "actual rejection refreshes no observation, assumes no hit and adds no entity kinematics or IR callback");

        reset();e=ownedShot();e.tag.remove("target_ship");reject(e,72);
        check(LOG.lines.size()==1 && eq("reason","recover_rejected") && eq("currentShip",72L)
                && eq("cueShip",118L),"actual MGS detailed event uses existing passId separately from launch cue");
        reset();e=ownedShot();before=Map.copyOf(e.tag.data);
        outcome=MissileGuidanceSystem.recoverForTest(e,118,new Vec3(100,200,300),new Vec3(15,0,0),
                new Vec3(210,200,300),Vec3.ZERO,0,200,110);
        check("continue".equals(outcome) && LOG.lines.isEmpty() && FlightPublisher.calls==0
                && before.equals(e.tag.data),"actual allowed forward geometry continues with no diagnostic or guidance mutation");

        reset();e=ownedShot();e.tag.putBoolean("ai_controlled",true);e.tag.putString(AamKind.NBT_KIND,"IR_FOX2");
        before=Map.copyOf(e.tag.data);outcome=reject(e,118);
        check(outcome==null && FlightPublisher.calls==1 && LOG.lines.isEmpty() && before.equals(e.tag.data),
                "actual rejected AI IR retains prior marker exemption and hold behavior without RF ledger");
        for(boolean ai:new boolean[]{false,true}){
            reset();e=ownedShot();e.tag.putBoolean("ai_controlled",ai);
            if(!ai)e.tag.putString(AamKind.NBT_KIND,"IR_FOX2");
            outcome=reject(e,118);
            check(outcome==null && FlightPublisher.calls==1 && guidanceCleared(e)
                    && LOG.lines.isEmpty() && !e.tag.contains(DIAG),
                    "actual rejection keeps excluded "+(ai?"AI radar":"player IR")+" clear/hold behavior without RF event");
        }
        reset();e=ownedShot();
        for(int i=0;i<40;i++)sample(e,i,"STATE_"+i,null,100);
        reject(e,118);
        check(LOG.lines.size()==32 && eq("stage","control_exit") && eq("reason","recover_rejected")
                && guidanceCleared(e) && FlightPublisher.calls==1,
                "actual detailed-plus-fallback chain fits the reserved 32nd process slot and still performs hold");
    }

    private static void controlChecks() {
        reset(); Entity e=shot();
        RadarObservation track=observation(118,1128,AirborneCaptureState.TRACKING);
        sample(e,128,"OK",track,197.7);
        var gameplay=new java.util.LinkedHashMap<>(e.tag.data);gameplay.remove(DIAG);
        at(e,129); e.pos=new Vec3(999,999,999);e.velocity=new Vec3(999,999,999);
        control(e,"recover_rejected");
        check(eq("stage","control_exit") && eq("reason","recover_rejected") && eq("uuid",e.uuid)
                && eq("currentShip",118L) && eq("cueShip",118L), "control decision keeps exact projectile and pre-clear target identity");
        check(num("posX")==100 && num("posY")==200 && num("posZ")==300 && num("aimY")==250,
                "control uses caller world coordinates rather than entity coordinates");
        check(num("velXMps")==60 && num("velYMps")==80 && num("speedMps")==100,
                "missile velocity converts blocks per tick to metres per second exactly once");
        check(num("targetVelYMps")==20 && num("targetSpeedMps")==20 && num("closingMps")==60,
                "target velocity is already metres per second and relative closing uses the same unit");
        check(num("range")==50 && num("availableAccelMps2")==200 && num("turnRadius")==50
                && Math.abs(num("losDeg")-60)<1e-10 && num("limitDeg")==90,
                "reported distance, angle and radius use supplied control thresholds with explicit acceleration units");
        check(eq("stateSource","cached") && num("stateAgeTicks")==1 && eq("state","OK")
                && e.tag.getCompound(DIAG).getLong("measurementTick")==1128,
                "control record does not refresh the old observation or relabel it as new");
        var after=new java.util.LinkedHashMap<>(e.tag.data);after.remove(DIAG);
        check(after.equals(gameplay) && !e.tag.getBoolean("radaraddon_overshoot")
                && !e.tag.getCompound(DIAG).getBoolean("end"), "control logging changes no guidance or terminal state");
        check(e.positionReads==0 && e.velocityReads==0 && e.alive && !e.removed,
                "control logger performs no world kinematics reads or entity mutation");
        int count=LOG.lines.size(); RadarFlightDiagnostics.controlExit(e,"overshoot_mark");
        check(LOG.lines.size()==count,"central fallback cannot duplicate an already detailed control decision");
        Entity reloaded=shot(); reloaded.uuid=e.uuid;reloaded.tag=e.tag.copy();
        at(reloaded,0);control(reloaded,"after_reload");
        check(LOG.lines.size()==count,"control exit dedup survives NBT roundtrip and age reset without cache");

        reset();e=shot();at(e,130);RadarFlightDiagnostics.controlExit(e,"overshoot_mark");
        check(eq("stage","control_exit") && eq("currentShip",118L) && eq("stateSource","unknown")
                && Double.isNaN(num("range")) && Double.isNaN(num("speedMps")) && Double.isNaN(num("posX")),
                "central exit fallback reports known target and unknown world geometry");
        check(e.positionReads==0 && e.velocityReads==0,"central exit never reconstructs VS world coordinates");
        reset();e=shot();e.tag.remove("target_ship");e.tag.putLong("ai_target_ship",72L);
        RadarFlightDiagnostics.controlExit(e,"overshoot_mark");
        check(eq("currentShip",72L) && eq("cueShip",118L),"fallback preserves alternate current target separately from launch cue");
        reset();e=shot();e.tag.remove("target_ship");RadarFlightDiagnostics.controlExit(e,"overshoot_mark");
        check(eq("currentShip",0L),"fallback does not invent current target from launch cue");

        reset();e=shot();RadarFlightDiagnostics.controlExit(e,"invalid_input",118,
                new Vec3(Double.NaN,0,0),new Vec3(Double.POSITIVE_INFINITY,0,0),Vec3.ZERO,
                new Vec3(0,Double.NaN,0),Double.NaN,-1,Double.POSITIVE_INFINITY);
        check(eq("stage","control_exit") && Double.isNaN(num("range")) && Double.isNaN(num("speedMps"))
                && Double.isNaN(num("closingMps")) && Double.isNaN(num("losDeg")) && Double.isNaN(num("limitDeg"))
                && Double.isNaN(num("availableAccelMps2")) && Double.isNaN(num("turnRadius")),
                "nonfinite geometry and invalid thresholds stay explicitly unknown");
        reset();e=shot();RadarFlightDiagnostics.controlExit(e,"zero_range",118,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,Vec3.ZERO,0,0,0);
        check(num("range")==0 && num("speedMps")==0 && Double.isNaN(num("closingMps"))
                && Double.isNaN(num("turnRadius")),"zero range and zero acceleration do not fabricate closing or turn radius");

        reset(); e=shot();
        for(int i=0;i<200;i++)sample(e,i,"FLIGHT_"+i,null,100);
        check(LOG.lines.size()==31,"ordinary process output leaves one of the original 32 slots for control exit");
        control(e,"late_recovery_reject");
        check(LOG.lines.size()==32 && eq("stage","control_exit"),"reserved control event remains visible after ordinary quota exhaustion");
        for(int i=200;i<250;i++){sample(e,i,"FLIGHT_"+i,null,100);control(e,"repeated");}
        check(LOG.lines.size()==32,"control and later process calls cannot exceed original process ceiling");
        reset();e=shot();control(e,"early_recovery_reject");
        for(int i=0;i<200;i++)sample(e,i,"FLIGHT_"+i,null,100);
        check(LOG.lines.size()==32,"an early exit still leaves exactly 31 ordinary process slots");

        reset();e=mark(new Groundmissile2Fixture());var before=Map.copyOf(e.tag.data);
        control(e,"vls");RadarFlightDiagnostics.controlExit(e,"vls_fallback");
        check(LOG.lines.isEmpty() && before.equals(e.tag.data),"both control APIs avoid VLS kind cleanup and diagnostic writes");
        e=shot();e.tag.putString(AamKind.NBT_KIND,"IR_FOX2");control(e,"ir");
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG),"pure IR excluded from new control event");
        e=shot();e.tag.putBoolean("ai_controlled",true);control(e,"ai");
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG),"AI control events remain silent");
        e=shot();e.world.client=true;control(e,"client");
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG),"client control events remain silent");
        e=shot();LOG.enabled=false;control(e,"disabled");
        check(LOG.lines.isEmpty() && !e.tag.contains(DIAG),"disabled INFO adds no control ledger");
        LOG.enabled=true;RadarFlightDiagnostics.controlExit(null,"null");
        check(LOG.lines.isEmpty(),"null central exit is a no-op");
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
        check(LOG.lines.size() == RadarFlightDiagnostics.MAX_ORDINARY_PROCESS_LINES, "state churn reserves one process line for a control exit");
        RadarFlightDiagnostics.controlExit(e,"overshoot_mark");
        check(LOG.lines.size() == RadarFlightDiagnostics.MAX_PROCESS_LINES && eq("stage","control_exit"), "control exit uses reserved process slot without growing cap");
        at(e,201); RadarFlightDiagnostics.result(e,"aam_radar_hull_proximity",118,Double.NaN);
        check(LOG.lines.size() == 33 && eq("stage","fuze_attempt") && eq("terminalStarted","unknown"), "one reserved fuze attempt is not detonation success");
        check(eq("stateSource","cached") && num("stateAgeTicks") == 171 && Double.isNaN(num("resultHullDistance")), "old snapshot and unavailable hull distance are explicit");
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
        controlChecks();
        controlIntegrationChecks();
        System.out.println("Radar flight diagnostics: "+checks+" checks passed.");
        System.out.println("Production MGS explodeNow/terminalBegan: accepted markers, declined retry, removal-only, null, exception and IR callback checks passed.");
        System.out.println("Production logMissileDetonate: bounded result, target/UUID, unknown hull distance and unchanged legacy diagnostics checks passed.");
        System.out.println("Native trace source/owner separation and waiting overload non-mutating VLS exclusions passed.");
        System.out.println("Control exit: caller world kinematics, unit conversion, unknown fallback, no gameplay mutation and original 32-process/35-total limits passed.");
        System.out.println("Production markOvershoot and MGS recovery rejection: pre-clear ordering, detailed/fallback deduplication, units, hold/return, AI/IR behavior and reserved control slot passed.");
        System.out.println("Scope: actual extracted methods/branch and real recovery predicate; detonation/hold/contract boundaries are fixtures, no Forge flight/hit/damage simulation.");
    }
}
