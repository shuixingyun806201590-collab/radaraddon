package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.entity.MagazineBlockEntity;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * 弹药库承伤：
 * <ul>
 *   <li>爆炸：按世界坐标距离扣控制器 HP，并把库方块从受影响列表移除（由 HP/殉爆负责拆）</li>
 *   <li>机炮等直接拆块：缩库 FORM 时按 lostBlocks 记结构伤</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagazineDamageHandler {

    private MagazineDamageHandler() {}

    /** 玩家主动挖掘：不额外扣「弹着拆块」伤 */
    private static final ThreadLocal<Boolean> PLAYER_BREAKING =
            ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** 本爆炸已处理的控制器 */
    private static final ThreadLocal<Set<BlockPos>> HIT_THIS_EXPLOSION =
            ThreadLocal.withInitial(HashSet::new);

    public static boolean isPlayerBreaking() {
        return Boolean.TRUE.equals(PLAYER_BREAKING.get());
    }

    public static void clearPlayerBreaking() {
        PLAYER_BREAKING.set(Boolean.FALSE);
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel().isClientSide()) return;
        if (!event.getState().is(RadarAddonMod.AMMO_MAGAZINE.get())) return;
        if (event.getPlayer() == null) return;
        PLAYER_BREAKING.set(Boolean.TRUE);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreakCanceled(BlockEvent.BreakEvent event) {
        if (!event.getState().is(RadarAddonMod.AMMO_MAGAZINE.get())) return;
        if (event.isCanceled()) {
            PLAYER_BREAKING.set(Boolean.FALSE);
        }
        // 未取消时由 MagazineBlock.onRemove 清除
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onExplosionDetonate(ExplosionEvent.Detonate event) {
        // The unified service marks the actual cause at commit, after filtering and CBC threshold.
        if(event.getExplosion() instanceof com.yourname.radaraddon.destruction.DestructionExplosion)return;
        Level level = event.getLevel();
        if (level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;

        for (BlockPos pos : event.getAffectedBlocks()) {
            if (pos != null && sl.getBlockState(pos).is(RadarAddonMod.AMMO_MAGAZINE.get())) {
                MagazineBreakCause.markBlast(pos);
            }
        }
    }

    /**
     * CBC 在 {@code explode()} 已算出 toBlow、但 {@code finalizeExplosion()} 尚未拆块时调用。
     */
    public static void onCbcExplosionCalculated(Level level, Explosion explosion) {
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (explosion == null) return;

        try {
            List<BlockPos> blow = explosion.getToBlow();
            if (blow == null) return;
            for (BlockPos p : blow) {
                if (p != null && sl.getBlockState(p).is(RadarAddonMod.AMMO_MAGAZINE.get())) {
                    MagazineBreakCause.markBlast(p);
                }
            }
        } catch (Throwable ignored) {}
    }

    /** CBC finalize 完成后的伤害/近炸/战区结算；方块保护必须在 calculated 阶段完成。 */
    public static void onCbcCustomExplosion(Level level, Explosion explosion) {
        if (level == null || level.isClientSide || !(level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl) || explosion == null) return;
        float radius = estimateCbcExplosionRadius(explosion);
        try {
            com.yourname.radaraddon.combat.MunitionAirburst.onCbcExplosion(sl, explosion, radius);
        } catch (Throwable ignored) {}
        try {
            com.yourname.radaraddon.strike.StrikeZoneOps.onCbcExplosion(sl, explosion);
        } catch (Throwable ignored) {}
    }

    private static float estimateCbcExplosionRadius(Explosion explosion) {
        float radius = 4f;
        try {
            // CustomExplosion.Impl.size / vanilla radius
            for (String name : new String[]{"size", "radius", "f_46017_"}) {
                try {
                    var f = explosion.getClass().getDeclaredField(name);
                    f.setAccessible(true);
                    float er = f.getFloat(explosion);
                    if (er > 0.5f && er < 64f) {
                        radius = Math.max(radius, er);
                        break;
                    }
                } catch (NoSuchFieldException ignored) {
                }
            }
            // 父类 radius
            Class<?> c = explosion.getClass();
            while (c != null && c != Object.class) {
                try {
                    var f = c.getDeclaredField("radius");
                    f.setAccessible(true);
                    float er = f.getFloat(explosion);
                    if (er > 0.5f && er < 64f) radius = Math.max(radius, er);
                    break;
                } catch (NoSuchFieldException ignored) {
                    c = c.getSuperclass();
                }
            }
        } catch (Throwable ignored) {
        }
        // toBlow 粗估
        try {
            for (BlockPos p : explosion.getToBlow()) {
                Vec3 epi = explosion.getPosition();
                double d = Math.sqrt(p.distToCenterSqr(epi.x, epi.y, epi.z));
                if (d < 48.0 && d > radius) radius = (float) d;
            }
        } catch (Throwable ignored) {
        }
        return Math.max(1f, radius);
    }

    private static final int SCAN_R_CAP = 16;
    private static final int SCAN_SHIP_CAP = 16;

    private static void damageNearbyMagazines(ServerLevel sl, Vec3 epicenter, float radius,
                                             Set<BlockPos> hitControllers, Set<BlockPos> protect) {
        if (FarCoordEntityGuard.isLethalWorldPos(epicenter.x, epicenter.y, epicenter.z)) return;
        int r = Math.min(SCAN_R_CAP, Math.max(2, (int) Math.ceil(radius) + 1));

        Object ship = null;
        Vec3 scanCenter = epicenter;
        Level scanLevel = sl;
        if (VS2ReflectionHelper.isVS2Present()) {
            ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(epicenter));
            if (ship != null) {
                Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(ship, epicenter.x, epicenter.y, epicenter.z);
                if (yard != null) {
                    scanCenter = yard;
                    ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(ship, sl);
                    if (yardLevel != null) scanLevel = yardLevel;
                }
            }
        }

        if (ship != null || !VS2ReflectionHelper.isVS2Present()) {
            collectMagazineHits(scanLevel, scanCenter, r, sl, epicenter, radius, hitControllers, protect);
            return;
        }

        int n = 0;
        for (Object s : VS2ReflectionHelper.getAllShips(sl)) {
            if (s == null) continue;
            net.minecraft.world.phys.AABB aabb = VS2ReflectionHelper.getShipAABB(s);
            if (aabb != null) {
                double dx = aabb.distanceToSqr(epicenter);
                double lim = (radius + 10) * (radius + 10);
                if (dx > lim) continue;
            }
            if (++n > SCAN_SHIP_CAP) break;
            Vec3 yard = VS2ReflectionHelper.worldPosToShipyard(s, epicenter.x, epicenter.y, epicenter.z);
            if (yard == null) continue;
            ServerLevel yardLevel = VS2ReflectionHelper.resolveShipyardLevel(s, sl);
            Level scan = yardLevel != null ? yardLevel : sl;
            collectMagazineHits(scan, yard, r, sl, epicenter, radius, hitControllers, protect);
        }
    }

    private static void collectMagazineHits(Level scanLevel, Vec3 scanCenter, int r,
                                            ServerLevel hurtLevel, Vec3 epicenter, float radius,
                                            Set<BlockPos> hitControllers, Set<BlockPos> protect) {
        if (scanLevel == null || scanCenter == null) return;
        if (FarCoordEntityGuard.isLethalWorldPos(scanCenter.x, scanCenter.y, scanCenter.z)) return;
        ExistingBlockEntities.forEach(scanLevel, BlockPos.containing(scanCenter), r, r, r, be -> {
            if (!(be instanceof MagazineBlockEntity mag)) return;
            MagazineBlockEntity c = mag.getController();
            if (c == null || c.isDetonated()) return;
            for (BlockPos m : c.copyMembers()) protect.add(m.immutable());
            if (!hitControllers.add(c.getBlockPos().immutable())) return;
            damageControllerFromBlast(hurtLevel, c, epicenter, radius);
        });
    }

    private static void damageControllerFromBlast(ServerLevel sl, MagazineBlockEntity c,
                                                  Vec3 epicenter, float radius) {
        Vec3 magWorld = worldCenterOf(sl, c.getBlockPos());
        double dist = magWorld.distanceTo(epicenter);
        if (dist > radius + 2.0) return;
        double falloff = 1.0 - Math.min(1.0, dist / (radius + 1.0));
        int dmg = Math.max(5, (int) Math.round(
                MagazineConfig.EXPLOSION_BASE_DAMAGE * (0.4 + 0.6 * falloff)));
        int ammo = countAmmo(c);
        if (ammo > 64) dmg += 10;
        if (ammo > 256) dmg += 15;

        MagazineDiagLog.event(sl, "HURT",
                "explosion prep dmg=" + dmg + " dist=" + String.format("%.1f", dist)
                        + " r=" + String.format("%.1f", radius)
                        + " epi=" + String.format("%.0f,%.0f,%.0f", epicenter.x, epicenter.y, epicenter.z)
                        + " magWorld=" + String.format("%.0f,%.0f,%.0f", magWorld.x, magWorld.y, magWorld.z));
        c.applyDamage(dmg, "explosion@" + BlockPos.containing(epicenter)
                + " r=" + String.format("%.1f", radius));
    }

    /**
     * 估计爆炸半径：忽略「世界坐标 epicenter ↔ 船坞坐标方块」这种跨空间假距离
     * （旧日志 r≈3e7 即此问题）。
     */
    private static float estimateBlastRadius(ExplosionEvent.Detonate event, Vec3 epicenter) {
        float radius = 4f;
        BlockPos epiBlock = BlockPos.containing(epicenter);
        final double maxSane = 48.0 * 48.0;
        for (BlockPos p : event.getAffectedBlocks()) {
            double d2 = p.distSqr(epiBlock);
            if (d2 > maxSane) continue;
            double d = Math.sqrt(d2);
            if (d > radius) radius = (float) d;
        }
        try {
            var exp = event.getExplosion();
            java.lang.reflect.Field f = exp.getClass().getDeclaredField("radius");
            f.setAccessible(true);
            float er = f.getFloat(exp);
            if (er > radius && er < 64f) radius = er;
        } catch (Throwable ignored) {
            // 1.20.1 radius 私有；用受影响块估计即可
        }
        return Math.max(1f, radius);
    }

    private static Vec3 worldCenterOf(ServerLevel level, BlockPos shipyardOrWorldPos) {
        if (VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(level, shipyardOrWorldPos);
            if (ship != null) {
                Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship,
                        shipyardOrWorldPos.getX() + 0.5,
                        shipyardOrWorldPos.getY() + 0.5,
                        shipyardOrWorldPos.getZ() + 0.5);
                if (w != null) return w;
            }
        }
        return Vec3.atCenterOf(shipyardOrWorldPos);
    }

    private static int countAmmo(MagazineBlockEntity c) {
        var h = c.getItems();
        if (h == null) return 0;
        int n = 0;
        for (int i = 0; i < h.getSlots(); i++) n += h.getStackInSlot(i).getCount();
        return n;
    }
}
