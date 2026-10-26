package com.yourname.radaraddon.rcws;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.deadlystrike.DsLaunchContext;
import com.yourname.radaraddon.deadlystrike.DsShotReceipts;
import com.yourname.radaraddon.deadlystrike.learn.DsLearnGuide;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

/**
 * GP-1（用户 10-26「炮弹效果不行需要换成 CBC 的穿甲高爆弹」）：机炮吊舱和重机炮打真 CBC 机炮弹。
 * 弹带 AP / HE（flak）交替，近炸开时 HE 装 CBC 近炸引信、关时着发引信。飞行、穿甲、破块、近炸、特效全归 CBC；
 * 我们的破坏服务按 WeaponFxGate.skipForeign 不重复处理。生成前叠本船炮口速度，弹道见 {@link GunPodBallistics}。
 * 每发只有一次本船体素检查，不再有逻辑弹逐 tick 射线、学习回执、Shot/Impact 包。顶层类。
 */
public final class GunPodCbc {

    public static final String HOST_SHIP = DsLaunchContext.NBT_HOST_SHIP;

    private GunPodCbc() {}

    public enum Result { FIRED, NO_ROUND, BLOCKED }

    /**
     * One round from {@code from} along {@code dir}. {@code belt} picks AP / HE.
     * NO_ROUND: CBC has no autocannon round registered (nothing is spent). BLOCKED: the own hull is in the line.
     */
    public static Result fire(ServerLevel level, Vec3 from, Vec3 dir, int belt, boolean prox, long ownShip,
                              ServerPlayer owner) {
        if (level == null || from == null || dir == null || dir.lengthSqr() < 1.0E-8) return Result.NO_ROUND;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return Result.NO_ROUND;
        Vec3 u = dir.normalize();
        Object ship = ownShip > 0L ? VsPhysics.loadedShipById(level, ownShip) : null;
        if (ship != null && hullInLine(level, ownShip, ship, from, u)) return Result.BLOCKED;
        Entity made = create(level, belt);
        if (!(made instanceof AbstractAutocannonProjectile round)) return Result.NO_ROUND;
        String kind = ForgeRegistries.ENTITY_TYPES.getKey(made.getType()) == null ? ""
                : ForgeRegistries.ENTITY_TYPES.getKey(made.getType()).getPath();
        Vec3 spawn = from.add(u.scale(0.45));
        round.setPos(spawn.x, spawn.y, spawn.z);
        round.shoot(u.x, u.y, u.z, (float) GunPodBallistics.SPEED, GunPodBallistics.SPREAD);
        Vec3 shipVel = shipVelPerTick(ship, from);
        round.setDeltaMovement(round.getDeltaMovement().add(shipVel));
        round.setLifetime(GunPodBallistics.LIFE);
        round.setTracer(true);
        if (owner != null) round.setOwner(owner);
        if (GunPodBallistics.HE_ID.equals(kind)) {
            ItemStack stack = fuzeStack(GunPodBallistics.heFuze(prox));
            if (!stack.isEmpty()) call(round, "setFuze", ItemStack.class, stack);
        }
        if (ownShip > 0L) round.getPersistentData().putLong(HOST_SHIP, ownShip);
        if (!level.addFreshEntity(round)) return Result.NO_ROUND;
        // AI 炮位（DsMountedGuns 开着 DsLaunchContext）才登记学习回执；玩家开火不走。
        if (ownShip > 0L && DsLaunchContext.aiHost() == ownShip) {
            long shot = DsShotReceipts.admitted(level, ownShip, 0, round.getUUID(), "rcws-cannon");
            if (shot > 0L) round.getPersistentData().putLong(DsLearnGuide.SHOT, shot);
        }
        effects(level, from, u);
        return Result.FIRED;
    }

    /** 本船炮口点速度，格/tick；地面站为零。 */
    public static Vec3 shipVelPerTick(Object ship, Vec3 at) {
        if (ship == null || at == null) return Vec3.ZERO;
        Vec3 mps = VsPhysics.pointVelocity(ship, at);
        if (mps == null || !Double.isFinite(mps.x) || !Double.isFinite(mps.y) || !Double.isFinite(mps.z)) return Vec3.ZERO;
        return mps.scale(1.0 / 20.0);
    }

    /** 从炮口沿炮线到本船世界包围盒（外扩 1.5 格）出口，本船体素有没有挡着。只打本船一条 DDA。 */
    static boolean hullInLine(ServerLevel level, long ownShip, Object ship, Vec3 from, Vec3 u) {
        AABB box = VS2ReflectionHelper.getShipAABB(ship);
        if (box == null) return false;
        double span = exit(box.inflate(1.5), from, u);
        if (span <= 0.05) return false;
        WorldShipRayHit hit = WorldShipRayClip.clipShip(level, ownShip, from, from.add(u.scale(span)));
        return hit != null && !hit.miss() && hit.location() != null;
    }

    /** 射线从 {@code from} 出盒的距离；不在盒内且不进盒为 0。 */
    static double exit(AABB box, Vec3 from, Vec3 u) {
        double far = Double.POSITIVE_INFINITY;
        double near = 0.0;
        double[] o = {from.x, from.y, from.z};
        double[] d = {u.x, u.y, u.z};
        double[] lo = {box.minX, box.minY, box.minZ};
        double[] hi = {box.maxX, box.maxY, box.maxZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1.0E-12) {
                if (o[i] < lo[i] || o[i] > hi[i]) return 0.0;
                continue;
            }
            double t1 = (lo[i] - o[i]) / d[i];
            double t2 = (hi[i] - o[i]) / d[i];
            near = Math.max(near, Math.min(t1, t2));
            far = Math.min(far, Math.max(t1, t2));
        }
        return far >= near && Double.isFinite(far) ? far : 0.0;
    }

    private static Entity create(ServerLevel level, int belt) {
        EntityType<?> type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("createbigcannons", GunPodBallistics.round(belt)));
        if (type == null) {
            type = ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation("createbigcannons", GunPodBallistics.round(belt + 1)));
        }
        return type == null ? null : type.create(level);
    }

    private static ItemStack fuzeStack(String id) {
        if (id == null) return ItemStack.EMPTY;
        Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", id));
        if (item == null) return ItemStack.EMPTY;
        ItemStack stack = new ItemStack(item);
        if (GunPodBallistics.PROXIMITY_FUZE.equals(id)) {
            stack.getOrCreateTag().putInt("DetonationDistance", GunPodBallistics.PROX_DISTANCE);
        }
        return stack;
    }

    /** 开火音和炮口焰沿用旧机炮。 */
    private static void effects(ServerLevel level, Vec3 from, Vec3 u) {
        try {
            RcwsFireFx.cannonMuzzle(level, from, u);
            level.playSound(null, from.x, from.y, from.z,
                    com.yourname.radaraddon.bread.init.MianbaosModernwarfareModSounds.NEW_AUTOCANNON_FIRE.get(),
                    SoundSource.BLOCKS, 2.0F, 1.0F);
        } catch (RuntimeException effectFailure) {
            RadarAddonMod.LOGGER.warn("RCWS cannon round presentation failed: {}", effectFailure.toString());
        }
    }

    /** CBC builds differ in which setters they expose (CampaignGepardGun does the same). */
    private static void call(Object target, String name, Class<?> arg, Object value) {
        try {
            target.getClass().getMethod(name, arg).invoke(target, value);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
        }
    }
}
