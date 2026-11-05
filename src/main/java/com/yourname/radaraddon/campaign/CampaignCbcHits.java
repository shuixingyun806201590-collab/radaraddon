package com.yourname.radaraddon.campaign;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CBC 及附属模组（CBCMS、本模组 big_cannon 弹）的炮弹打战役节点（用户 10-20）。
 * <ul>
 *   <li>动能命中（大炮实心/穿甲弹、机炮）：CBC 自己会把方块直接 setBlock 成空气或累计破块，部件根方块一没就整件秒杀且没人记功。
 *       这里在 calculateBlockPenetration 开头截下：部件按弹速扣血、记给开炮的人，弹停在部件上，方块不被 CBC 抹掉。</li>
 *   <li>爆炸：走 CampaignProtection.explosion（Detonate 或 CbcExplosionHooks 兜底）。</li>
 *   <li>记功：CBC 炮弹没有 owner，出膛时记下开炮者（CampaignShooter）。</li>
 * </ul>
 * 由 CBC Mixin 反射调用，本类不得被 Mixin 硬引用。
 */
public final class CampaignCbcHits {
    private CampaignCbcHits(){}
    public static final String SHOOTER="CampaignShooter";
    static final double BIG_PER_SPEED=8,BIG_MIN=40,BIG_MAX=160,AUTO_PER_SPEED=1.5,AUTO_MIN=3,AUTO_MAX=15,CREW_RANGE=48;
    private static final Map<Class<?>,Boolean> CANNON=new ConcurrentHashMap<>();

    /** 炮弹撞上战役部件方块：扣血并返回 true（调用方让炮弹停下，不破块）；不是战役方块返回 false，CBC 照常处理。 */
    public static boolean kinetic(Entity projectile,BlockPos pos,boolean big){
        if(projectile==null||pos==null||!(projectile.level() instanceof ServerLevel l)||!CampaignProtection.active(l))return false;
        // A Gepard round on a campaign-side hull (own AI fighter crossing the line) stops without damage.
        if(projectile.getPersistentData().getLong("CampaignSource")!=0L&&CampaignGepardGun.campaignSide(l,com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,pos))))return true;
        CampaignUnit u=CampaignBases.at(l,pos);
        // GV-5: a round on a campaign T-72's real hull charges the old T-72's kinetic damage (same hit points, same shots to kill) and stops;
        // a track cell is left to TR-4 (the belt breaks, the tank fights where it stands).
        // WD-1: a protected wheel / tyre / gear cell is left to WheelArmor the same way (the tyre goes flat or the wheel flies off).
        if(u==null){u=CampaignGroundTanks.hullUnit(l,pos);if(u==null||com.yourname.radaraddon.vehicle.wheel.TrackArmor.isTrack(l.getBlockState(pos))||com.yourname.radaraddon.vehicle.wheel.WheelArmor.protects(l,pos))return false;}
        if(projectile.getPersistentData().getLong("CampaignSource")!=0L)return true; // the campaign's own Gepard rounds stop on its own armour
        if(!u.alive())return true; // wreck block waiting to be cleared: absorbs the round, no second kill
        double speed=projectile.getDeltaMovement().length();
        double dmg=big?clamp(speed*BIG_PER_SPEED,BIG_MIN,BIG_MAX):clamp(speed*AUTO_PER_SPEED,AUTO_MIN,AUTO_MAX);
        UUID receipt=UUID.nameUUIDFromBytes((projectile.getUUID()+":cbc:"+u.id).getBytes(StandardCharsets.UTF_8));
        CampaignCollision.commit(l,receipt,u,dmg,CampaignCombat.owner(projectile));
        return true;
    }

    /** 出膛（EntityJoinLevelEvent）：记下开炮者。舰炮记这条船上的玩家，岸炮记炮位附近最近的玩家。 */
    static void stamp(ServerLevel l,Entity e){
        if(!cannonRound(e))return;var tag=e.getPersistentData();if(tag.hasUUID(SHOOTER)||tag.getLong("CampaignSource")!=0L)return;
        long ground=CampaignGroundTanks.sourceNear(l,e.position());if(ground!=0L){tag.putLong("CampaignSource",ground);return;} // GV-5: a ground AI tank's own round (stops on campaign armour, credits no player)
        UUID who=null;Vec3 at=e.position();
        Object ship=com.yourname.radaraddon.vs2.VsPhysics.shipAt(l,BlockPos.containing(at));long id=com.yourname.radaraddon.vs2.VsPhysics.shipId(ship);
        if(id!=0){at=com.yourname.radaraddon.vs2.VsPhysics.pointToWorld(ship,at,false);for(ServerPlayer p:l.players())if(CampaignIntel.playerShip(p)==id){who=p.getUUID();break;}}
        if(who==null){double best=CREW_RANGE*CREW_RANGE;for(ServerPlayer p:l.players()){if(p.isSpectator())continue;double d2=CampaignIntel.playerPos(p).distanceToSqr(at);if(d2<best){best=d2;who=p.getUUID();}}}
        if(who!=null)tag.putUUID(SHOOTER,who);
    }
    /** CBC 炮弹基类（按类名认，不硬引 CBC）：AbstractCannonProjectile 的任何子类，含附属模组的弹。 */
    static boolean cannonRound(Entity e){
        return CANNON.computeIfAbsent(e.getClass(),c->{for(Class<?> k=c;k!=null&&k!=Object.class;k=k.getSuperclass())if(k.getName().equals("rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile"))return true;return false;});
    }
    private static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
}
