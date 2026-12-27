package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.ai.ground.GroundDriveIntent;
import com.yourname.radaraddon.ai.ground.GroundNavGoto;
import com.yourname.radaraddon.ai.ground.GroundPilots;
import com.yourname.radaraddon.ai.ground.core.GroundCoreBlockEntity;
import com.yourname.radaraddon.ai.ground.gun.GroundGunRegistry;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.core.Direction;
import java.util.ArrayList;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vehicle.wheel.GiantSprocketBlockEntity;
import com.yourname.radaraddon.vehicle.wheel.TrackBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Single owner: a campaign slot, or for a player support vehicle its authenticated core. */
final class FrontService {
    private static final String KEY="FrontService100";
    private final FrontWear wear=new FrontWear();
    private long last=-1, nextScan=-1, saved=-1;
    private boolean restore, loaded, dirty;
    // Physical damage remains in the blocks of a rebound ship. Only replay its accounting debit.
    private double rebound = -1;
    void rebind(double debit) { rebound = Math.max(0, Math.min(loss(), debit)); }
    double debit(long id) { return restore ? (rebound < 0 ? loss() : rebound) : AiCombatMass.groundWear(id); }
    private int severity;
    // Store only immutable yard positions. No BE or ship references survive a park or rebind.
    private final ArrayList<BlockPos> trackCells=new ArrayList<>();
    private long rebuild=-1;
    boolean busy(){return wear.busy();}
    boolean canFire(){return wear.canFire();}
    boolean canRequest(){return wear.canRequest();}
    boolean request(){
        if(!wear.request())return false;
        dirty=true;
        return true;
    }
    double loss(){return wear.loss();}
    void hit(double fraction){wear.impact(fraction,true);}
    String status(){
        String phase=switch(wear.state()){
            case FrontWear.FIELD -> "战地抢修";
            case FrontWear.TOW -> "拖曳后撤";
            case FrontWear.RECOVER -> "回收整备";
            default -> "";
        };
        if(!busy() && loss()==0 && wear.turret()==0 && wear.tracks()==0)return "";
        String text="车体"+Math.round(100*(1-loss()))+"%";
        if(wear.tracks()!=0)text+=wear.tracks()==FrontWear.BROKEN?" 断履":" 履带受损";
        if(wear.turret()>0)text+=" 炮塔失效"+((wear.turret()+19)/20)+"秒";
        if(busy())text+=" "+phase+((wear.remaining()+19)/20)+"秒";
        else if(wear.cooldown()>0)text+=" 维修冷却"+((wear.cooldown()+19)/20)+"秒";
        return text;
    }
    void save(CompoundTag root){
        var tag=new CompoundTag();
        tag.putIntArray("parts",wear.snapshot());
        tag.putDouble("loss",wear.loss());
        root.put(KEY,tag);
    }
    void load(CompoundTag root){
        var tag=root.getCompound(KEY);
        double old=root.contains("loss")?root.getDouble("loss"):root.getDouble("carried80");
        wear.restore(tag.contains("loss")?tag.getDouble("loss"):old/FrontHull.MAX,tag.getIntArray("parts"));
        restore=wear.loss()>0;
        loaded=true;
        last=nextScan=-1;
    }
    void copy(FrontService previous){
        wear.restore(previous.loss(),previous.wear.snapshot());
        restore=wear.loss()>0;
        last=nextScan=-1;
    }
    private int elapsed(long now){
        int ticks=last<0?0:(int)Math.max(0,Math.min(100,now-last));
        last=now;
        return ticks;
    }
    int remote(long now){
        wear.advance(elapsed(now));
        return wear.pull();
    }
    boolean support(ServerLevel level,FriendlyTank t,GroundCoreBlockEntity core){
        if(!loaded)load(core.getPersistentData());
        long now=level.getGameTime();
        if(last==now)return canFire();
        if(last<0 || now-last>=(busy()?5:10)){
            Object ship=VsPhysics.loadedShipById(level,t.ship);
            if(ship==null)return false;
            if(busy() && (t.routed!=null || t.approach.engaged()))FriendlyArmor.stop(t);
            live(level,t.ship,ship,false);
        }
        if(dirty && (saved<0 || now-saved>=20)){
            save(core.getPersistentData());core.setChanged();
            dirty=false;saved=now;
        }
        return canFire();
    }

    void live(ServerLevel level,long id,Object ship,boolean parking){
        long now=level.getGameTime();
        int dt=elapsed(now);
        if(restore && (debit(id)<=0 || AiCombatMass.restoreGroundWear(id,debit(id))))restore=false;
        double before=loss();
        boolean active=busy() || wear.cooldown()>0 || wear.turret()>0;
        var gun=GroundGunRegistry.get(id);
        double measured=AiCombatMass.groundWear(id);
        // Guard cannons have their own mount outside GroundGunRegistry. Use the same
        // damage bands as the parked hull when that mount supplies no module clock.
        if(measured>before+1e-7)wear.impact(measured,gun==null);
        boolean repaired=wear.advance(measured>before+1e-7?0:dt);
        if(repaired){
            AiCombatMass.repairGroundWear(id,before-loss());
            GroundPilots.post(id,GroundDriveIntent.STOP,now);
        }
        wear.pull();
        int timer=0;
        if(gun!=null && gun.level()==level){
            long end=Math.max(gun.gunnery().damagedUntil,gun.mount().jamUntil);
            if(end>now)timer=(int)Math.min(200,end-now);
        }
        int previous=wear.tracks();
        if(parking || repaired || now>=nextScan){
            nextScan=now+40+Math.floorMod(id,11);
            inspect(level,id,ship,repaired);
            wear.modules(severity,timer);
        }else wear.modules(0,timer);
        dirty|=active || before!=loss() || timer>0 || previous!=wear.tracks();
        if(parking)trackCells.clear();
        if(!parking && busy()){
            if(GroundNavGoto.active(id))GroundNavGoto.stop(id);
            if(!wear.pulling() || !pull(level,ship,id,now))
                GroundPilots.post(id,GroundDriveIntent.STOP,now);
        }
    }

    private void inspect(ServerLevel level,long id,Object ship,boolean repair){
        severity=0;
        if(!(VsPhysics.shipLevel(level,ship) instanceof ServerLevel yard))return;
        var bounds=VsPhysics.localBounds(ship);
        if(bounds==null || bounds.getXsize()>96 || bounds.getZsize()>96)return;
        int x0=(int)Math.floor(bounds.minX),z0=(int)Math.floor(bounds.minZ);
        int x1=(int)Math.floor(bounds.maxX),z1=(int)Math.floor(bounds.maxZ);
        // Track row accessors may touch adjacent connected track cells inside this hull.
        // An absent bordering shipyard chunk outside the hull must not disable giant belts.
        boolean rowsReady=true;
        for(int x=x0>>4;x<=x1>>4;x++)for(int z=z0>>4;z<=z1>>4;z++)
            if(yard.getChunkSource().getChunkNow(x,z)==null)rowsReady=false;
        if(repair || level.getGameTime()>=rebuild){
            trackCells.clear();
            ExistingBlockEntities.forEachBox(yard,x0,(int)Math.floor(bounds.minY),z0,x1,(int)Math.floor(bounds.maxY),z1,be->{
                if(!be.isRemoved() && (be instanceof TrackBlockEntity || be instanceof GiantSprocketBlockEntity)
                        && VsPhysics.shipId(VsPhysics.shipAt(yard,be.getBlockPos()))==id)trackCells.add(be.getBlockPos().immutable());
            });
            rebuild=level.getGameTime()+(trackCells.isEmpty()?100:400);
        }
        for(BlockPos pos:trackCells){
            var be=ExistingBlockEntities.get(yard,pos);
            if(be==null || be.isRemoved()){rebuild=-1;continue;}
            if(rowsReady && be instanceof TrackBlockEntity track && track.damaged()){
                if(repair)track.repairRowNow();
                else severity=Math.max(severity,track.beltOff() || track.roadHp()<=0 || track.endHp()<=0
                        ?FrontWear.BROKEN:FrontWear.WORN);
            }else if(be instanceof GiantSprocketBlockEntity giant && giant.damaged()){
                if(repair)giant.repairNow();
                else severity=Math.max(severity,giant.layout()!=null && giant.damage().disabled(giant.layout())
                        ?FrontWear.BROKEN:FrontWear.WORN);
            }
        }
    }

    /** Winch along the body axis. No teleport, tickets or helper vehicle. A blocked tow finishes in place. */
    private boolean pull(ServerLevel level,Object ship,long id,long now){
        var pilot=GroundPilots.pilot(id);
        var state=pilot==null?null:pilot.lastState();
        if(state==null || !Double.isFinite(state.yaw()) || Math.abs(state.pitch())>.55 || Math.abs(state.roll())>.55)return false;
        double x=-Math.sin(state.yaw()),z=Math.cos(state.yaw());
        var at=VsPhysics.worldPos(ship);
        var box=VsPhysics.worldBounds(ship);
        if(!CampaignIntel.inWorld(at) || box==null)return false;
        if(pilot.waitingForTraffic(now) || Math.abs(state.speed())>2.25 || Math.abs(state.lateral())>1)return false;
        var swept=box.expandTowards(x*5,0,z*5).inflate(5.5,1,5.5);
        for(var player:level.players())
            if(!player.isSpectator() && swept.contains(player.position()))return false;
        for(Object other:VsPhysics.loadedShips(level)){
            if(VsPhysics.shipId(other)==id)continue;
            var obstacle=VsPhysics.worldBounds(other);
            if(obstacle!=null && obstacle.intersects(swept))return false;
        }
        // Conservative tow: tread-width samples over the full braking distance, using ready chunks only.
        double rear=pilot.model().length*.5, half=pilot.model().width*.5;
        var p=new BlockPos.MutableBlockPos();
        for(double across=-half;across<=half;across+=1)for(double back=rear-1;back<=rear+5;back+=1){
            int bx=(int)Math.floor(at.x+x*back-z*across),bz=(int)Math.floor(at.z+z*back+x*across);
            p.set(bx,0,bz);
            if(!level.getWorldBorder().isWithinBounds(p) || !level.isPositionEntityTicking(p))return false;
            var chunk=level.getChunkSource().getChunkNow(bx>>4,bz>>4);
            if(chunk==null)return false;
            int y=chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx&15,bz&15);
            if(Math.abs(y+1-box.minY)>1.1)return false;
            var floor=chunk.getBlockState(p.set(bx,y,bz));
            if(!floor.getFluidState().isEmpty() || !floor.isFaceSturdy(chunk,p,Direction.UP))return false;
        }
        double mass=VsPhysics.mass(ship);
        if(!(mass>1) || !Double.isFinite(mass) || !Double.isFinite(state.speed()))return false;
        double pull=Math.max(0,Math.min(3,2*(1.8+state.speed())));
        GroundPilots.post(id,GroundDriveIntent.curvature(0,-1.8),now);
        if(pull>0)VsPhysics.applyForce(ship,new Vec3(x*pull*mass,0,z*pull*mass));
        return true;
    }
}
