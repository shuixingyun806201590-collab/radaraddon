package com.yourname.radaraddon.testflight.craft;

import com.yourname.radaraddon.rotor.HeliRotorBlockEntity;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsRotorInducer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;

import static com.yourname.radaraddon.testflight.craft.FlightLaw.*;

/** Server thread. Seat ownership follows the existing single-pilot lease. */
final class RotorRig {
    final List<HeliRotorBlockEntity> rotors=new ArrayList<>();
    private VsRotorInducer driver;
    int mains;
    private boolean tail,armed;
    private double capacity,rated,rpm,weight=Double.NaN,clearance=Double.NaN;
    private double thrustScale=1;
    private int heldTicks,landed;
    private boolean brake;
    private double roll,tailAuthority;
    private RotorSteering steering=new RotorSteering();
    private float tailSpin;
    double pitch(){return steering.pitch;}
    double heading(){return steering.yaw;}
    private double height=Double.NaN, sightY=Double.NaN;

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
        capacity=rated=rpm=0;
        for(var r:rotors){
            if(!r.kind().isTail()){
                double lift=r.seatCapacity();
                rated+=r.maxThrustNewtons();
                if(lift>0)live++;
                capacity+=lift;
                rpm+=r.seatSpin()*HeliRotorBlockEntity.FULL_RPM;
            }
        }
        rpm/=mains;
        tailAuthority=0;
        tailSpin=0;
        for(var r:rotors)if(r.kind().isTail()){
            float spin=r.seatSpin();
            tailSpin=Math.max(tailSpin,spin);
            tailAuthority=Math.max(tailAuthority,Math.min(1,spin*2)*r.getIntegrity());
        }
        boolean poweredTail=tailAuthority>0;
        if(a.live!=live || tail!=poweredTail)a.dirty=true;
        a.live=live;
        tail=poweredTail;
    }

    static double terrain(ServerLevel level,Object ship){
        var p=VsPhysics.worldPos(ship);
        if(p==null)return Double.NaN;
        int x=(int)Math.floor(p.x),z=(int)Math.floor(p.z);
        var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
        double ground=chunk==null?VsPhysics.groundAhead(level,p.x,p.z)
            :chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,x&15,z&15)+1;
        var bounds=VsPhysics.worldBounds(ship);
        return (bounds==null?p.y:bounds.minY)-ground;
    }

    private void weigh(CraftLease s){
        // VsPhysics.mass can substitute a 100 t placeholder. Never use it for a load warning.
        double kg=driver.massOrNaN();
        if(!Double.isFinite(kg))kg=VsPhysics.inertiaMassOrNaN(s.ship);
        weight=kg*RotorLaw.GRAVITY;
    }

    private static double mainPower(CraftLease s,Vec3 pos){
        double density=airDensity(pos==null?64:pos.y);
        return s.health.thrustScale()*CraftMix.propellerFactor(density);
    }

    void start(CraftLease s){
        driver=VsPhysics.rotorController(s.ship);
        clearance=terrain(s.origin,s.ship);
        weigh(s);
        armed=s.engine.on() && PropellerEngine.resumeFlight(VsPhysics.linearVelocity(s.ship).length(),clearance);
        s.targetSpeed=0;
        steering.start(s.aimYaw,s.aimPitch);
        s.autoThrottle=false;
        thrustScale=mainPower(s,VsPhysics.worldPos(s.ship));
        double lift=capacity*thrustScale;
        s.throttle=armed && lift>0 && Double.isFinite(weight)?clamp(weight/lift,0,1):0;
    }

    void resume(RotorRig old,CraftLease s,double climb,boolean hover,double collective){
        armed=old.armed;
        steering=old.steering;
        roll=old.roll;
        height=old.height;
        sightY=old.sightY;
        s.autoThrottle=hover;
        s.throttle=collective;
        s.targetSpeed=climb;
    }

    void input(CraftLease s,int keys,int wheel){
        if(!s.engine.on())return;
        if((keys&RotorLaw.SIGHT_HOLD)!=0)return;
        if((keys&128)!=0 || (keys&1024)!=0 && s.autoThrottle){
            s.autoThrottle=(keys&128)!=0 && !s.autoThrottle;
            if(!s.autoThrottle && armed && driver.fraction()>0)s.throttle=driver.fraction();
            height=Double.NaN;
            roll=0;
            steering.resetPitch(s.aimPitch);
            s.targetSpeed=0;
            heldTicks=0;
            brake=true;
        }else if(s.autoThrottle){
            s.targetSpeed=Math.min(CraftSpeedLimit.effective(s.origin.getServer(),s.player),
                    RotorLaw.climb(s.targetSpeed,wheel,step(s.plane)));
        }else if(wheel!=0)s.throttle=RotorLaw.collective(s.throttle,wheel,weight,capacity*thrustScale,s.plane.step());
        if(wheel>0 || (keys&1)!=0)armed=capacity>0 || armed;
    }

    private static int step(Airframe a){return a.step()==1?1:a.step()==10?3:2;}

    void update(CraftLease s,long now){
        var a=s.plane;
        sample(a);
        if(s.origin.getGameTime()%4==0){
            clearance=terrain(s.origin,s.ship);
            weigh(s);
        }
        if(Double.isFinite(clearance))s.airborne=clearance>1.5;
        if(!s.engine.on()){
            driver.stop();
            armed=brake=false;
            height=sightY=Double.NaN;
            heldTicks=landed=0;
            roll=0;
            steering.start(s.aimYaw,s.aimPitch);
            for(var r:rotors)r.seatDrive(0,s.engine.phase());
            return;
        }
        double spin=s.engine.speed();
        var pos=VsPhysics.worldPos(s.ship);
        thrustScale=mainPower(s,pos);
        double available=capacity*spin;
        int k=now-s.lastInput>400000000L?0:s.keys;
        // Match the physics transform's centre of mass, not the rotated shipyard box centre.
        var origin=(k&RotorLaw.SIGHT_HOLD)!=0 && !Double.isFinite(sightY)
                ? com.yourname.radaraddon.vs2.VS2ReflectionHelper.getTickPositionInWorld(s.ship) : null;
        sightY=RotorLaw.sightHeight(sightY,origin==null?Double.NaN:origin.y,k,armed);
        boolean sight=Double.isFinite(sightY);
        if(sight)k&=512|256; // rudder only, preserve normal trim and the pilot's hover mode
        if(brake){
            brake=(k&60)!=0;
            k&=~60;
        }
        double lift=axis(k,1,2);
        double forward=axis(k,4,8),right=axis(k,32,16);
        double level=a.cfg.contains("level")?a.cfg.getInt("level")*.5:1;
        steering.update(s.aimYaw,s.aimPitch,axis(k,512,256),forward,s.manual,s.autoThrottle || sight);
        if(!sight && !s.autoThrottle){
            if(right!=0)roll=clamp(roll+right*4,-65,65);
            else if(!s.manual)roll=approach(roll,0,2*level,2*level);
        }
        if(sight)heldTicks=0;
        else if(s.autoThrottle){
            if(lift!=0 && heldTicks++%4==0)s.targetSpeed=RotorLaw.climb(s.targetSpeed,(int)lift,1);
            if(lift==0)heldTicks=0;
            s.throttle=driver.fraction();
        }else if(lift!=0 && heldTicks++%2==0)
            s.throttle=RotorLaw.collective(s.throttle,(int)lift,weight,capacity*thrustScale,1);
        else if(lift==0)heldTicks=0;

        if(!armed && Double.isFinite(clearance) && clearance>2 && VsPhysics.linearVelocity(s.ship).y<-.5)armed=true;
        if(!sight && armed && s.autoThrottle && s.targetSpeed<0 && clearance<1.2
                && Math.abs(VsPhysics.linearVelocity(s.ship).y)<.18){
            if(++landed>=20)armed=false;
        }else landed=0;
        if(!armed){
            s.targetSpeed=0;
            s.throttle=0;
        }
        // Capture altitude only after decelerating, so stopping a climb never snaps back.
        double cap=CraftSpeedLimit.effective(s.origin.getServer(),s.player);
        s.targetSpeed=Math.min(s.targetSpeed,cap);
        double climb=s.targetSpeed;
        if(sight || !armed || !s.autoThrottle || climb!=0 || available*thrustScale<weight || pos==null)height=Double.NaN;
        else{
            if(!Double.isFinite(height) && Math.abs(VsPhysics.linearVelocity(s.ship).y)<.35)height=pos.y;
            if(Double.isFinite(height))climb=clamp((height-pos.y)*.8,-2,2);
        }
        if(s.autoThrottle && climb<0 && Double.isFinite(clearance) && clearance<5)
            climb=Math.max(climb,-Math.max(.65,clearance*.8));
        if(armed && available>0 && (sight || s.autoThrottle || s.throttle>0 || clearance>1.5)){
            VsPhysics.wake(s.ship);
            driver.drive(available,thrustScale,tailAuthority*spin,Math.atan2(a.forward.x,a.forward.z),Math.toRadians(steering.yaw),
                Math.toRadians(steering.pitch),Math.toRadians(roll),forward,right,climb,s.autoThrottle || sight,s.throttle,a.aid,clamp(level,.5,1.5),sightY,cap);
        }else driver.stop();
        double yawError=Math.IEEEremainder(steering.yaw-currentHeading(s),360);
        double rudder=Math.min(1,Math.abs(yawError)/30);
        // Per-block readout only. The physics driver applies the disk force once.
        for(var r:rotors)r.seatDrive(r.kind().isTail()?rudder:s.throttle*thrustScale,s.engine.phase());
    }

    private static double currentHeading(CraftLease s){
        var nose=s.plane.orientation(s.ship).transform(new org.joml.Vector3d(0,0,1));
        return Math.toDegrees(Math.atan2(-nose.x,nose.z));
    }

    int[] layout(BlockPos seat){
        int[] data=new int[6*rotors.size()];int i=0;
        for(var r:rotors){
            var p=r.getBlockPos().subtract(seat);
            data[i++]=p.getX();data[i++]=p.getY();data[i++]=p.getZ();
            data[i++]=r.kind().isTail()?6:r.kind().isLarge()?5:4;
            data[i++]=r.kind().blades;data[i++]=r.seatSpin()>0?2:0;
        }
        return data;
    }

    CompoundTag telemetry(CompoundTag data,double spin){
        if(data==null)data=new CompoundTag();
        data.putBoolean("armed",armed);
        data.putInt("rpm",(int)Math.round(rpm*spin));
        data.putBoolean("tail",tail && spin>0);
        data.putInt("tailRpm",(int)Math.round(tailSpin*spin*HeliRotorBlockEntity.FULL_RPM));
        data.putBoolean("hasTail",rotors.size()>mains);
        boolean known=Double.isFinite(weight) && weight>0;
        data.putDouble("mass",known?weight/RotorLaw.GRAVITY:0);
        // Slow startup is not damage. Only full-speed capacity determines warnings.
        double lift=capacity*thrustScale;
        data.putDouble("liftKg",lift*spin/RotorLaw.GRAVITY);
        data.putInt("trim",known && lift>0?(int)Math.round(100*weight/lift):-1);
        data.putBoolean("weak",RotorLaw.insufficient(capacity,weight));
        data.putBoolean("overload",RotorLaw.insufficient(rated,weight));
        data.putDouble("clearance",clearance);
        return data;
    }

    void release(){
        sightY=Double.NaN;
        if(driver!=null)driver.stop();
        for(var r:rotors)r.releaseSeatDrive();
    }
}
