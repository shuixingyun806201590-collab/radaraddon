package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeLine;
import com.yourname.radaraddon.linecharge.LineChargeServer;
import java.util.ArrayDeque;
import java.util.Collection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * UR77-4 launch, display only (user 10-28 "重置一下发射动画和飞行动画 它现在没发射音效"): when the motor lights (IGNITE_TICKS) a
 * back-blast flame, a smoke cone out of the rails' rear and dust round the bay, the launch bang and the motor roar following the
 * rocket (LineChargeRocketSound); in flight a flame at the tail and a smoke trail along the display arc. Same particle and
 * sound sets as the mod's other rockets (S-25 trail, launcher sounds). One global smoke budget for all lines.
 */
public final class LineChargeLaunchFx {
    /** Smoke puffs alive at once, all lines together. */
    public static final int MAX_SMOKE=480;
    /** An ignition seen later than this (late sync, lag) plays nothing; a trail first seen later starts at the rocket. */
    private static final int LATE=10;
    /** Trail puff spacing (m): dense while the motor boosts (first BOOST_LEN m), sparser after; drawn within FAR of the camera. */
    private static final double STEP=1.2,STEP_LATE=2.4,BOOST_LEN=40,FAR=256;
    /** Lifetimes of the smoke particles used, to count what is alive (Newsmoke2Particle / Newsmoke4Particle). */
    private static final int TRAIL_LIFE=134,CLOUD_LIFE=200;
    private static final ArrayDeque<long[]> ALIVE=new ArrayDeque<>();
    private static int smoke;
    private LineChargeLaunchFx(){}

    static void clear(){ALIVE.clear();smoke=0;}

    static void tick(Collection<LineChargeClientLine> lines){
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if(level==null||mc.player==null){clear();return;}
        long now=level.getGameTime();
        while(!ALIVE.isEmpty()&&ALIVE.peekFirst()[0]<=now)smoke-=(int)ALIVE.pollFirst()[1];
        Vec3 cam=mc.gameRenderer.getMainCamera().getPosition();
        for(LineChargeClientLine l:lines){
            if(l.a.length==0)continue;
            long since=now-l.fireTick;
            if(!l.ignited&&since>=LineChargeGeometry.IGNITE_TICKS){
                l.ignited=true;
                if(since<=LineChargeGeometry.IGNITE_TICKS+LATE&&l.state==LineChargeLine.DEPLOYING)ignite(mc,level,l,cam,now);
            }
            if(l.flying(now))trail(level,l,cam,now);
        }
    }

    /** Motor lit with the rocket still at the rails' rear: back-blast, smoke, dust, the bang and the roar. */
    private static void ignite(Minecraft mc,ClientLevel level,LineChargeClientLine l,Vec3 cam,long now){
        double[] r=l.rail();
        double back=Ur77Model.slideLength();
        Vec3 exit=new Vec3(l.ox,l.oy,l.oz),rear=along(exit,r,-back),blast=along(exit,r,-back-.6);
        play(level,rear,MianbaosModernwarfareModSounds.ROCKET_LAUNCHER.get(),5f,.8f);
        SoundEvent motor=MianbaosModernwarfareModSounds.MISSILE_LAUNCHER.get();
        if(motor!=null)mc.getSoundManager().play(new LineChargeRocketSound(l,motor,rear));
        if(blast.distanceToSqr(cam)>FAR*FAR)return;
        RandomSource rnd=level.random;
        add(level,MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_4.get(),blast,0,0,0);
        // Smoke cone out of the rails' rear (Newsmoke4 scales its velocity by 0.05).
        int cone=0;
        for(int i=0;i<10&&smoke+cone<MAX_SMOKE;i++,cone++){
            double sp=6+rnd.nextDouble()*7;
            add(level,MianbaosModernwarfareModParticleTypes.NEWSMOKE_4.get(),blast,
                -r[0]*sp+(rnd.nextDouble()-.5)*5,-r[1]*sp+rnd.nextDouble()*3,-r[2]*sp+(rnd.nextDouble()-.5)*5);
        }
        // Dust thrown out round the bay (Newsmoke2 scales by 0.035).
        int dust=0;
        for(int i=0;i<12&&smoke+cone+dust<MAX_SMOKE;i++,dust++){
            double yaw=rnd.nextDouble()*Math.PI*2,sp=8+rnd.nextDouble()*10;
            add(level,MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),new Vec3(blast.x,l.oy-LineChargeServer.EXIT_Y+.2,blast.z),
                Math.cos(yaw)*sp,1+rnd.nextDouble()*2,Math.sin(yaw)*sp);
        }
        count(now+CLOUD_LIFE,cone);count(now+TRAIL_LIFE,dust);
    }

    /** Flame at the tail every tick; a smoke puff every STEP metres flown since the last tick. */
    private static void trail(ClientLevel level,LineChargeClientLine l,Vec3 cam,long now){
        double head=l.head(now);
        if(Double.isNaN(l.trailTo))l.trailTo=now-l.fireTick>LineChargeGeometry.RELEASE_TICKS+LATE?head:0;
        Vec3 tail=point(l,head);
        if(tail.distanceToSqr(cam)<FAR*FAR){
            double len=l.flight(),slope=LineChargeGeometry.flightSlope(head,len,l.ropeY(len)-l.oy,l.climb),c=1/Math.sqrt(1+slope*slope);
            add(level,MianbaosModernwarfareModParticleTypes.ROCKETMISSILETRAIL_3.get(),along(tail,new double[]{l.dx*c,slope*c,l.dz*c},-.3),0,0,0);
        }
        RandomSource rnd=level.random;
        int n=0;
        for(double step=step(l.trailTo);l.trailTo+step<=head;step=step(l.trailTo)){
            l.trailTo+=step;
            Vec3 p=point(l,l.trailTo);
            if(smoke+n>=MAX_SMOKE||p.distanceToSqr(cam)>FAR*FAR)continue;
            add(level,MianbaosModernwarfareModParticleTypes.NEWSMOKE_2.get(),p,(rnd.nextDouble()-.5)*2,(rnd.nextDouble()-.5)*2,(rnd.nextDouble()-.5)*2);
            n++;
        }
        count(now+TRAIL_LIFE,n);
    }
    private static double step(double a){return a<BOOST_LEN?STEP:STEP_LATE;}
    /** Rocket tail on the display flight at a. */
    private static Vec3 point(LineChargeClientLine l,double a){return new Vec3(l.x(a),l.rocketY(a),l.z(a));}
    private static Vec3 along(Vec3 p,double[] d,double s){return new Vec3(p.x+d[0]*s,p.y+d[1]*s,p.z+d[2]*s);}
    private static void count(long until,int n){if(n>0){smoke+=n;ALIVE.addLast(new long[]{until,n});}}
    private static void add(ClientLevel level,ParticleOptions type,Vec3 p,double vx,double vy,double vz){
        if(type!=null)level.addParticle(type,true,p.x,p.y,p.z,vx,vy,vz);
    }
    private static void play(ClientLevel level,Vec3 p,SoundEvent s,float vol,float pitch){
        if(s!=null)level.playLocalSound(p.x,p.y,p.z,s,SoundSource.BLOCKS,vol,pitch,false);
    }
}
