package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * CBC / cbc_at 弹道兜底：碰到弹药库 → 扣 HP。
 * <p>
 * 主路径由 Mixin（机炮/大炮弹穿甲）处理。本类只补漏。
 * <p>
 * <strong>一劳永逸：</strong>永不调用 {@code Level.clip} / VS {@code clipIncludeShips}。
 * 命中判定 = 弹道线段 × {@link MagazineHitIndex} 世界 AABB（几何），与区块加载无关。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagazineCbcProjectileHits {

    private static final String HIT_CD = "radaraddon_mag_cbc_cd";
    /** 远离库时的轻冷却，避免每 tick 扫索引 */
    private static final String FAR_CD = "radaraddon_mag_far_cd";

    private static final Map<UUID, Entity> TRACKED = new ConcurrentHashMap<>();

    private MagazineCbcProjectileHits() {}

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        Entity e = event.getEntity();
        // 所有动能弹都登记：空炸线段改在 LevelTick END 扫，不再织进 CBC tick。
        if (!isCbcKineticProjectile(e)) return;
        TRACKED.put(e.getUUID(), e);
        if (MagazineDiagLog.isChatWatch() && needsFallbackTrack(e) && event.getLevel() instanceof ServerLevel sl) {
            MagazineDiagLog.event(sl, "CBC",
                    "spawn(fallback) ent=" + e.getClass().getSimpleName()
                            + " at=" + String.format("%.1f,%.1f,%.1f", e.getX(), e.getY(), e.getZ())
                            + " vel=" + String.format("%.2f", e.getDeltaMovement().length()));
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        TRACKED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel sl)) return;
        if (TRACKED.isEmpty()) return;
        boolean anyMag = MagazineHitIndex.anyLive(sl);

        Iterator<Map.Entry<UUID, Entity>> it = TRACKED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Entity> en = it.next();
            Entity e = en.getValue();
            if (e == null || e.isRemoved() || e.level() != sl) {
                if (e == null || e.isRemoved()) it.remove();
                continue;
            }
            // LevelTick END：CBC 本 tick 位移已写完，不再进弹体 tick / VS getEntities。
            com.yourname.radaraddon.combat.MunitionAirburst.tryCbcSweep(e);
            if (anyMag && needsFallbackTrack(e)) tryHitMagazine(sl, e);
        }
    }

    private static void tryHitMagazine(ServerLevel sl, Entity e) {
        CompoundTag tag = e.getPersistentData();
        int cd = tag.getInt(HIT_CD);
        if (cd > 0) {
            tag.putInt(HIT_CD, cd - 1);
            return;
        }
        int far = tag.getInt(FAR_CD);
        if (far > 0) {
            tag.putInt(FAR_CD, far - 1);
            return;
        }

        Vec3 from = new Vec3(e.xo, e.yo, e.zo);
        Vec3 to = e.position().add(e.getDeltaMovement());
        if (from.distanceToSqr(to) < 1.0e-6) return;

        if (!MagazineHitIndex.segmentMayHit(sl, from, to)) {
            tag.putInt(FAR_CD, 2);
            return;
        }

        MagazineHit hit = MagazineHitIndex.findHit(sl, from, to);
        if (hit == null) {
            tag.putInt(FAR_CD, 1);
            return;
        }
        net.minecraft.world.phys.BlockHitResult clip = sl.clip(new net.minecraft.world.level.ClipContext(
                from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, e));
        if (clip.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
                && !sl.getBlockState(clip.getBlockPos()).is(RadarAddonMod.AMMO_MAGAZINE.get())) {
            tag.putInt(FAR_CD, 1);
            return;
        }

        tag.putInt(HIT_CD, 2);

        double speed = e.getDeltaMovement().length();
        boolean big = isBigCannonProjectile(e);
        int dmg = big
                ? Math.max(40, (int) Math.ceil(speed * 8.0))
                : Math.max(4, (int) Math.ceil(speed * 3.0));
        MagazineDiagLog.event(sl, "HURT",
                (big ? "cbc_big_proj" : "cbc_proj") + " prep dmg=" + dmg
                        + " speed=" + String.format("%.2f", speed)
                        + " hit=" + hit.approxPos()
                        + " ent=" + e.getClass().getSimpleName());
        hit.controller().applyDamage(dmg, (big ? "cbc_big_proj@" : "cbc_proj@")
                + hit.approxPos() + " " + e.getClass().getSimpleName());
    }

    /**
     * 仅跟踪 Mixin 管不到的弹种。标准 CBC 机炮/大炮弹走
     * {@code MixinAbstractAutocannonProjectile} / {@code MixinAbstractBigCannonProjectile}。
     */
    static boolean needsFallbackTrack(Entity e) {
        if (e == null) return false;
        String n = e.getClass().getName();
        if (isCoveredByMixin(n)) return false;
        return isCbcKineticProjectile(e);
    }

    private static boolean isCoveredByMixin(String n) {
        if (n.startsWith("rbasamoyai.createbigcannons.munitions.autocannon.")) return true;
        if (n.startsWith("rbasamoyai.createbigcannons.munitions.big_cannon.")) return true;
        if (n.contains("createbigcannons.munitions.autocannon.")
                && n.contains("Projectile")) return true;
        if (n.contains("createbigcannons.munitions.big_cannon.")
                && n.contains("Projectile")) return true;
        return false;
    }

    public static boolean isCbcKineticProjectile(Entity e) {
        if (e == null) return false;
        String n = e.getClass().getName();
        if (n.contains("createbigcannons.munitions")) {
            return n.contains("Autocannon")
                    || n.contains("autocannon")
                    || n.contains("MachineGun")
                    || n.contains("BigCannon")
                    || n.contains("big_cannon");
        }
        if (n.contains("cbcmoreshells") || n.contains("dsvv.cbcat") || n.contains("cbcat.cannon")) {
            return n.contains("munitions") || n.contains("Projectile");
        }
        return n.contains("MachineGunProjectile");
    }

    public static boolean isBigCannonProjectile(Entity e) {
        if (e == null) return false;
        String n = e.getClass().getName();
        if (n.contains("Autocannon") || n.contains("autocannon") || n.contains("MachineGun")) {
            return false;
        }
        return n.contains("BigCannon") || n.contains("big_cannon")
                || n.contains("he_shell") || n.contains("ap_shell")
                || n.contains("shrapnel") || n.contains("fluid_shell");
    }
}
