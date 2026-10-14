package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModParticleTypes;
import com.yourname.radaraddon.bread.network.MianbaosModernwarfareModVariables;
import com.yourname.radaraddon.fire.FireSpreadHandler;
import com.yourname.radaraddon.munitions.GasCloudTracker;
import com.yourname.radaraddon.munitions.TaovHeBlast;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 面包地雷起爆：高爆 / 毒气 / 燃烧。
 * 燃烧只铺小片可见原版火，不铺 8 格火海。
 */
public final class BreadMineBoom {
    private BreadMineBoom() {}

    public static void pulse(ServerLevel level, BlockPos pos, BlockState state, GhostMineKind kind) {
        if (level == null || pos == null || state == null) {
            return;
        }
        if (!state.hasProperty(BreadMineBlock.ARMED)) {
            return;
        }
        if (!state.getValue(BreadMineBlock.ARMED)) {
            level.setBlock(pos, state.setValue(BreadMineBlock.ARMED, true), 3);
            return;
        }
        if (state.getValue(BreadMineBlock.DETONATE)) {
            detonate(level, pos, kind);
            return;
        }
        if (shouldTripAt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, kind)) {
            forceDetonate(level, pos, state, kind);
        }
    }

    public static void onTouch(ServerLevel level, BlockPos pos, BlockState state, GhostMineKind kind, Entity entity) {
        if (level == null || pos == null || state == null || entity == null) {
            return;
        }
        if (entity instanceof MineCanisterEntity || entity instanceof MineDispenserTansheEntity) {
            return;
        }
        if (!state.hasProperty(BreadMineBlock.ARMED) || !state.getValue(BreadMineBlock.ARMED)) {
            return;
        }
        if (entity instanceof Player pl && (pl.isCreative() || pl.isSpectator())) {
            return;
        }
        forceDetonate(level, pos, state, kind);
    }

    public static void forceDetonate(ServerLevel level, BlockPos pos, BlockState state, GhostMineKind kind) {
        if (level == null || pos == null || state == null) {
            return;
        }
        if (state.hasProperty(BreadMineBlock.DETONATE) && !state.getValue(BreadMineBlock.DETONATE)) {
            level.setBlock(pos, state.setValue(BreadMineBlock.DETONATE, true), 3);
        }
        detonate(level, pos, kind);
    }

    public static void detonate(ServerLevel level, BlockPos pos, GhostMineKind kind) {
        if (level == null || pos == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) {
            return;
        }
        BlockState cur = level.getBlockState(pos);
        if (!(cur.getBlock() instanceof BreadMineBlock)) return;
        if (cur.getBlock() instanceof BreadMineBlock) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        }
        GhostMineKind k = kind == null ? GhostMineKind.HE : kind;
        Vec3 p = com.yourname.radaraddon.destruction.BlastWorldPoint.worldOrNull(level,new Vec3(pos.getX() + 0.5, pos.getY() + 0.2, pos.getZ() + 0.5));
        if (p == null) return;
        playBoom(level, p);
        switch (k) {
            case GAS -> detonateGas(level, p);
            case FIRE -> detonateFire(level, p);
            default -> detonateHe(level, p);
        }
    }

    private static void detonateHe(ServerLevel level, Vec3 p) {
        if (!com.yourname.radaraddon.destruction.WeaponDestruction.highExplosive(level,null,p.x,p.y,p.z,6.5F)) return;
        TaovHeBlast.splashNearbyShips(level, null, p, 6.5F, null);
        AABB box = new AABB(p, p).inflate(5.5);
        for (Entity e : level.getEntities(null, box)) {
            if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                continue;
            }
            if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) {
                continue;
            }
            living.hurt(level.damageSources().explosion(null, null), 45.0F);
            living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 60, 1));
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 100, 1));
            shake(e);
        }
        var small = MianbaosModernwarfareModParticleTypes.EXPLOSIONSMALL.get();
        if (small != null) {
            level.sendParticles(small, p.x, p.y + 0.4, p.z, 12, 0.8, 0.5, 0.8, 0.08);
        }
        puff(level, p, 8);
    }

    private static void detonateFire(ServerLevel level, Vec3 p) {
        AABB box = new AABB(p, p).inflate(5.5);
        for (Entity e : level.getEntities(null, box)) {
            if (!(e instanceof LivingEntity living) || !living.isAlive()) {
                continue;
            }
            if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) {
                continue;
            }
            living.hurt(level.damageSources().explosion(null, null), 8.0F);
            living.setSecondsOnFire(6);
            shake(e);
        }
        FireSpreadHandler.igniteBurst(level, p, 2, 0L);
        paintVisibleFire(level, p, 2);
        var large = MianbaosModernwarfareModParticleTypes.EXPLOSIONLARGE.get();
        if (large != null) {
            level.sendParticles(large, p.x, p.y + 0.4, p.z, 10, 0.9, 0.5, 0.9, 0.06);
        }
        puff(level, p, 6);
    }

    private static void detonateGas(ServerLevel level, Vec3 p) {
        GasCloudTracker.start(level, p, null, 5.0);
        puff(level, p, 4);
    }

    private static void shake(Entity entity) {
        if (!(entity instanceof Player)) {
            return;
        }
        entity.getCapability(MianbaosModernwarfareModVariables.PLAYER_VARIABLES_CAPABILITY, null).ifPresent(cap -> {
            cap.camera_shake = true;
            cap.camera_shake_time = 100;
            cap.syncPlayerVariables(entity);
        });
    }

    public static boolean shouldTripAt(ServerLevel level, double x, double y, double z, GhostMineKind kind) {
        if (level == null || kind == null) {
            return false;
        }
        AABB box = new AABB(x - 0.9, y - 0.4, z - 0.9, x + 0.9, y + 2.4, z + 0.9);
        for (Entity e : level.getEntities(null, box)) {
            if (e == null || !e.isAlive() || e.isSpectator()) {
                continue;
            }
            if (e instanceof MineCanisterEntity || e instanceof MineDispenserTansheEntity) {
                continue;
            }
            if (e instanceof Projectile) {
                continue;
            }
            if (e instanceof Player pl && (pl.isCreative() || pl.isSpectator())) {
                continue;
            }
            if (e instanceof LivingEntity || e instanceof ItemEntity
                    || e instanceof AbstractMinecart || e instanceof Boat) {
                return true;
            }
            String key = String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(e.getType()));
            if (key.contains("trackwork") || key.contains("wheel") || key.contains("track_belt")) {
                return true;
            }
        }
        if (kind == GhostMineKind.HE || kind == GhostMineKind.FIRE) {
            Vec3 p = new Vec3(x, y, z);
            for (VsShipCache.CachedShip ship : VsShipCache.queryAround(level, p, 12.0, y - 6.0)) {
                if (ship == null || ship.pos() == null) {
                    continue;
                }
                double hx = ship.dx() * 0.5 + 1.2;
                double hz = ship.dz() * 0.5 + 1.2;
                double bottom = ship.pos().y - ship.dy() * 0.5;
                if (Math.abs(ship.pos().x - x) <= hx && Math.abs(ship.pos().z - z) <= hz
                        && bottom <= y + 3.0 && bottom >= y - 8.0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void playBoom(ServerLevel level, Vec3 p) {
        level.playSound(null, p.x, p.y, p.z, SoundEvents.GENERIC_EXPLODE, SoundSource.BLOCKS, 4.0F, 0.9F);
        var near = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "new_little_bomb_explode"));
        if (near != null) {
            float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.8, 1.0);
            level.playSound(null, p.x, p.y, p.z, near, SoundSource.BLOCKS, 6.0F, pitch);
        }
        var far = ForgeRegistries.SOUND_EVENTS.getValue(new ResourceLocation("radaraddon", "explode_far_sound"));
        if (far != null) {
            float pitch = (float) Mth.nextDouble(RandomSource.create(), 0.7, 1.0);
            level.playSound(null, p.x, p.y, p.z, far, SoundSource.BLOCKS, 16.0F, pitch);
        }
    }

    private static void puff(ServerLevel level, Vec3 p, int n) {
        level.sendParticles(ParticleTypes.EXPLOSION, p.x, p.y + 0.4, p.z, n, 0.5, 0.35, 0.5, 0.02);
        level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, p.x, p.y + 0.3, p.z, n * 2, 0.8, 0.4, 0.8, 0.02);
    }

    /** 落点附近铺一小片看得见的原版火，AGE 偏高所以烧不久。 */
    private static void paintVisibleFire(ServerLevel level, Vec3 p, int radius) {
        if (level == null || p == null) {
            return;
        }
        int r = Mth.clamp(radius, 1, 3);
        BlockPos origin = BlockPos.containing(p);
        int placed = 0;
        for (int dy = 0; dy <= 1 && placed < 12; dy++) {
            for (int dx = -r; dx <= r && placed < 12; dx++) {
                for (int dz = -r; dz <= r && placed < 12; dz++) {
                    if (dx * dx + dz * dz > r * r) {
                        continue;
                    }
                    if (dx * dx + dz * dz > 1 && level.random.nextFloat() > 0.55F) {
                        continue;
                    }
                    BlockPos air = origin.offset(dx, dy, dz);
                    if (level.getChunkSource().getChunkNow(air.getX() >> 4, air.getZ() >> 4) == null) {
                        continue;
                    }
                    BlockState st = level.getBlockState(air);
                    if (!st.isAir()) {
                        continue;
                    }
                    BlockPos floor = air.below();
                    BlockState under = level.getBlockState(floor);
                    if (under.isAir() || under.liquid() || under.getCollisionShape(level, floor).isEmpty()) {
                        continue;
                    }
                    BlockState fire = Blocks.FIRE.defaultBlockState();
                    if (fire.hasProperty(FireBlock.AGE)) {
                        fire = fire.setValue(FireBlock.AGE, 8 + level.random.nextInt(5));
                    }
                    level.setBlock(air, fire, 3);
                    placed++;
                }
            }
        }
    }
}
