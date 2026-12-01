package com.yourname.radaraddon.eo;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.eo.net.*;

/** Single writer on the level thread. Viewing and automatic station tasks have separate lifetimes. */
public final class EoStationRuntime {
    private final LaserTargetingPodBlockEntity pod;
    private final EoControlSession session = new EoControlSession();
    /** Pod track: one confirming look, then three seconds of coasting through a turn or a cloud of smoke. */
    public static final long POD_ACQUIRE_TICKS = 2, POD_MEMORY_TICKS = 60;
    /** Capture gate around the cross: ring radii as fractions of the half field, rays per ring. */
    private static final double[] GATE_RINGS = {.06, .12};
    private static final int GATE_SPOKES = 8;
    private final OpticalTrack track = new OpticalTrack(POD_ACQUIRE_TICKS, POD_MEMORY_TICKS), seeker = new OpticalTrack();
    private UUID sourceId=UUID.randomUUID(), selectedSource, taskOwner;
    private OpticalChannel channel=OpticalChannel.TV;
    private int code=OpticalTuning.DEFAULT_LASER_CODE, group=OpticalTuning.DEFAULT_LASER_GROUP;
    private boolean acquiring, seeking, laseRequested;
    private OpticalTargetRef resumeTarget;
    private Vec3 desiredWorld;
    /** GPS point set from the pod (M / panel); used by the GPS seeker mode and pushed to a same-ship WSO seat. */
    private Vec3 designatedGps;
    private OpticalObservation sight;
    private String reason="", weaponState="未截获";
    private long manualUntil=-1, resumeUntil=-1;
    private long lastTick=-1, lastAcquireRequest=-100, acquisitionUntil;
    /** First ground spot seen during a capture; the line of sight holds on it while the carrier moves. */
    private Vec3 acquirePin;
    private BlockPos seekerRack;
    private WeaponLaunchContext launch;
    public final EoMetrics metrics=new EoMetrics();
    public EoStationRuntime(LaserTargetingPodBlockEntity pod){this.pod=pod;}
    public EoControlSession session(){return session;}
    public boolean hasSession(){return session.operator()!=null;}
    public OpticalTrack track(){return track;}
    public UUID sourceId(){return sourceId;}
    public int laserCode(){return code;}
    public int laserGroup(){return group;}
    /** Ship under a live server track (not a cue, not memory): the only lock a pod-fired radar weapon may take. */
    public long trackedShip(long now){
        OpticalTargetRef t=track.valid(now)?track.target():null;
        return t!=null&&t.kind()==OpticalTargetKind.SHIP?t.shipId():0L;
    }
    /** This pod's own laser spot is currently published (exact source + code). */
    public boolean laserLive(ServerLevel level,long now){
        OpticalLaserSpot spot=OpticalLaserSources.get(level,sourceId,code);
        return spot!=null&&spot.group()==group&&now>=spot.tick();
    }
    /** GPS point for a pod-fired coordinate weapon: the designated point, else the tracked point, else the boresight ground point. */
    public Vec3 gpsPoint(long now){
        if(designatedGps!=null)return designatedGps;
        if(track.valid(now)){Vec3 p=track.estimate(now);if(p==null&&track.observation()!=null)p=track.observation().position();if(OpticalTargetRef.finite(p))return p;}
        return pod.getAimRange()>8.0&&OpticalTargetRef.finite(pod.getAimPoint())?pod.getAimPoint():null;
    }
    public void begin(ServerPlayer player,UUID nonce){
        boolean same=player.getUUID().equals(session.operator())&&nonce.equals(session.id());
        if(session.open(player.getUUID(),nonce)==null)return;
        if(!same){launch=null;seeker.clear();seeking=false;weaponState="待确认";}taskOwner=player.getUUID();
        if(selectedSource==null)selectedSource=sourceId;
        send(player);
    }
    public void close(){session.close();launch=null;seeker.clear();seeking=false;weaponState="未截获";designatedGps=null;}
    public void remove(ServerLevel level){close();OpticalLaserSources.remove(level,sourceId);track.clear();seeker.clear();}
    public void intent(ServerPlayer player,EoIntentPacket p){
        if(!session.accept(player.getUUID(),p.session(),p.sequence()))return;
        ServerLevel level=player.serverLevel();
        if(!Float.isFinite(p.yaw())||!Float.isFinite(p.pitch())||!Float.isFinite(p.zoom()))return;
        if(p.action()==EoAction.AIM){
            Vec3 next=pod.eoDirection(p.yaw(),p.pitch());
            if(next!=null){if(desiredWorld==null||desiredWorld.distanceToSqr(next)>1e-10)manualUntil=level.getGameTime()+4;desiredWorld=next;}
            pod.setZoom(p.zoom());
        }
        if(p.action()==EoAction.AIM_WORLD){
            // World terms: the carrier's motion between the client's frame and this tick no longer moves the sight.
            Vec3 next=worldAim(p);
            if(next!=null){desiredWorld=next;if((p.mode()&EoIntentPacket.AIM_SLEWING)!=0)manualUntil=level.getGameTime()+4;}
            pod.setZoom(p.zoom());
        }
        switch(p.action()){
            case TRACK -> {if(level.getGameTime()-lastAcquireRequest>=2){launch=null;weaponState="等待新目标捕获确认";acquiring=true;acquisitionUntil=level.getGameTime()+80;lastAcquireRequest=level.getGameTime();acquirePin=null;reason="捕获中";}}
            case UNTRACK -> {acquirePin=null;track.clear();seeker.clear();launch=null;weaponState="未截获";seeking=false;acquiring=false;resumeTarget=null;reason="";pod.setChanged();}
            case LASER -> {laseRequested=pod.eoCanIlluminate()&&!laseRequested;launch=null;weaponState="照射状态更新中";pod.setChanged();if(!laseRequested)OpticalLaserSources.remove(level,sourceId);if(!pod.eoCanIlluminate())reason="此导引头没有激光照射器";}
            case CHANNEL -> {channel=channel==OpticalChannel.TV?OpticalChannel.THERMAL:OpticalChannel.TV;pod.setChanged();seeker.clear();launch=null;weaponState="重新观测中";sight=null;reason="切换通道，重新观测";}
            case RECENTER -> {track.clear();seeker.clear();launch=null;weaponState="未截获";acquiring=false;resumeTarget=null;desiredWorld=pod.eoDirection(0,35);pod.setChanged();}
            case ACQUIRE_WEAPON -> {seeking=true;seeker.clear();launch=null;weaponState="武器截获中";reason="武器截获中";}
            case CONFIG -> {
                if(p.mode()<0||p.mode()>=WeaponSeekerMode.values().length||p.code()<1||p.code()>9999||p.group()<0||p.group()>9999)break;
                BlockPos rack=pod.eoSelectedRack();
                if(rack!=null && !com.yourname.radaraddon.crew.CrewOpticalStations.configurationAllowed(level,rack,pod,player)) { reason="车组正在操作该武器，配置未更改";break; }
                if(rack!=null)OpticalWeaponService.configure(level,rack,WeaponSeekerMode.values()[p.mode()]);
                code=p.code();group=p.group();
                if(p.source()==null||p.source().equals(sourceId))selectedSource=sourceId;
                else selectedSource=p.source(); // Keep the requested identity even while absent; never silently keep an old emitter.
                seeker.clear();launch=null;weaponState="配置确认中";seeking=true;pod.setChanged();reason="下一发配置已更新";
            }
            case FIRE -> {
                reason=pod.tryFireSelectedRack(player);
                // The HUD shows reasons only when the track is lost; a refused release must still be seen.
                if(reason!=null&&!reason.isEmpty())player.displayClientMessage(net.minecraft.network.chat.Component.literal(reason),true);
            }
            case DESIGNATE_GPS -> reason=designateGps(level,player);
            case EXIT -> {pod.setUser(null);return;}
            default -> {}
        }
        send(player);
    }
    public void tick(ServerLevel level){
        long now=level.getGameTime();if(lastTick==now)return;lastTick=now;
        if(resumeTarget!=null && resumeUntil>=0 && now>resumeUntil)resumeTarget=null;
        if(!hasSession()&&track.state(now)==OpticalTrackState.LOST){
            OpticalLaserSources.remove(level,sourceId);
            if(pod.isLasing()||pod.getAimRange()>0){pod.eoSetObservation(pod.getAimPoint(),0,0,false);pod.eoPublishObservation();}
            return;
        }
        if(!hasSession()&&!laseRequested&&track.target()==null&&resumeTarget==null)return;
        long start=System.nanoTime();
        if(desiredWorld==null)desiredWorld=pod.computeLookDir(pod.getBlockState());
        Vec3 origin=pod.eoOrigin();
        Vec3 estimate=track.estimate(now);
        if(estimate!=null&&!acquiring&&now>manualUntil)desiredWorld=estimate.subtract(origin).normalize();
        // Capturing a ground spot from a moving carrier: hold the line on the first sampled spot, not a fixed bearing.
        if(acquiring&&acquirePin!=null&&now>manualUntil)desiredWorld=acquirePin.subtract(origin).normalize();
        pod.eoSlewToward(desiredWorld,6f);
        origin=pod.eoOrigin(); // The physical optical tip moves with the just-updated gimbal.
        if(((now+pod.getBlockPos().asLong())&1L)==0){
            // Ray budget: an operator's pod always measures (feel), unattended pod tasks wait a cycle when the world is busy.
            OpticalRayBudget budget=OpticalRayBudget.of(level);boolean interactive=hasSession();
            if(!interactive&&!budget.tryCharge(2)){long d=System.nanoTime()-start;metrics.sample(d);EoDiagnostics.add(level,d);return;}
            long measuredBefore=metrics.measurements;
            long own=pod.eoOwnShipId();
            Vec3 look=pod.computeLookDir(pod.getBlockState());
            if(resumeTarget!=null && (resumeUntil<0 || now<=resumeUntil)){
                if(resumeUntil<0)resumeUntil=now+20;
                OpticalObservation obs=OpticalVisibilityService.observe(level,origin,resumeTarget,channel,own,sensorSpec());
                if(obs.position()!=null && !inView(origin,look,obs.position(),Math.toRadians(sensorSpec().verticalFovDegrees()*OpticalTuning.POD_VIEW_GATE)))obs=null;
                if(track.acquire(obs,now))resumeTarget=null;
            }
            if(track.target()!=null && track.state(now)!=OpticalTrackState.LOST){
                OpticalObservation obs=OpticalVisibilityService.observe(level,origin,track.target(),channel,own,sensorSpec());
                if(obs.position()!=null && !inView(origin,look,obs.position(),Math.toRadians(sensorSpec().verticalFovDegrees()*OpticalTuning.POD_VIEW_GATE)))obs=null;
                metrics.measurements++;
                // The tracked hull point turned away or was shot off: keep the same ship by any part still in sight.
                if(!OpticalTrack.usable(obs,now)){OpticalObservation other=reanchor(level,origin,look,own,now);if(other!=null)obs=other;}
                track.update(obs,now);
            }
            if(track.valid(now)&&!acquiring&&now>manualUntil) sight=track.observation();
            else if(acquiring) sight=gateAcquire(level,origin,look,own,now);
            else {sight=OpticalVisibilityService.acquire(level,origin,look,OpticalTuning.ACQUIRE_RANGE,channel,own,sensorSpec());metrics.measurements++;}
            if(sight.visibility().visibility()==OpticalVisibility.UNKNOWN)metrics.unknown++;
            if(acquiring){
                if(track.acquire(sight,now)){acquiring=false;acquirePin=null;seeking=true;seeker.clear();reason="目标跟踪已建立";pod.setChanged();}
                else if(now>acquisitionUntil){
                    acquiring=false;acquirePin=null;
                    String why=OpticalReasons.explain(sight.visibility().reason());
                    reason="捕获失败，保留原跟踪"+(why==null||why.isEmpty()?"":"："+why);
                    // The HUD keeps a short line; a failed press must be seen even when the pod view is busy.
                    if(session.operator()!=null){ServerPlayer p=level.getServer().getPlayerList().getPlayer(session.operator());
                        if(p!=null)p.displayClientMessage(net.minecraft.network.chat.Component.literal(reason),true);}
                }
                else{
                    reason=OpticalReasons.explain(sight.visibility().reason());
                    if(acquirePin==null&&OpticalTrack.usable(sight,now)&&sight.target().kind()==OpticalTargetKind.WORLD_POINT)acquirePin=sight.position();
                    // Far terrain/hulls are still being read: give the capture time instead of failing the press.
                    if(sight.visibility().visibility()==OpticalVisibility.UNKNOWN&&acquisitionUntil-now<10&&now-lastAcquireRequest<200)acquisitionUntil=now+10;
                }
            }
            OpticalObservation visible=track.target()==null?sight:(track.valid(now)?track.observation():null);
            if(visible!=null&&visible.position()!=null)pod.eoSetObservation(visible.position(),origin.distanceTo(visible.position()),track.valid(now)?track.target().shipId():0,false);
            else pod.eoSetObservation(track.estimate(now)!=null?track.estimate(now):origin.add(look.scale(OpticalTuning.ACQUIRE_RANGE)),0,0,false);
            if(laseRequested && pod.eoCanIlluminate() && OpticalTrack.usable(visible,now)){
                OpticalObservation laser=OpticalVisibilityService.observe(level,origin,visible.target(),OpticalChannel.LASER,own);
                metrics.measurements++;
                if(OpticalTrack.usable(laser,now)){
                    OpticalLaserSources.publish(level,new OpticalLaserSpot(sourceId,code,group,origin,laser.position(),laser.target(),now,taskOwner,own,true));
                    pod.eoSetObservation(laser.position(),origin.distanceTo(laser.position()),track.valid(now)?track.target().shipId():0,true);
                }else{OpticalLaserSources.remove(level,sourceId);reason=OpticalReasons.explain(laser.visibility().reason());}
            }else OpticalLaserSources.remove(level,sourceId);
            pod.eoPublishObservation();
            if(hasSession())updateWeapon(level,own,now);else{launch=null;seeker.clear();}
            if(session.operator()!=null){ServerPlayer p=level.getServer().getPlayerList().getPlayer(session.operator());if(p!=null)send(p);}
            int rays=(int)Math.max(0,metrics.measurements-measuredBefore);budget.charge(interactive?rays:Math.max(0,rays-2));
        }
        long duration=System.nanoTime()-start;metrics.sample(duration);EoDiagnostics.add(level,duration);
    }
    private OpticalSensorSpec sensorSpec(){
        int pixels=pod.getBlockState().getBlock() instanceof com.yourname.radaraddon.block.ElectroOpticalPod2Block?OpticalTuning.POD2_PIXELS:OpticalTuning.POD_PIXELS;
        return new OpticalSensorSpec(OpticalTuning.POD_FOV_DEGREES*pod.getZoom(),pixels,2);
    }
    private void updateWeapon(ServerLevel level,long own,long now){
        launch=null;BlockPos rack=pod.eoSelectedRack();
        if(rack==null){weaponState="无挂架";return;}
        if(!rack.equals(seekerRack)){seekerRack=rack;seeker.clear();}
        WeaponSeekerMode mode=OpticalWeaponService.mode(level,rack);
        if(acquiring&&(mode==WeaponSeekerMode.VISIBLE||mode==WeaponSeekerMode.INFRARED)){weaponState="等待新目标捕获确认";return;}
        OpticalObservation obs=track.valid(now)?track.observation():null;
        if(mode==WeaponSeekerMode.TV){
            // A tracked target goes with the round (lock-on homing); without one the round is flown by hand (V).
            if(obs==null||acquiring){weaponState="电视遥控可发射";launch=context(mode,null,now);return;}
            Vec3 origin=pod.eoRackOrigin(rack),axis=pod.eoRackDirection(rack);
            // In the rack's field is not the same as seen by the rack: look from the rack with TV. Only a clear rack
            // line is a seeker lock (the release gate re-checks it); otherwise the round goes out on the pod's cue.
            if(origin!=null&&axis!=null&&inView(origin,axis,obs.position(),Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES))){
                OpticalObservation rackView=OpticalVisibilityService.observe(level,origin,obs.target(),OpticalChannel.TV,own);metrics.measurements++;
                if(OpticalTrack.usable(rackView,now)){launch=context(mode,rackView,now);weaponState="电视锁定可发射";return;}
            }
            launch=context(mode,obs,now).withPodCue();weaponState="吊舱指引／可发射，弹上待捕获";
            return;
        }
        if(mode==WeaponSeekerMode.LASER){
            OpticalLaserSpot spot=selectedSource==null?null:OpticalLaserSources.get(level,selectedSource,code);
            if(spot==null||spot.group()!=group){weaponState="等待所选照射源";return;}
            Vec3 origin=pod.eoRackOrigin(rack);
            if(origin==null){weaponState="挂架位置未确认";return;}
            OpticalObservation receiver=OpticalVisibilityService.observe(level,origin,spot.target(),OpticalChannel.LASER,own);metrics.measurements++;
            launch=new WeaponLaunchContext(taskOwner,pod.getBlockPos(),mode,spot.target(),spot.point(),Vec3.ZERO,now,selectedSource,code,1);
            Vec3 axis=pod.eoRackDirection(rack);
            if(!OpticalTrack.usable(receiver,now)||axis==null||!inView(origin,axis,spot.point(),Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES))) {
                launch=launch.withPodCue();weaponState="照射源指引／可发射，弹上待捕获";
            } else weaponState="激光可发射";
            return;
        }
        if(mode==WeaponSeekerMode.GPS){
            // GPS remains an explicit fixed world-point mission, never an imaging-loss fallback.
            Vec3 saved=designatedGps!=null?designatedGps:OpticalWeaponService.savedGpsAim(level,rack);
            if(saved!=null){
                launch=new WeaponLaunchContext(taskOwner,pod.getBlockPos(),mode,null,saved,Vec3.ZERO,now,null,code,1);
            }else if(obs!=null && obs.target().kind()==OpticalTargetKind.WORLD_POINT)launch=context(mode,obs,now);
            else {weaponState="需要明确GPS地点";return;}
            weaponState="GPS任务可发射";return;
        }
        if(!seeking||obs==null){weaponState="需要吊舱跟踪及武器截获";return;}
        Vec3 origin=pod.eoRackOrigin(rack);
        Vec3 boresight=pod.eoRackDirection(rack);
        if(origin==null||boresight==null){weaponState="挂架位置未确认";return;}
        if(!inView(origin,boresight,obs.position(),Math.toRadians(OpticalTuning.RACK_FIELD_DEGREES))){
            seeker.clear();launch=context(mode,obs,now).withPodCue();
            weaponState="吊舱指引／可发射，弹上待捕获";return;
        }
        OpticalChannel seekerChannel=mode==WeaponSeekerMode.INFRARED?OpticalChannel.THERMAL:OpticalChannel.TV;
        OpticalObservation measured=OpticalVisibilityService.observe(level,origin,obs.target(),seekerChannel,own);metrics.measurements++;
        if(seeker.target()==null || !seeker.target().equals(obs.target()))seeker.acquire(measured,now);else seeker.update(measured,now);
        if(seeker.valid(now)){launch=context(mode,seeker.observation(),now);weaponState="成像截获／可发射";}
        else {launch=context(mode,obs,now).withPodCue();weaponState="吊舱指引／可发射，弹上待捕获";}
    }
    private WeaponLaunchContext context(WeaponSeekerMode mode,OpticalObservation o,long now){
        return new WeaponLaunchContext(taskOwner,pod.getBlockPos(),mode,o==null?null:o.target(),o==null?null:o.position(),
                o==null?Vec3.ZERO:o.velocity(),o==null?now:o.tick(),selectedSource,code,1);
    }
    public WeaponLaunchContext launchContext(long now){return launch!=null && session.operator()!=null && session.operator().equals(launch.operator()) && java.util.Objects.equals(seekerRack,pod.eoSelectedRack()) && now>=launch.observedTick() && now-launch.observedTick()<=5?launch:null;}
    public String weaponState(){return weaponState;}
    /** The client's world sight point (from this pod's own optics) or, without one, its world look angles. */
    private Vec3 worldAim(EoIntentPacket p){
        Vec3 origin=pod.eoOrigin();
        if(p.point()!=null&&OpticalTargetRef.finite(p.point())&&origin!=null){
            Vec3 d=p.point().subtract(origin);double length=d.length();
            if(length>2&&length<OpticalTuning.AIM_POINT_RANGE)return d.scale(1/length);
        }
        double y=Math.toRadians(p.yaw()),pr=Math.toRadians(p.pitch());
        Vec3 d=new Vec3(-Math.sin(y)*Math.cos(pr),-Math.sin(pr),Math.cos(y)*Math.cos(pr));
        return d.lengthSqr()>1e-8?d.normalize():null;
    }
    /**
     * F captures what is near the cross, not only the one pixel under it: the centre ray, then two rings of rays
     * inside a small gate. A ship, vehicle or munition in the gate wins over the ground under the cross.
     */
    private OpticalObservation gateAcquire(ServerLevel level,Vec3 origin,Vec3 look,long own,long now){
        OpticalSensorSpec spec=sensorSpec();
        OpticalObservation center=OpticalVisibilityService.acquire(level,origin,look,OpticalTuning.ACQUIRE_RANGE,channel,own,spec);metrics.measurements++;
        if(body(center,now))return center;
        Vec3 f=look.normalize();
        Vec3 r=f.cross(Math.abs(f.y)<.95?new Vec3(0,1,0):new Vec3(1,0,0)).normalize(),u=r.cross(f).normalize();
        double half=Math.toRadians(spec.verticalFovDegrees()*.5);
        for(int ring=0;ring<GATE_RINGS.length;ring++){
            double t=Math.tan(half*GATE_RINGS[ring]);
            for(int i=0;i<GATE_SPOKES;i++){
                double a=(i+ring*.5)*2*Math.PI/GATE_SPOKES;
                Vec3 d=f.add(r.scale(Math.cos(a)*t)).add(u.scale(Math.sin(a)*t)).normalize();
                OpticalObservation o=OpticalVisibilityService.acquire(level,origin,d,OpticalTuning.ACQUIRE_RANGE,channel,own,spec);metrics.measurements++;
                if(body(o,now))return o;
            }
        }
        return center;
    }
    private static boolean body(OpticalObservation o,long now){
        return OpticalTrack.usable(o,now)&&o.target().kind()!=OpticalTargetKind.WORLD_POINT;
    }
    /** A ship track whose surface point is hidden: look again at the predicted point and the hull's middle. */
    private OpticalObservation reanchor(ServerLevel level,Vec3 origin,Vec3 look,long own,long now){
        OpticalTargetRef target=track.target();
        if(target==null||target.kind()!=OpticalTargetKind.SHIP)return null;
        OpticalSensorSpec spec=sensorSpec();
        double gate=Math.toRadians(spec.verticalFovDegrees()*OpticalTuning.POD_VIEW_GATE);
        for(Vec3 p:new Vec3[]{track.estimate(now),OpticalTargets.bodyCenter(level,target)}){
            if(p==null||!inView(origin,look,p,gate))continue;
            Vec3 d=p.subtract(origin);double length=d.length();if(length<1)continue;
            OpticalObservation o=OpticalVisibilityService.acquire(level,origin,d,length+64,channel,own,spec);metrics.measurements++;
            if(OpticalTrack.usable(o,now)&&o.target().kind()==OpticalTargetKind.SHIP&&o.target().shipId()==target.shipId())return o;
        }
        return null;
    }
    private static boolean inView(Vec3 origin,Vec3 look,Vec3 point,double angle){
        Vec3 d=point.subtract(origin);return d.lengthSqr()>1e-8&&look.normalize().dot(d.normalize())>=Math.cos(angle);
    }
    /**
     * Fix a GPS point from the server's own picture: the tracked point (a ship's position at this moment), else
     * where the boresight meets the ground. Never a client coordinate.
     */
    private String designateGps(ServerLevel level,ServerPlayer player){
        long now=level.getGameTime();
        Vec3 point=null;
        if(track.valid(now)){point=track.estimate(now);if(point==null&&track.observation()!=null)point=track.observation().position();}
        if(point==null&&pod.getAimRange()>8.0)point=pod.getAimPoint();
        if(point==null||!Double.isFinite(point.x)||!Double.isFinite(point.y)||!Double.isFinite(point.z))return "准星无地面交点，无法装定GPS";
        designatedGps=point;launch=null;pod.setChanged();
        // A weapons officer on the same aircraft gets the same point for FCR-released GPS weapons.
        com.yourname.radaraddon.airborne.AirborneCrewBus.onPodLasePoint(level,pod.getBlockPos(),point);
        String text=String.format(java.util.Locale.ROOT,"GPS 已装定 %.0f %.0f %.0f",point.x,point.y,point.z);
        player.displayClientMessage(net.minecraft.network.chat.Component.literal("§a"+text),true);
        return text;
    }
    public void send(ServerPlayer player){
        ServerLevel level=player.serverLevel();BlockPos rack=pod.eoSelectedRack();
        WeaponSeekerMode mode=rack==null?WeaponSeekerMode.VISIBLE:OpticalWeaponService.mode(level,rack);
        List<UUID> sources=OpticalLaserSources.available(level,code,group).stream().map(OpticalLaserSpot::sourceId).toList();
        EoStatePacket state=new EoStatePacket(pod.getBlockPos(),session.id(),session.sequence(),level.getGameTime(),
                acquiring?"ACQUIRING":track.state(level.getGameTime()).name(),pod.isLasing(),weaponState,reason==null?"":reason,pod.getAimPoint(),track.target(),
                channel.ordinal(),mode.ordinal(),code,group,selectedSource,sources,designatedGps);
        state.fireReady=pod.eoFireReady(level);
        EoNetwork.send(player,state);metrics.packets++;
    }
    public void save(CompoundTag tag){
        tag.putInt("version",1);tag.putUUID("source",sourceId);tag.putInt("code",code);tag.putInt("group",group);tag.putString("channel",channel.name());
        tag.putBoolean("laseRequested",laseRequested);if(selectedSource!=null)tag.putUUID("selected",selectedSource);
        OpticalTargetRef target=track.target()!=null?track.target():resumeTarget;if(target!=null)tag.put("task",target.save());
    }
    public void load(CompoundTag tag){
        if(tag.hasUUID("source"))sourceId=tag.getUUID("source");selectedSource=tag.hasUUID("selected")?tag.getUUID("selected"):sourceId;
        code=tag.contains("code")?Mth.clamp(tag.getInt("code"),1,9999):OpticalTuning.DEFAULT_LASER_CODE;group=Mth.clamp(tag.getInt("group"),0,9999);
        try{channel=OpticalChannel.valueOf(tag.getString("channel"));}catch(IllegalArgumentException e){channel=OpticalChannel.TV;}
        laseRequested=tag.getBoolean("laseRequested");resumeTarget=OpticalTargetRef.load(tag.getCompound("task"));
        track.clear();seeker.clear();session.close();launch=null;sight=null;
    }
}
