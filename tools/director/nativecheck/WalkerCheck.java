package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.ground.body.GroundS50Site;
import com.yourname.radaraddon.ai.ground.body.GroundTankBuild;
import com.yourname.radaraddon.ai.ground.body.GroundTankSpawner;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** One isolated server trial. Observe the live AI without giving it a target, movement or firing commands. */
public final class WalkerCheck {
    private WalkerCheck() {}
    private static GroundTankBuild walker,armor;
    private static long spider,enemy;
    private static int start=-1,march=-1,battle=-1,nextLog;
    private static Vec3 patrol;
    private static boolean lock,done;
    public static long stalker() { return spider; }
    public static long tank() { return enemy; }
    public static boolean walking() { return march>=0 && battle<0; }

    public static boolean tick(ServerLevel level,ServerPlayer player,int age,BlockPos ground) {
        if (done) return true;
        if (start<0) start=age;
        if (march<0 && age-start>1000) throw failure("S50 did not patrol");
        if (walker==null) {
            if ((age-start)%10!=0) return false;
            Vec3 site=Vec3.atBottomCenterOf(ground.offset(0,0,-36));
            if (!GroundS50Site.clear(level,site,0,true)) return false;
            walker=GroundTankSpawner.request(level,"s50",site.add(0,-1,0),0);
            if (walker!=null) RadarAddonMod.LOGGER.info("[WalkerCheck] requested S50 at {} age={}",site,age);
            return false;
        }
        if (!GroundTankSpawner.done(walker)) return false;
        if (!GroundTankSpawner.ok(walker)) throw failure(GroundTankSpawner.result(walker));
        if (spider==0) spider=GroundTankSpawner.shipId(walker);
        var owner=StalkerCore.bound(spider);
        var legs=LimbCoreWalkers.walker(spider);
        if (owner==null || !owner.ready() || legs==null || legs.planner()==null || legs.planner().lying()) {
            if (march>=0) throw failure("S50 lost its automatic controller or stance");
            return false;
        }
        Object ship=VsPhysics.loadedShipById(level,spider);
        if (!owner.owns(level,ship) || owner.friendly()) throw failure("S50 ownership");
        Vec3 at=VsPhysics.worldPos(ship);
        if (!StalkerGuns.finite(at)) throw failure("S50 position");
        if (patrol==null) patrol=at;
        if (march<0) {
            if (at.z-patrol.z<.4) return false;
            march=age;
            RadarAddonMod.LOGGER.info("[WalkerCheck] native march ship={} age={} xyz={}",spider,age,at);
        }
        if (age-march<300) return false;
        if (battle<0) {
            battle=age;
            RadarAddonMod.LOGGER.info("[WalkerCheck] patrol elapsed={} delta={} position={}",
                    age-march,at.subtract(patrol),at);
        }
        if (age-battle>1400) throw failure("combat deadline");
        if (armor==null) {
            if ((age-battle)%10!=0) return false;
            Vec3 site=Vec3.atBottomCenterOf(ground.offset(0,-1,28));
            armor=GroundTankSpawner.ally(level,site,TaovFactionBridge.teamKey(player),"n1000",180);
            if (armor!=null) RadarAddonMod.LOGGER.info("[WalkerCheck] requested allied N1000 at {} age={}",site,age);
            return false;
        }
        if (!GroundTankSpawner.done(armor)) return false;
        if (!GroundTankSpawner.ok(armor)) throw failure(GroundTankSpawner.result(armor));
        if (enemy==0) enemy=GroundTankSpawner.shipId(armor);
        if (enemy<=0 || enemy==spider) throw failure("N1000 identity");
        boolean friendly=FriendlyArmor.armorSide(level,enemy)==1 || TaovAllyIff.isPlayerSideAi(level,enemy);
        long current=StalkerUnit.lockedHull(spider);
        lock|=friendly && current==enemy;
        int shots=StalkerUnit.hullShots(spider,enemy);
        long sting=StalkerUnit.lastSting(spider);
        done=lock && friendly && shots>0 && sting==enemy;
        if (done || age>=nextLog) {
            nextLog=age+80;
            RadarAddonMod.LOGGER.info("[WalkerCheck] {} age={} ship={} tank={} allied={} lock={} held={} confirmedShots={} TASK_STING={} at={} {}",
                    done ? "PASS" : "observe",age,spider,enemy,friendly,current,lock,shots,sting,at,owner.status());
        }
        if (done) { walker=null; armor=null; }
        return done;
    }

    private static IllegalStateException failure(String why) {
        return new IllegalStateException("WalkerCheck "+why+" S50="+spider+" N1000="+enemy+" lock="+lock+
                " shots="+StalkerUnit.hullShots(spider,enemy)+" sting="+StalkerUnit.lastSting(spider));
    }
}
