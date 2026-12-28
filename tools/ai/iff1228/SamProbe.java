package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.JammingRegistry;
import com.yourname.radaraddon.ew.*;
import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.sensor.*;
import com.yourname.radaraddon.radar.SensorPlatform;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;

/** Isolated TK-017 dedicated-server fixture. Uses a private campaign clock and no player save state. */
@Mod.EventBusSubscriber(modid="radaraddon", value=Dist.DEDICATED_SERVER)
public final class SamProbe {
    static int ticks,checks;
    static boolean ran;
    static final Vec3 O=new Vec3(18824,470,-1512);
    static final long T=92314592;
    static void check(boolean yes,String why) {
        if(!yes)throw new AssertionError(why);
        ++checks;
    }
    static boolean hit(ServerLevel l, CampaignSavedData data, CampaignSamRadar.Channel ch, long receiver,
                       double range, boolean crossing, boolean low,boolean tor) {
        Vec3 p=O.add(range,0,0),v=crossing?new Vec3(0,0,100):new Vec3(-100,0,0);
        RadarSpan echo=new RadarSpan(T,0,0,0,0,1,1,p.x,p.y,p.z,v.x,v.y,v.z,12,5,10,600,"PLAYER",false,true,low);
        RadarFrame f=new RadarFrame(List.of(echo),null,null,null);
        return CampaignSamRadar.receive(l,data,ch,receiver,0,T,T,O,f,6500,
            EwBurnThrough.radarNoise(O,p,v,CampaignSamRules.burn(data.config,tor)),tor,false);
    }
    static long testReceiver(ServerLevel l,long tick) {
        for(long r=1;r<2000;r++){
            double draw=CampaignSamRules.roll(l.getSeed(),r,T,tick);
            if(draw>.22 && draw<.42)return r;
        }
        throw new AssertionError("draw");
    }
    @SubscribeEvent public static void run(TickEvent.LevelTickEvent e){
        if(ran||e.phase!=TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||l.players().isEmpty()||++ticks<220)return;
        if(SensorCore.snapshot(SensorPlatform.dimKey(l))==null && ticks<440)return;
        ran=true;
        BlockPos key=new BlockPos(19024,470,-1512);
        try {
            var data=new CampaignSavedData();
            long r=testReceiver(l,100);
            data.clock=100;
            check(hit(l,data,new CampaignSamRadar.Channel(),r,5000,false,true,false),"baseline");
            GroundEwIndex.upsert(l,key,O.add(200,0,0),0,0);
            check(GroundEwIndex.isAirJammed(l,O,0),"ground index");
            check(!hit(l,data,new CampaignSamRadar.Channel(),r,5000,false,true,false),"ground suppression");
            check(!hit(l,data,new CampaignSamRadar.Channel(),r,2000,false,true,true),"tor suppression");
            check(hit(l,data,new CampaignSamRadar.Channel(),r,2000,false,true,false),"PAC burn");
            GroundEwIndex.remove(l,key);
            check(!GroundEwIndex.isAirJammed(l,O,0),"remove station");
            JammingRegistry.startVictimJam(l,T,O,64,1f,10);
            check(JammingRegistry.covering(l,O)!=null && EwJamEval.at(l,O,Vec3.ZERO).inBeam,"VICTIMS");
            var jammed=new CampaignSamRadar.Channel();
            check(!hit(l,data,jammed,r,5000,false,true,false),"pod");
            data.clock=130;
            check(hit(l,data,jammed,r,2000,false,true,false) && jammed.fresh(130),"reacquire");
            JammingRegistry.stopVictimJam(l,T);
            DecoyCloudIndex.spawn(l,O.add(5000,0,0),Vec3.ZERO,CountermeasureCloud.TYPE_CHAFF,T);
            check(CampaignSamRadar.chaff(l,O,O.add(5000,0,0)),"chaff index");
            data.clock=100;
            check(hit(l,data,new CampaignSamRadar.Channel(),r,5000,false,false,false),"head");
            var cross=new CampaignSamRadar.Channel();
            data.clock=80;
            hit(l,data,cross,r,5000,true,false,false);
            data.clock=90;
            check(hit(l,data,cross,r,5000,true,false,false),"pre-notch");
            data.clock=100;
            check(!hit(l,data,cross,r,5000,true,false,false) && cross.measured==90 && cross.blindUntil==130,"notch foil");
            check(CampaignSamRadar.extrapolate(cross.measured,cross.position,cross.velocity,120,60).z==O.z+150,"INS");
            check(CampaignSamRadar.extrapolate(cross.measured,cross.position,cross.velocity,150,60)==null,"INS timeout");
            System.out.println("[SAM-PROBE] PASS "+checks+" ground, TOR/PAC, VICTIMS, reacquire, foil, notch, INS");
        }catch(Throwable t){
            System.out.println("[SAM-PROBE] FAIL after "+checks+" "+t);
            t.printStackTrace();
        }finally{
            JammingRegistry.stopVictimJam(l,T);
            GroundEwIndex.remove(l,key);
        }
    }
}
