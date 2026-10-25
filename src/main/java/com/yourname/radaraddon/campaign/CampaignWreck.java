package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * 被击落的实体飞机失控坠落（用户 10-23：“被导弹击中就立即消失，没了 TAOV 原本击落后失控掉落”）。
 * 战役按血量判毁、船体本身完好，TAOV 不会自己让它掉下去：这里接管飞控，打着旋、机头越压越低、拖烟带火往下掉，
 * 触地或 30 秒后爆炸并删除船体。不存档：重启后残骸由 CampaignBodies.schedule 照旧直接删除。
 */
public final class CampaignWreck {
    private CampaignWreck(){}
    static final long MAX_FALL=30*20;
    private static final Map<UUID,Long> FALLING=new HashMap<>();

    /** 实体飞机刚被判毁：开始坠落（true = 船体留着，由这里删）。 */
    static boolean start(ServerLevel l,CampaignSavedData d,CampaignUnit u){
        if(u.shipId<=0||u.kind==CampaignKind.SHIP||!u.kind.mobile())return false;
        Object ship=VsPhysics.shipById(l,u.shipId);if(ship==null)return false;
        CampaignAiPilots.release(l,u.shipId,ship,"战役击落"); // CZ-1: the new AI (helicopters: their static pose) lets go before the wreck flies it
        if(u.shell){VsPhysics.setStatic(ship,false);u.shell=false;} // a teleported shell gets its physics back to fall
        else if(u.ace)VsPhysics.setStatic(ship,false); // shot down mid-figure (CampaignAce holds the hull static while posing it)
        FALLING.put(u.id,d.clock);return true;
    }
    static boolean falling(CampaignUnit u){return FALLING.containsKey(u.id);}

    /** 每 tick（CampaignRuntime）。 */
    static void tick(ServerLevel l,CampaignSavedData d){
        if(FALLING.isEmpty())return;
        for(Iterator<Map.Entry<UUID,Long>> it=FALLING.entrySet().iterator();it.hasNext();){
            var e=it.next();CampaignUnit u=d.units.get(e.getKey());
            Object ship=u==null||u.shipId<=0?null:VsPhysics.shipById(l,u.shipId);
            if(ship==null){it.remove();continue;}
            Vec3 p=VsPhysics.worldPos(ship);if(p==null){it.remove();continue;}u.pos=p;
            long age=d.clock-e.getValue();BlockPos col=BlockPos.containing(p);
            double ground=CampaignChunks.loaded(l,col)?l.getHeight(Heightmap.Types.MOTION_BLOCKING,col.getX(),col.getZ()):l.getMinBuildHeight();
            if(age>=MAX_FALL||p.y<=ground+3||p.y<l.getMinBuildHeight()+8){crash(l,d,u,p);it.remove();continue;}
            // Spiral down: the heading turns, the nose drops further every second, speed bleeds off.
            double yaw=u.contact%628/100.0+age*.06,pitch=Math.min(.95,.25+age/200.0);
            double speed=u.kind.speed*Math.max(.35,1-age/(double)MAX_FALL);
            com.yourname.radaraddon.compat.taov.TaovAirFlightBridge.tickTakeover(l,ship,com.yourname.radaraddon.compat.taov.TaovPilotOwner.CAMPAIGN,Math.cos(yaw)*(1-pitch),-pitch,Math.sin(yaw)*(1-pitch),speed);
            if(age%2==0){l.sendParticles(ParticleTypes.LARGE_SMOKE,p.x,p.y,p.z,3,1.2,1.2,1.2,.02);l.sendParticles(ParticleTypes.FLAME,p.x,p.y,p.z,2,.8,.8,.8,.01);}
        }
    }
    private static void crash(ServerLevel l,CampaignSavedData d,CampaignUnit u,Vec3 p){
        com.yourname.radaraddon.munitions.WeaponSpectacle.visualOnly(l,p.x,p.y,p.z,com.yourname.radaraddon.munitions.WeaponSpectacle.MEDIUM,10f);
        l.playSound(null,BlockPos.containing(p),SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,4f,.8f);
        long id=u.shipId;CampaignBodies.TEARDOWN.add(id);
        try{com.yourname.radaraddon.munitions.AiCombatMass.discardAi(l,id);com.yourname.radaraddon.vs2.VS2ShipOps.deleteShipById(l,id);}finally{CampaignBodies.TEARDOWN.remove(id);}
        if(VsPhysics.shipById(l,id)==null){u.shipId=0;d.shipsChanged();}d.setDirty();
    }
    static void clear(){FALLING.clear();}
}
