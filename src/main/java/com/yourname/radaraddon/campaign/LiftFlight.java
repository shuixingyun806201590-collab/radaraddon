package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.tac.GaDropRun;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.munition.terrain.AmmoChunkLeases;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.radionet.CampaignLiftPlane;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static com.yourname.radaraddon.campaign.LiftRules.*;

/** Persistent flight track. Its identity stays constant through observation, staging and withdrawal. */
final class LiftFlight {
    final long contact,created;
    final UUID key;
    final int side;
    final List<LiftCargo> cargo=new ArrayList<>(2);
    Vec3 position,dir=Vec3.ZERO,velocity=Vec3.ZERO,zone;
    boolean gone;
    transient CampaignLiftPlane plane;
    private long nextAttempt;
    private transient long queued=-1;
    private transient boolean failedStage;
    LiftFlight(long contact,UUID key,long created,int side) {
        this.contact=contact;this.key=key;this.created=created;this.side=side;
    }
    boolean accepts(LiftCargo c,int faction,long now){
        return !gone && position==null && !cargo.isEmpty() && pair(side==faction,
                c.people>0 || cargo.get(0).people>0,cargo.size(),now-created,flat(cargo.get(0).pad,c.pad));
    }
    private static double flat(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
    private void depart(ServerLevel l) {
        zone=cargo.get(0).pad;
        Vec3 delta=cargo.get(cargo.size()-1).pad.subtract(zone).multiply(1,0,1);
        double heading=Math.toRadians(Math.floorMod(key.getLeastSignificantBits(),360));
        dir=delta.lengthSqr()>1?delta.normalize():new Vec3(Math.sin(heading),0,Math.cos(heading));
        Vec3 start=zone.subtract(dir.scale(AirdropCatalog.SPAWN_DIST));
        double high=CampaignLiftPlane.routeHeight(l,start,dir,zone);
        for(var c:cargo)high=Math.max(high,c.pad.y+115);
        position=new Vec3(start.x,high,start.z);
    }
    boolean active(){return !gone && position!=null;}
    boolean friendly(){return side<0;}
    boolean cityDrop(){return friendly() && !cargo.isEmpty() && cargo.get(0).people>0 && cargo.get(0).town>=0;}
    boolean aboard(){for(var c:cargo)if(c.state==ABOARD)return true;return false;}
    void destroy(ServerLevel l) {
        destroy(l,true);
    }
    private void destroy(ServerLevel l,boolean intercepted) {
        boolean cargoLost=intercepted && active() && aboard();
        settleAboard(intercepted,CampaignSavedData.get(l).clock);
        gone=true;unload(l);
        if(cargoLost) {
            if(friendly()) FieldDispatchData.hit(l,"starved");
            else FieldDispatchData.urgent(l,"special","敌方运输机在空投前被截击，前线增援未能送达");
        }
    }
    void settleAboard(boolean intercepted,long now){
        for(var c:cargo)if(c.state==ABOARD){
            if(!intercepted && c.people==0)c.ground(now,"route_exit");
            else {c.landing=now;c.state=shotDown(c.state);}
        }
    }
    void unload(ServerLevel l){
        if(plane!=null){plane.remove(l);plane=null;}
        AmmoChunkLeases.release(l,key);queued=-1;
    }
    private void stage(ServerLevel l,ServerPlayer viewer,long now) {
        if(queued<0)queued=now;
        var owner=cargo.isEmpty()?null:cargo.get(0).owner;
        ServerPlayer friend=owner==null?null:l.getServer().getPlayerList().getPlayer(owner);
        if(friend==null)friend=viewer;
        String team=friendly()?TaovFactionBridge.teamKey(friend):"campaign_"+side+"_"+key;
        if(team==null || team.isBlank())team=friend.getUUID().toString();
        int iff=friendly()?IffRegistry.get(l,CampaignIntel.playerShip(friend)):9;
        plane=CampaignLiftPlane.stage(l,key,position,zone,dir,friendly(),team,iff>0?iff:1);
        nextAttempt=now+10;
        if(plane==null && now-queued>200){
            failedStage=true;
            unload(l);
        }
    }
    // Run before every staging/budget early return. Old saves may still have defenders on the manifest.
    void checkAboard(CampaignSavedData d){
        for(var c:cargo)if(c.state==ABOARD && c.people==0){
            if(c.unit!=null && CampaignSiegeTanks.siege(d.units.get(c.unit)))c.ground(d.clock,"town_defender");
            else if(failedStage)c.ground(d.clock,"stage_failed");
            else if(gone || overdue(d.clock,created))c.ground(d.clock,"flight_timeout");
        }
    }
    /** True if this tick spent the single expensive physical assembly attempt. */
    boolean tick(ServerLevel l,CampaignSavedData d,boolean canStage){
        checkAboard(d);
        if(gone)return false;
        if(plane==null && !aboard()){gone=true;unload(l);return false;}
        if(position==null){
            if(d.clock-created<BATCH)return false;
            if(cargo.isEmpty()){gone=true;return false;}
            depart(l);
        }
        boolean loaded=aboard();
        ServerPlayer nearest=null;double range=Double.MAX_VALUE;
        for(var p:l.players())if(!(p instanceof net.minecraftforge.common.util.FakePlayer)){
            double r=flat(CampaignIntel.playerPos(p),position);
            if(r<range){nearest=p;range=r;}
        }
        boolean combat=CampaignCombat.engagedNear(l,position,800);
        // A loaded IL-76 turns well outside the observation radius on its second pass.
        if(plane!=null && range>2600 && !combat && (!loaded || CampaignLift.observer(l,zone)==null))unload(l);
        boolean attempted=false;
        Vec3 last=position;
        // City infantry keeps its virtual flight, release timing and descent without a transport hull.
        if(!cityDrop() && plane==null && !failedStage && nearest!=null && (range<1750 || combat)
                && cargo.stream().anyMatch(c->c.state==ABOARD && (c.unit!=null || c.people>0
                || CampaignSiegeData.get(l).fronts.battle.admitsCargo(c.key)))
                && CampaignShell.physics(d)<d.config.get("live_limit")){
            if(CampaignBudget.catchingUp() || d.clock<d.spawnPace.coolUntil())return false;
            if(!canStage || d.clock<nextAttempt){velocity=Vec3.ZERO;return false;}
            stage(l,nearest,d.clock);attempted=true;
            if(failedStage)checkAboard(d);
            if(plane==null && !failedStage){velocity=Vec3.ZERO;return true;}
        }
        if(plane!=null){
            int result=plane.tick(l,loaded);
            if(result<0 || result==1){destroy(l,result<0);return attempted;}
            if(result==2){
                failedStage=true;unload(l);checkAboard(d);
            }else{
                if(!plane.flying() || plane.pos()==null){velocity=Vec3.ZERO;return attempted;}
                position=plane.pos();
            }
        }
        if(plane==null){
            double speed=zone.subtract(position).dot(dir)>AirdropCatalog.IP_DIST?GaDropRun.CARGO_CRUISE:GaDropRun.CARGO_RUN;
            position=position.add(dir.scale(speed/20));
        }
        velocity=position.subtract(last).scale(20);
        if(velocity.lengthSqr()>400*400)velocity=Vec3.ZERO;
        double travel=flat(position,last);
        boolean onRun=plane==null || plane.onRun();
        Vec3 ramp=ArmorDelivery.ramp(position,dir.x,dir.z,position.y);
        if(loaded && plane!=null && onRun){
            var body=com.yourname.radaraddon.vs2.VsPhysics.worldBounds(
                    com.yourname.radaraddon.vs2.VsPhysics.shipById(l,plane.id()));
            if(body==null)onRun=false;
            else ramp=ArmorDelivery.ramp(position,dir.x,dir.z,body.minY);
        }
        for(var c:cargo)if(c.state==ABOARD && onRun){
            if(c.people==0){
                c.home=friendly();
                var watcher=CampaignLift.observer(l,c.pad);
                if(watcher!=null && !CampaignLift.fieldable(l,d,c))watcher=null;
                if(watcher!=null && flat(ramp,c.pad)<600 && d.clock%10==0){
                    d.hullSupply.demand(d.clock);
                    AmmoChunkLeases.request(l,key,new net.minecraft.world.level.ChunkPos(net.minecraft.core.BlockPos.containing(c.pad)),
                            com.yourname.radaraddon.munition.terrain.LeasePurpose.OBSERVATION,3);
                }
                Vec3 to=c.pad.subtract(ramp);
                if(watcher==null){
                    if(crossed(to.dot(dir),to.x*dir.z-to.z*dir.x,travel) && ramp.y>c.pad.y+24)
                        c.release(ramp,d.clock);
                }else if(armorWindow(to.dot(dir),to.x*dir.z-to.z*dir.x,travel) && d.clock>=c.retry){
                    c.retry=d.clock+3;
                    CampaignLift.materialize(l,d,c,watcher,ramp,Math.toDegrees(Math.atan2(-dir.x,dir.z)),plane==null?0L:plane.id());
                }
                // Leave a blocked load aboard for GaDropRun's go-around without
                // preventing a later cargo on this run from using its own pad.
                if(c.state!=ABOARD)break;
                continue;
            }
            Vec3 v=c.pad.subtract(ramp);
            if(crossed(v.dot(dir),v.x*dir.z-v.z*dir.x,travel) && ramp.y>c.pad.y+24){
                c.release(ramp,d.clock);
            }
            break;
        }
        if(plane==null && position.subtract(zone).dot(dir)>AirdropCatalog.EXIT_DIST)destroy(l,false);
        return attempted;
    }
    CompoundTag tag(){
        var t=new CompoundTag();t.putLong("id",contact);t.putUUID("key",key);t.putLong("created",created);
        t.putInt("side",side);t.putBoolean("gone",gone);
        if(position!=null){
            CampaignUnit.vector(t,"p",position);CampaignUnit.vector(t,"dir",dir);
            CampaignUnit.vector(t,"zone",zone);CampaignUnit.vector(t,"v",velocity);
        }
        var list=new ListTag();for(var c:cargo)list.add(c.tag());t.put("cargo",list);
        return t;
    }
    static LiftFlight load(CompoundTag t){
        if(!t.hasUUID("key") || !CampaignSavedData.contactId(t.getLong("id")))return null;
        var f=new LiftFlight(t.getLong("id"),t.getUUID("key"),t.getLong("created"),t.getInt("side"));
        f.gone=t.getBoolean("gone");
        if(t.contains("px")){
            f.position=CampaignUnit.vector(t,"p");f.dir=CampaignUnit.vector(t,"dir");
            f.zone=CampaignUnit.vector(t,"zone");f.velocity=CampaignUnit.vector(t,"v");
            if(!CampaignIntel.inWorld(f.position) || !Double.isFinite(f.position.y+f.dir.lengthSqr()+f.velocity.lengthSqr())
                || !CampaignIntel.inWorld(f.zone) || Math.abs(f.dir.length()-1)>.01)return null;
        }
        for(Tag a:t.getList("cargo",Tag.TAG_COMPOUND)){
            LiftCargo c=LiftCargo.load((CompoundTag)a);
            if(c!=null && f.cargo.size()<2){c.home=f.friendly();f.cargo.add(c);}
        }
        return f.cargo.isEmpty()?null:f;
    }
}
