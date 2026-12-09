package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.campaign.CampaignCiws;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.campaign.CampaignUnit;
import com.yourname.radaraddon.campaign.PlayerAirFeel;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.guidance.aam.AamKind;
import com.yourname.radaraddon.sensor.RadarFrame;
import com.yourname.radaraddon.sensor.RadarSpan;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.List;

/**
 * AIR-GND-1：{@link AirTargetRule} 接到真实世界。只读已加载的 VS 船、TAOV 黑板和战役存档，不改坐标、不 discard。
 * FakeLevel / 非真实世界一律"判不出来"→ 按旧行为当空中（不改变任何结果）。顶层类，勿写内部类型。
 */
public final class AirTargetCheck {
    // Server-thread only. A missing world box can be queried by several displays in the same tick.
    private static final Map<Long, AirTargetDiagnostic> fallbackHeights = new HashMap<>();
    private static WeakReference<ServerLevel> fallbackLevel = new WeakReference<>(null);
    private static long fallbackTick = Long.MIN_VALUE;

    private AirTargetCheck() {}

    /** 这个航迹号（VS 船 / 战役单位 / 幽灵 / 虚拟目标）是不是空中目标；判不出来按空中。 */
    public static boolean isAir(ServerLevel l, long id) {
        return isAir(l, id, null);
    }

    /** Optional diagnostics describe the values used by this exact classification. */
    public static boolean isAir(ServerLevel l, long id, AirTargetDiagnostic diagnostic) {
        if (l == null || id == 0L || !VS2ReflectionHelper.isLiveMinecraftLevel(l)) {
            if (diagnostic != null) {
                diagnostic.source = "未知世界或目标";
                diagnostic.airborne = true;
            }
            return true;
        }
        CampaignUnit u = CampaignRuntime.unit(l, id);
        Boolean campaign = u != null ? PlayerAirFeel.aircraft(u.kind) : null;
        if (diagnostic != null && u != null) {
            diagnostic.source = "战役类型";
            diagnostic.campaignKind = String.valueOf(u.kind);
        }
        boolean hull = false;
        Boolean taov = null;
        boolean height = false;
        if (campaign == null && id > 0L && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VsPhysics.loadedShipById(l, id);
            hull = ship != null;
            if (hull) {
                String type = TaovAllyIff.aiType(l, id);
                if (diagnostic != null) diagnostic.taovType = type == null ? "" : type;
                if (TaovAllyIff.hasFlightController(l, id)) {
                    taov = true;
                    if (diagnostic != null) diagnostic.source = "TAOV飞行控制器";
                } else if (type != null && !type.isEmpty()) {
                    taov = TaovAllyIff.isAircraftType(type);
                    if (diagnostic != null) diagnostic.source = "TAOV类型";
                }
                if (taov == null) height = hullAir(l, id, ship, diagnostic);
            }
        }
        boolean air = AirTargetRule.air(campaign, hull, taov, height);
        if (diagnostic != null) {
            if (campaign == null && !hull) diagnostic.source = "未加载船体";
            diagnostic.airborne = air;
        }
        return air;
    }

    private static boolean hullAir(ServerLevel level, long id, Object ship, AirTargetDiagnostic diagnostic) {
        var box = VsPhysics.worldBounds(ship);
        if (diagnostic != null && box != null) diagnostic.reportedBottom = box.minY;
        if (usable(box)) {
            if (diagnostic != null) diagnostic.source = "船体世界包围盒";
            return CampaignCiws.airborne(level, box, diagnostic);
        }

        long now = level.getGameTime();
        if (fallbackLevel.get() != level || fallbackTick != now) {
            fallbackHeights.clear();
            if (fallbackLevel.get() != level) fallbackLevel = new WeakReference<>(level);
            fallbackTick = now;
        }
        AirTargetDiagnostic measured = fallbackHeights.get(id);
        if (measured == null) {
            measured = new AirTargetDiagnostic();
            measured.reportedBottom = box == null ? Double.NaN : box.minY;
            box = VsPhysics.transformedHullBounds(ship);
            measured.source = usable(box) ? "当前姿态重建船体" : "缺少船体高度";
            measured.airborne = !usable(box) || CampaignCiws.airborne(level, box, measured);
            fallbackHeights.put(id, measured);
        }
        if (diagnostic != null) diagnostic.heightFrom(measured);
        return measured.airborne;
    }

    private static boolean usable(net.minecraft.world.phys.AABB box) {
        return box != null && Double.isFinite(box.minX) && Double.isFinite(box.maxX)
                && Double.isFinite(box.minZ) && Double.isFinite(box.maxZ) && Double.isFinite(box.minY);
    }

    /** 不在 VS 载具里的生物 / 玩家：站地、在水里不算；鞘翅算；否则脚底离地面（不含树叶）/海面超过 6 格。 */
    public static boolean isAirLiving(ServerLevel l, LivingEntity e) {
        if (l == null || e == null) return true;
        double floor = l.getSeaLevel();
        BlockPos b = e.blockPosition();
        if (l.hasChunkAt(b)) floor = Math.max(floor, l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ()));
        return AirTargetRule.livingAir(e.onGround(), e.isInWater(), e.isFallFlying(), e.getY(), floor);
    }

    /** 这发弹是不是机载空空弹（只打空中目标）。单兵/舰载/陆基防空不算。 */
    public static boolean airOnly(Entity missile) {
        if (missile == null) return false;
        com.yourname.radaraddon.fleet.FleetRound round = com.yourname.radaraddon.fleet.FleetRound.of(missile);
        boolean named = round != null && round.airToAir();
        String cn = missile.getClass().getName().toLowerCase(java.util.Locale.ROOT);
        boolean cls = !AamKind.isVlsMunitionName(cn)
                && (cn.contains("closemissile") || AamKind.isFarAamName(cn) || AamKind.isMediumAamName(cn));
        return AirTargetRule.airOnlyRound(named, cls, missile.getPersistentData().getBoolean("radaraddon_manpads"));
    }

    /** 机载空空弹要打的不是空中目标。 */
    public static boolean rejects(ServerLevel l, Entity missile, long targetId) {
        return targetId != 0L && airOnly(missile) && !isAir(l, targetId);
    }

    /** 机载雷达空中模式：去掉地面 / 水面航迹，其余字段原样（照射脉冲保留，RWR 行为不变）。 */
    public static RadarFrame airOnly(ServerLevel l, RadarFrame frame) {
        if (frame == null || frame.spans.isEmpty()) return frame;
        List<RadarSpan> keep = new ArrayList<>(frame.spans.size());
        for (RadarSpan s : frame.spans) {
            if (s != null && isAir(l, s.shipId)) keep.add(s);
        }
        if (keep.size() == frame.spans.size()) return frame;
        return new RadarFrame(keep, frame.clutter, frame.quality, frame.illuminates, frame.jam);
    }
}
