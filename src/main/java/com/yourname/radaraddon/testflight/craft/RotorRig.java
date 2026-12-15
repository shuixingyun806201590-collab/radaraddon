package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsRotorInducer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.*;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

/** Server thread. Seat ownership follows the existing single-pilot lease. */
final class RotorRig {
    final List<HeliRotorBlockEntity> rotors=new ArrayList<>();
    private VsRotorInducer driver;
    int mains;
    private boolean tail,armed;
    private double capacity,rpm,weight,heading,clearance=Double.NaN;
    private int heldTicks,landed;
    private boolean brake;
    double heading(){return heading;}
    private double height=Double.NaN;

    static RotorRig find(ServerLevel level,Object ship){
        long id=VsPhysics.shipId(ship);
        var rig=new RotorRig();
        for(long key:VsPhysics.activeChunks(ship)){
            var chunk=level.getChunkSource().getChunkNow(ChunkPos.getX(key),ChunkPos.getZ(key));
            if(chunk==null)continue;
            for(var b:chunk.getBlockEntities().values()){
                if(!(b instanceof HeliRotorBlockEntity r) || r.isRemoved()
                    || VsPhysics.shipId(VsPhysics.shipAt(level,r.getBlockPos()))!=id)continue;
                rig.rotors.add(r);
                if(!r.kind().isTail())rig.mains++;
            }
        }
        if(rig.mains==0)return null;
        rig.rotors.sort(Comparator.comparingLong(r->r.getBlockPos().asLong()));
        return rig;
    }

    boolean refresh(Airframe a,ServerLevel l){
        for(var r:rotors)if(r.isRemoved() || r.getLevel()!=l || !l.hasChunkAt(r.getBlockPos())
            || VsPhysics.shipId(VsPhysics.shipAt(l,r.getBlockPos()))!=a.id)return false;
        sample(a);
        return true;
    }

    private void sample(Airframe a){
        int live=0;
        capacity=rpm=0;
        boolean poweredTail=false;
        for(var r:rotors){
            double lift=r.seatCapacity();
            if(r.kind().isTail())poweredTail|=lift>0;
            else{
                if(lift>0)live++;
                capacity+=lift;
                rpm+=r.getRpm();
            }
        }
        rpm/=mains;
        if(a.live!=live || tail!=poweredTail)a.dirty=true;
        a.live=live;
        tail=poweredTail;
    }

    private void terrain(CraftLease s){
        var p=VsPhysics.worldPos(s.ship);
        if(p==null){clearance=Double.NaN;return;}
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        var chunk=s.origin.getChunkSource().getChunkNow(x>>4,z>>4);
        double ground=chunk==null?VsPhysics.groundAhead(s.origin,p.x,p.z)
            :chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        var bounds=VsPhysics.worldBounds(s.ship);
        clearance=(bounds==null?p.y:bounds.minY)-ground;
    }

    void start(CraftLease s){
        terrain(s);
        weight=VsPhysics.mass(s.ship)*10;
        var vel=VsPhysics.linearVelocity(s.ship);
        armed=Double.isFinite(clearance)?clearance>1.5:vel.length()>3;
        s.targetSpeed=0;
        heading=s.aimYaw;
        driver=VsPhysics.rotorController(s.ship);
    }

    void resume(RotorRig old,CraftLease s,double climb){
        armed=old.armed;
        heading=old.heading;
        s.targetSpeed=climb;
    }

    void input(CraftLease s,int keys,int wheel){
        if((keys&1024)!=0){
            s.autoThrottle=!s.autoThrottle;
            s.targetSpeed=0;
        }
        if((keys&128)!=0){
            s.autoThrottle=true;
            s.targetSpeed=0;
            heldTicks=0;
            brake=true;
        }else if(s.autoThrottle){
            s.targetSpeed=RotorLaw.climb(s.targetSpeed,wheel,step(s.plane));
        }else s.throttle=adjust(s.throttle,wheel,.05,1);
        if(wheel>0 || (keys&1)!=0)armed=capacity>0 || armed;
    }

    private static int step(Airframe a){return a.step()==1?1:a.step()==10?3:2;}

    void update(CraftLease s,long now){
        var a=s.plane;
        sample(a);
        if(s.origin.getGameTime()%4==0){
            terrain(s);
            weight=VsPhysics.mass(s.ship)*10;
        }
        int k=now-s.lastInput>400000000L?0:s.keys;
        if(brake){
            brake=(k&60)!=0;
            k&=~60;
        }
        double lift=axis(k,1,2);
        double forward=axis(k,4,8),right=axis(k,32,16);
        if(s.manual)heading=Math.IEEEremainder(heading+axis(k,512,256)*3,360);
        else heading=s.aimYaw;
        if(s.autoThrottle){
            if(lift!=0 && heldTicks++%4==0)s.targetSpeed=RotorLaw.climb(s.targetSpeed,(int)lift,1);
            if(lift==0)heldTicks=0;
            s.throttle=driver.fraction();
        }else s.throttle=clamp(s.throttle+lift*.015,0,1);

        if(!armed && Double.isFinite(clearance) && clearance>2 && VsPhysics.linearVelocity(s.ship).y<-.5)armed=true;
        if(armed && s.autoThrottle && s.targetSpeed<0 && clearance<1.2
                && Math.abs(VsPhysics.linearVelocity(s.ship).y)<.18){
            if(++landed>=20)armed=false;
        }else landed=0;
        if(!armed){
            s.targetSpeed=0;
            s.throttle=0;
        }
        // Capture altitude only after decelerating, so stopping a climb never snaps back.
        double climb=s.targetSpeed;
        var pos=VsPhysics.worldPos(s.ship);
        if(!armed || !s.autoThrottle || climb!=0 || capacity<weight || pos==null)height=Double.NaN;
        else{
            if(!Double.isFinite(height) && Math.abs(VsPhysics.linearVelocity(s.ship).y)<.35)height=pos.y;
            if(Double.isFinite(height))climb=clamp((height-pos.y)*.8,-2,2);
        }
        if(s.autoThrottle && climb<0 && Double.isFinite(clearance) && clearance<5)
            climb=Math.max(climb,-Math.max(.65,clearance*.8));
        if(armed && capacity>0 && (s.autoThrottle || s.throttle>0)){
            VsPhysics.wake(s.ship);
            double level=a.cfg.contains("level")?a.cfg.getInt("level")*.5:1;
            driver.drive(capacity,tail,Math.atan2(a.forward.x,a.forward.z),Math.toRadians(heading),
                forward,right,climb,s.autoThrottle,s.throttle,a.aid,clamp(level,.5,1.5));
        }else driver.stop();
        for(var r:rotors)r.seatDrive(s.throttle);
    }

    int[] layout(BlockPos seat){
        int[] data=new int[6*rotors.size()];int i=0;
        for(var r:rotors){
            var p=r.getBlockPos().subtract(seat);
            data[i++]=p.getX();data[i++]=p.getY();data[i++]=p.getZ();
            data[i++]=r.kind().isTail()?6:r.kind().isLarge()?5:4;
            data[i++]=r.kind().blades;data[i++]=r.seatCapacity()>0?2:0;
        }
        return data;
    }

    CompoundTag telemetry(CompoundTag data){
        if(data==null)data=new CompoundTag();
        data.putBoolean("armed",armed);
        data.putInt("rpm",(int)Math.round(rpm));
        data.putBoolean("tail",tail);
        data.putBoolean("weak",capacity<weight);
        data.putDouble("clearance",clearance);
        return data;
    }

    void release(){
        if(driver!=null)driver.stop();
        for(var r:rotors)r.releaseSeatDrive();
    }
}
