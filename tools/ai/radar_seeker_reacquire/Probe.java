import com.yourname.radaraddon.MgsFlowFixture;
import com.yourname.radaraddon.guidance.*;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

public class Probe {
    private static int checks, failed;
    private static void require(boolean ok, String name) {
        checks++;
        if (!ok) { failed++; System.out.println("FAIL " + name); }
    }
    private static Entity round() {
        return round(new Entity());
    }
    private static Entity round(Entity e) {
        e.tag.putInt(RadarGuidanceLink.NBT_KIND, 1);
        e.tag.putLong("radaraddon_rf_source_target", 118);
        e.tag.putLong("target_ship", 118);
        return e;
    }
    private static RadarObservation observe(Entity e, long tick, RadarSpan span) {
        e.world.now = tick;
        return RadarGuidanceLink.observeSeeker(e.world, e, 118, new RadarFrame(118, span));
    }
    private static void initialCapture(Entity e) {
        RadarObservation first = observe(e, 100, new RadarSpan(100));
        require(first != null && !first.stable(), "one_echo_does_not_confirm");
        RadarObservation locked = observe(e, 103, new RadarSpan(103));
        require(locked != null && locked.stable(), "two_fresh_echoes_capture");
    }
    private static void captureAfterExpiry() {
        Entity e = round();
        initialCapture(e);
        require(observe(e, 263, null) == null, "expired_slot_pruned");
        require(MissileSeekerRuntime.get(e.uuid).seekerTarget == 118, "same_target_identity_survives_prune");
        RadarObservation one = observe(e, 270, new RadarSpan(270));
        require(one != null && !one.stable(), "reacquire_one_echo_insufficient");
        RadarObservation two = observe(e, 273, new RadarSpan(273));
        require(two != null && two.stable(), "same_target_recaptures_after_prune");
        require(two != null && two.measurementTick == 273, "capture_uses_new_measurement_tick");
        require(observe(e, 433, null) == null, "second_expiry_pruned");
        RadarSpan weak = new RadarSpan(440); weak.pd=.3f; weak.margin=.4;
        RadarObservation weakObs = observe(e, 440, weak);
        require(weakObs == null || !weakObs.stable(), "weak_echo_does_not_reconfirm");
        require(observe(e, 450, new RadarSpan(450)) != null, "fresh_reliable_after_weak");
        RadarObservation repeated = observe(e, 450, new RadarSpan(450));
        require(repeated != null && !repeated.stable(), "duplicate_tick_not_two_samples");
        RadarObservation reacquired = observe(e, 453, new RadarSpan(453));
        require(reacquired != null && reacquired.stable(), "repeated_loss_and_reliable_return");
        observe(e, 613, null);
        RadarObservation stale = observe(e, 620, new RadarSpan(453));
        require(stale == null || !stale.usable(), "old_echo_cannot_reanimate_expired_memory");
    }
    private static Entity expiredActive() {
        Entity e=round(); initialCapture(e);
        observe(e,263,null); e.world.now=270;
        MgsFlowFixture.register(e,118); SensorScanOps.queries=0; SensorScanOps.frame=null;
        return e;
    }
    private static void mgsReacquireAndCadence() {
        Entity e=expiredActive();
        require(MgsFlowFixture.tick(e,118)==null,"empty_query_does_not_create_prediction");
        require(SensorScanOps.queries==1,"expired_snap_reaches_actual_RF_query");
        require(MgsFlowFixture.lost(e)==1,"empty_query_advances_lost_counter");
        e.world.now=271; SensorScanOps.frame=new RadarFrame(118,new RadarSpan(271));
        require(MgsFlowFixture.tick(e,118)==null,"rate_limit_does_not_consume_unscheduled_echo");
        e.world.now=272; MgsFlowFixture.tick(e,118);
        require(SensorScanOps.queries==1,"RF_is_not_queried_every_tick");
        e.world.now=273; SensorScanOps.frame=new RadarFrame(118,new RadarSpan(273));
        SharedTargetPredictSnap snap=MgsFlowFixture.tick(e,118);
        require(SensorScanOps.queries==2 && snap!=null,"MGS_recovers_from_real_scheduled_echo");
        require(snap!=null && snap.gameTime()==273 && snap.center().x==400,"new_RF_position_and_clock_reach_guidance");
        RadarObservation first=MissileSeekerRuntime.get(e.uuid).seekerTracks.observation(118,273);
        require(first!=null&&!first.stable(),"first_return_stays_acquiring");
        require(MgsFlowFixture.lost(e)==0,"fresh_prediction_resets_loss_counter");
        require(SensorScanOps.lastTarget==118,"no_target_switch_during_reacquire");
        require(SensorScanOps.lastVelocity!=null&&SensorScanOps.lastVelocity.x==100,"receiver_velocity_converts_bpt_to_mps_once");
        require(SensorScanOps.lastDirection!=null&&SensorScanOps.lastDirection.x==1,"query_uses_current_seeker_direction");
        require(SensorScanOps.lastCone==20&&SensorScanOps.lastRange==16000,"existing_seeker_cone_and_range_retained");
        RadarObservation second=observe(e,276,new RadarSpan(276));
        require(second!=null&&second.stable(),"normal_seeker_loop_confirms_return");
    }
    private static void boundedLoss() {
        Entity e=expiredActive();
        for(int i=1;i<=199;i++) {
            e.world.now=269+i;
            require(MgsFlowFixture.tick(e,118)==null,"no_prediction_without_echo_"+i);
            require(MgsFlowFixture.attached(e)&&MgsFlowFixture.lost(e)==i,"bounded_retention_counts_"+i);
        }
        e.world.now=469; MgsFlowFixture.tick(e,118);
        require(!MgsFlowFixture.attached(e),"loss_window_expires_at_200_ticks");
        require(SensorScanOps.queries==67,"200_tick_window_has_only_67_scans");
        SensorScanOps.frame=new RadarFrame(118,new RadarSpan(470));e.world.now=470;
        require(MgsFlowFixture.tick(e,118)==null&&!MgsFlowFixture.attached(e),"expired_registration_does_not_self_restore");
        require(SensorScanOps.queries==67,"no_RF_query_after_timeout_cleanup");
    }
    private static void zeroSpeedBore() {
        Entity e=expiredActive();e.vel=net.minecraft.world.phys.Vec3.ZERO;
        e.look=new net.minecraft.world.phys.Vec3(-1,0,0);e.bore=new net.minecraft.world.phys.Vec3(0,0,1);
        SensorScanOps.frame=new RadarFrame(118,new RadarSpan(270));
        require(MgsFlowFixture.tick(e,118)!=null&&SensorScanOps.queries==1,"zero_speed_queries_with_recorded_bore");
        require(SensorScanOps.lastDirection!=null&&SensorScanOps.lastDirection.z==1
                &&SensorScanOps.lastDirection.x==0,"zero_speed_ignores_arrow_rendered_look");
        e=expiredActive();e.vel=net.minecraft.world.phys.Vec3.ZERO;e.bore=null;
        SensorScanOps.frame=new RadarFrame(118,new RadarSpan(270));
        require(MgsFlowFixture.tick(e,118)==null&&SensorScanOps.queries==0,"zero_speed_without_bore_does_not_guess_direction");
        require(MgsFlowFixture.lost(e)==1,"missing_bore_keeps_bounded_loss_counter");
    }
    private static void legacyVlsNoMutation() {
        Entity e=round(new Groundmissile2tansheFixture());initialCapture(e);observe(e,263,null);
        e.world.now=270;e.tag.putString("radaraddon_aam_kind","ARH_FOX3_FAR");
        MgsFlowFixture.register(e,118);SensorScanOps.queries=0;
        SensorScanOps.frame=new RadarFrame(118,new RadarSpan(270));AamKind.fromCalls=0;
        require(MgsFlowFixture.tick(e,118)==null&&SensorScanOps.queries==0,"legacy_VLS_class_never_enters_RF_reacquire");
        require(AamKind.fromCalls==0,"legacy_VLS_guard_precedes_mutating_kind_resolver");
        require("ARH_FOX3_FAR".equals(e.tag.getString("radaraddon_aam_kind")),"loss_check_preserves_unrelated_VLS_tag");
    }
    private static void excluded(String name, int kind, int flag) {
        Entity e=expiredActive();e.kind=kind;
        if(flag==1)e.dud=true;if(flag==2)e.freefall=true;if(flag==3)e.safe=true;
        if(flag==4)e.overshot=true;if(flag==5)e.committed=true;
        if(flag==6)MissileSeekerRuntime.get(e.uuid).seekerActive=false;
        if(flag==7)e.own=118;if(flag==8)e.world.live=false;
        if(flag==9)e.alive=false;if(flag==10)e.tag.putLong("radaraddon_rf_source_target",119);
        SensorScanOps.frame=new RadarFrame(118,new RadarSpan(270));
        require(MgsFlowFixture.tick(e,118)==null,name+"_no_prediction");
        require(SensorScanOps.queries==0,name+"_no_active_query");
    }
    public static void main(String[] args) {
        captureAfterExpiry();mgsReacquireAndCadence();boundedLoss();zeroSpeedBore();legacyVlsNoMutation();
        excluded("SARH",1,0);excluded("IR",4,0);excluded("dud",3,1);excluded("freefall",3,2);
        excluded("fuze_safe",3,3);excluded("overshot",3,4);excluded("committed_decoy",3,5);
        excluded("not_active",3,6);excluded("own_ship",3,7);excluded("fake_level",3,8);
        excluded("dead_entity",3,9);excluded("wrong_receiver_target",3,10);
        excluded("VLS_unmodified",5,0);excluded("dual_mode_unmodified",6,0);
        System.out.println("CHECKS="+checks+" FAILED="+failed);
        if(failed>0)throw new AssertionError(failed+" RF reacquisition failures");
    }
}

class Groundmissile2tansheFixture extends Entity {}
