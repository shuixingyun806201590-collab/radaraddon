package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.campaign.FilmMode;
import com.yourname.radaraddon.limb.BionicSounds;
import com.yourname.radaraddon.limb.StalkerCore;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;

/** One transient queue per live dimension. The tactical smoke clock owns it; no NBT or network messages. */
public final class BionicSignals {
    private final List<BionicMark> marks=new ArrayList<>();
    private final List<BionicSmokePulse> pulses=new ArrayList<>();

    static boolean spotter(SoldierMob actor){
        return actor.spiderHerder() && (actor.beaconOperator() || actor.kind()==SoldierKind.SNIPER);
    }
    public static boolean enemy(ServerLevel level,LivingEntity who,boolean friendly){
        if(who==null || who.level()!=level || !who.isAlive() || who.isRemoved() || who.isInvulnerable()
                || who.isSpectator() || who.isPassenger() || who instanceof FakePlayer)return false;
        if(who instanceof ServerPlayer player && (player.isCreative() || FilmMode.hidden(player)
                || player.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL
                || level.getServer().getPlayerList().getPlayer(player.getUUID())!=player))return false;
        return SoldierSide.hittable(friendly?SoldierSide.FRIENDLY:SoldierSide.ENEMY,who instanceof ServerPlayer,
                who instanceof SoldierMob m?m.side():SoldierSide.NONE);
    }
    /** Called during the warning. Killing the transmitter interrupts the lock, never an airborne hull. */
    public static boolean valid(ServerLevel level,UUID sender,UUID target,long expires,boolean friendly){
        long now=level.getGameTime();
        return now<expires && now>=expires-BionicMark.LIFE && sender!=null && target!=null
                && level.getEntity(sender) instanceof SoldierMob s && s.isAlive() && !s.isRemoved()
                && !s.isPassenger() && !s.isNoAi() && spotter(s) && (s.side()==SoldierSide.FRIENDLY)==friendly
                && level.getEntity(target) instanceof LivingEntity who && enemy(level,who,friendly)
                && !s.isAlliedTo(who);
    }
    void mark(ServerLevel level,SoldierMob actor,UUID target){
        long now=level.getGameTime();
        boolean friendly=actor.side()==SoldierSide.FRIENDLY;
        if(marks.size()>=64 || target==null || !spotter(actor))return;
        for(var mark:marks)if(mark.blocks(now,actor.squad(),target,friendly))return;
        if(!(level.getEntity(target) instanceof LivingEntity who) || !enemy(level,who,friendly)
                || actor.isAlliedTo(who) || !Double.isFinite(who.position().lengthSqr()))return;
        marks.add(new BionicMark(now,actor.squad(),actor.getUUID(),target,friendly,who.getX(),who.getY(),who.getZ()));
        BionicSounds.play(level,actor.position(),"beacon_ping");
    }
    void tick(ServerLevel level){
        if(marks.isEmpty() && pulses.isEmpty())return;
        long now=level.getGameTime();
        if(now%5==0)for(var it=marks.iterator();it.hasNext();){
            var m=it.next();
            if(!m.current(now) || !valid(level,m.sender,m.target,m.expires,m.friendly)){it.remove();continue;}
            m.offer(now,()->StalkerCore.offer(level,new Vec3(m.x,m.y,m.z),m.sender,m.target,m.expires,m.friendly));
        }
        for(var it=pulses.iterator();it.hasNext();){
            var p=it.next();
            if(now<p.due())continue;
            it.remove();
            if(now==p.due())pressure(level,p.at(),p.friendly(),14,33);
        }
    }
    void smoke(ServerLevel level,Vec3 at,boolean friendly){
        // One shock and one distinct incident as the cloud opens. A single event cannot pin a section.
        pressure(level,at,friendly,14,33);
        pulses.add(new BionicSmokePulse(at,friendly,level.getGameTime()+16));
    }
    public static void impact(ServerLevel level,Vec3 at,boolean friendly){
        pressure(level,at,friendly,24,35);
    }
    private static void pressure(ServerLevel level,Vec3 at,boolean friendly,int radius,int weight){
        if(!VsPhysics.isLiveLevel(level) || at==null || !Double.isFinite(at.lengthSqr()))return;
        var box=new AABB(at,at).inflate(radius);
        // SquadStress keeps a peak per incident and tracks the actual witness UUIDs.
        for(var witness:level.getEntitiesOfClass(SoldierMob.class,box))
            if(witness.distanceToSqr(at)<=radius*radius && enemy(level,witness,friendly))
                witness.motion.incident(witness,level.getGameTime(),weight,true);
    }
    public static boolean shaken(LivingEntity who){
        if(!(who instanceof SoldierMob s) || !s.isAlive())return false;
        var q=s.group().squad(s);
        return q!=null && q.mind.stress.mood()!=SquadMood.CALM;
    }
}
