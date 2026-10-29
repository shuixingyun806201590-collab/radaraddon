package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.vs2.ShipHullRange;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/**
 * BAL1 世界侧入口：判定"玩家发射的弹 → 战役 AI 飞机"，并给实体化（VS 船）战役飞机补一道真实船体近炸。
 * AI 弹（ai_controlled）、战役自己的弹（CampaignSource）、无主弹、玩家对玩家、舰艇/地面单位一律不走这里。顶层类。
 */
public final class PlayerAirFuze {
    private PlayerAirFuze() {}

    /** 当前世界的 BAL1 参数；战役没开时 LEGACY。 */
    public static PlayerAirFeel feel(ServerLevel l) {
        return l != null && CampaignRuntime.enabled(l) ? CampaignSavedData.get(l).config.playerAirFeel() : PlayerAirFeel.LEGACY;
    }

    /** 玩家发射：不是 AI 弹、不是战役弹，且能追到玩家主人（发射者/装填者/发射船上的玩家）。 */
    public static boolean playerRound(Entity m) {
        return m != null && !com.yourname.radaraddon.guidance.SeekerGLimit.isAi(m)
                && m.getPersistentData().getLong("CampaignSource") == 0 && CampaignCombat.owner(m) != null;
    }

    /** 该船是实体化的战役飞机（战斗机/轰炸机/直升机，不含舰艇）。 */
    public static boolean liveAircraft(ServerLevel l, long shipId) {
        if (l == null || shipId <= 0) return false;
        CampaignUnit u = CampaignRuntime.unit(l, shipId);
        return u != null && u.alive() && u.live() && u.shipId == shipId && PlayerAirFeel.aircraft(u.kind);
    }

    /**
     * 玩家雷达空空弹的锚点近炸只量到发射时选定的那一格（ShipAimContact.proximity），擦过翼尖/机尾 3 格也不炸。
     * 这里在目标船坐标系里取本 tick 线段（与 proximity 同样扣掉船的点速度），在离船心最近处及前后 2 格量到真实船体；
     * 进入 pm_fuze 格内就把弹放到该点并返回 true（调用方按近炸起爆）。
     */
    public static boolean hullPass(ServerLevel l, Entity missile, long shipId) {
        if (!playerRound(missile) || !liveAircraft(l, shipId)) return false;
        PlayerAirFeel feel = feel(l);
        if (!feel.on) return false;
        Object ship = VsPhysics.shipById(l, shipId);
        Vec3 c = ship == null ? null : VsPhysics.worldPos(ship);
        if (c == null) return false;
        Vec3 now = missile.position(), old = new Vec3(missile.xo, missile.yo, missile.zo), vel = missile.getDeltaMovement();
        if (vel == null) vel = Vec3.ZERO;
        Vec3 next = now.add(vel);
        double sane = Math.max(16.0, vel.length() * 4.0 + 4.0);
        if (old.distanceToSqr(now) > sane * sane) old = now;
        Vec3 step = VsPhysics.pointVelocity(ship, c).scale(1.0 / 20.0);
        if (step.lengthSqr() <= 64.0) { old = old.add(step); next = next.subtract(step); }
        Vec3 seg = next.subtract(old);
        double len = seg.length(), t = CampaignAirFuze.closestT(old.subtract(c), next.subtract(c));
        for (double off : new double[]{0, -2, 2}) {
            double tt = len < 1e-6 ? 0 : Math.max(0, Math.min(1, t + off / len));
            Vec3 p = old.add(seg.scale(tt));
            if (ShipHullRange.toHull(l, shipId, p, feel.fuze) <= feel.fuze) { missile.setPos(p.x, p.y, p.z); return true; }
        }
        return false;
    }

    /**
     * 雷达空空弹这一 tick 是否被 decoy 骗走（AamSeekerLogic 每 tick 都掷）。玩家弹打实体战役飞机：每枚诱饵只掷一次
     * （按弹与诱饵的 UUID 确定性抽签），概率乘 pm_chaff；其他情况照旧用 level.random，随机序列不变。
     */
    public static boolean chaffSeduces(ServerLevel l, Entity missile, long shipId, java.util.UUID decoy, double chance) {
        if (decoy != null && playerRound(missile) && liveAircraft(l, shipId)) {
            PlayerAirFeel feel = feel(l);
            if (feel.on) return feel.chaffSeduces(missile.getUUID().getLeastSignificantBits() ^ missile.getUUID().getMostSignificantBits(),
                    decoy.getLeastSignificantBits() ^ decoy.getMostSignificantBits(), chance);
        }
        return l.random.nextDouble() < chance;
    }

    /** 玩家红外弹：战役 AI 飞机放的热焰弹按 pm_flare 打折。 */
    public static void discountFlares(ServerLevel l, Entity missile, java.util.List<com.yourname.radaraddon.guidance.ir.IrHeatSource> seen) {
        if (!playerRound(missile)) return;
        PlayerAirFeel feel = feel(l);
        if (!feel.on || !(feel.flare < 1)) return;
        com.yourname.radaraddon.guidance.ir.IrFlareDiscount.apply(seen, ship -> liveAircraft(l, ship), feel.flare);
    }
}
