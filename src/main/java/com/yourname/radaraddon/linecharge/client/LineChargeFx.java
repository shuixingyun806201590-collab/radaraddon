package com.yourname.radaraddon.linecharge.client;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.linecharge.LineChargeBlastPacket;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * Display-only line-charge blast: 45 samples from 25 m to the end over the 0.55 s sweep, reusing the mod's existing
 * explosion atlases, Warium shock rings / fragments and the JDAM near/far sounds. No damage, knockback or packets.
 * One global budget for all lines (360 fireballs, 540 fragments, 24 rings alive); distant samples are thinned first.
 */
public final class LineChargeFx {
    public static final int MAX_FIREBALLS=360,MAX_FRAGS=540,MAX_RINGS=24,SAMPLES=45;
    /** Rough particle lifetimes used to count what is still alive. */
    private static final int FIREBALL_LIFE=50,FRAG_LIFE=40,RING_LIFE=24;
    /** Events older than this when they arrive (late join, lag) draw nothing. */
    private static final int LATE=40;
    private static final List<LineChargeFxEvent> EVENTS=new ArrayList<>();
    private static final ArrayDeque<long[]> ALIVE=new ArrayDeque<>();
    private static int fireballs,frags,rings;
    private LineChargeFx(){}


    static void start(LineChargeBlastPacket m){
        if(m.end<LineChargeGeometry.CHARGE_START+1)return;
        for(LineChargeFxEvent e:EVENTS)if(e.m.id.equals(m.id))return;
        EVENTS.add(new LineChargeFxEvent(m));
    }
    static void clear(){EVENTS.clear();ALIVE.clear();fireballs=frags=rings=0;}

    static void tick(){
        Minecraft mc=Minecraft.getInstance();
        ClientLevel level=mc.level;
        if(level==null||mc.player==null){clear();return;}
        long now=level.getGameTime();
        while(!ALIVE.isEmpty()&&ALIVE.peekFirst()[0]<=now){long[] x=ALIVE.pollFirst();fireballs-=x[1];frags-=x[2];rings-=x[3];}
        Vec3 cam=mc.gameRenderer.getMainCamera().getPosition();
        for(Iterator<LineChargeFxEvent> it=EVENTS.iterator();it.hasNext();){
            LineChargeFxEvent e=it.next();
            long t=now-e.m.detonateTick;
            if(t>LineChargeGeometry.SWEEP_TICKS+2||t>LATE){it.remove();continue;}
            if(t<0)continue;
            if(!e.sounded){e.sounded=true;sounds(level,e,cam);}
            for(int i=0;i<SAMPLES;i++){
                if((e.spawned&(1L<<i))!=0)continue;
                double a=e.a(i);
                if(LineChargeGeometry.SWEEP_TICKS*(a-LineChargeGeometry.CHARGE_START)/Math.max(1,e.m.end-LineChargeGeometry.CHARGE_START)>t)break;
                e.spawned|=1L<<i;
                sample(level,e,i,e.at(a),cam,now);
            }
        }
    }

    private static void sample(ClientLevel level,LineChargeFxEvent e,int i,Vec3 p,Vec3 cam,long now){
        Random r=new Random(e.m.seed*31+i);
        double d=p.distanceTo(cam);
        // The sample's 16 m rope piece: outside the view it keeps one ground fireball; far pieces drop fragments first.
        double a0=Math.floor(e.a(i)/16)*16;
        boolean seen=d<32||LineChargeClientLines.visible(new net.minecraft.world.phys.AABB(e.at(a0),e.at(Math.min(e.m.end,a0+16))).inflate(8,10,8));
        int large=seen&&d<96?2:1,small=!seen?0:d<96?2:d<192?1:0,frag=!seen?0:d<96?10:d<192?3:0;
        int nf=0,nr=0,ng=0;
        ParticleOptions big=MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get(),little=MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
        for(int k=0;k<large+small&&fireballs+nf<MAX_FIREBALLS;k++){
            double ox=(r.nextDouble()-.5)*3,oz=(r.nextDouble()-.5)*3,oy=r.nextDouble()*(k<large?2.5:1);
            level.addParticle(k<large?big:little,true,p.x+ox,p.y+.3+oy,p.z+oz,(r.nextDouble()-.5)*.05,.02+r.nextDouble()*.06,(r.nextDouble()-.5)*.05);
            nf++;
        }
        for(int k=0;k<frag&&frags+ng<MAX_FRAGS;k++){
            double yaw=r.nextDouble()*Math.PI*2,sp=.35+r.nextDouble()*.6;
            level.addParticle(ModParticles.WARIUM_FRAG.get(),true,p.x,p.y+.4,p.z,Math.cos(yaw)*sp,.25+r.nextDouble()*.5,Math.sin(yaw)*sp);
            ng++;
        }
        // Sparse shock rings, about one per 32 m.
        if(i%8==0&&rings<MAX_RINGS&&d<256){level.addParticle(ModParticles.WARIUM_SHOCK_RING.get(),true,p.x,p.y+.5,p.z,0,0,0);nr++;}
        fireballs+=nf;frags+=ng;rings+=nr;
        ALIVE.addLast(new long[]{now+FIREBALL_LIFE,nf,0,0});
        ALIVE.addLast(new long[]{now+FRAG_LIFE,0,ng,0});
        ALIVE.addLast(new long[]{now+RING_LIFE,0,0,nr});
    }
    /** One near blast at the rope point closest to the listener, one far rumble at the middle. Never one per sample. */
    private static void sounds(ClientLevel level,LineChargeFxEvent e,Vec3 cam){
        double a=LineChargeGeometry.along(e.m.ox,e.m.oz,e.dx,e.dz,cam.x,cam.z);
        a=Math.max(LineChargeGeometry.CHARGE_START,Math.min(e.m.end,a));
        Vec3 near=e.at(a),mid=e.at((LineChargeGeometry.CHARGE_START+e.m.end)*.5);
        play(level,near,ModSounds.JDAM_EXPLODE_NEAR.get(),6f,.9f);
        play(level,mid,ModSounds.JDAM_EXPLODE_FAR.get(),24f,.8f);
    }
    private static void play(ClientLevel level,Vec3 p,SoundEvent s,float vol,float pitch){
        if(s!=null)level.playLocalSound(p.x,p.y,p.z,s,SoundSource.BLOCKS,vol,pitch,false);
    }
}
