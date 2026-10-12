package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.BreadMunitionFx;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.index.CBCMunitionPropertiesHandlers;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonCommonShellProperties;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonFuzePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.big_cannon.config.BigCannonProjectilePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.BallisticPropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.EntityDamagePropertiesComponent;
import rbasamoyai.createbigcannons.munitions.config.components.ExplosionPropertiesComponent;

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;

/**
 * Illumination shell — deploys after delay, places a multi-point light grid,
 * slow descent. Client uses IlluminationShellRenderer for visible flare FX.
 */
public class IlluminationShellProjectile extends FuzedBigCannonProjectile {

    private static final int FLARE_DELAY_TICKS = 50;
    private static final int FLARE_DURATION_TICKS = 800;
    private static final double DESCENT_SPEED = -0.012;
    private static final double HORIZONTAL_DAMPING = 0.90;
    private static final int LIGHT_LEVEL = 15;
    /**
     * Dense light grid — MC light falloff ~15 blocks, so spacing ≤12 and radius ~40
     * produces a large night-lit circle.
     */
    private static final int[][] LIGHT_OFFSETS = buildLightOffsets();

    private static int[][] buildLightOffsets() {
        java.util.ArrayList<int[]> list = new java.util.ArrayList<>();
        list.add(new int[]{0, 0, 0});
        list.add(new int[]{0, 6, 0});
        list.add(new int[]{0, -4, 0});
        // Rings every 10 blocks out to 40
        for (int r = 10; r <= 40; r += 10) {
            int steps = Math.max(8, r);
            for (int i = 0; i < steps; i++) {
                double a = (Math.PI * 2.0 * i) / steps;
                int x = (int) Math.round(Math.cos(a) * r);
                int z = (int) Math.round(Math.sin(a) * r);
                list.add(new int[]{x, 0, z});
                if (r <= 30) {
                    list.add(new int[]{x, 4, z});
                }
            }
        }
        // Cross axes for denser center fill
        for (int d = 5; d <= 35; d += 5) {
            list.add(new int[]{d, 0, 0});
            list.add(new int[]{-d, 0, 0});
            list.add(new int[]{0, 0, d});
            list.add(new int[]{0, 0, -d});
            list.add(new int[]{d, 0, d});
            list.add(new int[]{d, 0, -d});
            list.add(new int[]{-d, 0, d});
            list.add(new int[]{-d, 0, -d});
        }
        return list.toArray(new int[0][]);
    }

    private static final EntityDataAccessor<Boolean> DEPLOYED =
            SynchedEntityData.defineId(IlluminationShellProjectile.class, EntityDataSerializers.BOOLEAN);

    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    private final List<BlockPos> lightPositions = new ArrayList<>();

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, IlluminationShellProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, IlluminationShellProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，"
                        + "照明弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
            }
        }
        CBC_DEFINE_SYNCHED_DATA = mh;

        EntityDataAccessor<Integer> mass = null;
        try {
            for (Field f : rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == EntityDataAccessor.class) {
                    f.setAccessible(true);
                    EntityDataAccessor<?> accessor = (EntityDataAccessor<?>) f.get(null);
                    if (accessor != null && accessor.getSerializer() == EntityDataSerializers.INT) {
                        mass = (EntityDataAccessor<Integer>) accessor;
                        break;
                    }
                }
            }
        } catch (Exception ignored) {}
        CBC_PROJECTILE_MASS = mass;
    }

    public IlluminationShellProjectile(EntityType<? extends IlluminationShellProjectile> type, Level level) {
        super(type, level);
    }

    public boolean isDeployed() {
        return this.entityData.get(DEPLOYED);
    }

    /** 客户端照明弹粒子：同一 tick 只喷一次（renderer 每帧都会走） */
    public int lastFlareFxTick = Integer.MIN_VALUE;

    private void setDeployed(boolean value) {
        this.entityData.set(DEPLOYED, value);
    }

    @Override
    protected void defineSynchedData() {
        if (CBC_DEFINE_SYNCHED_DATA != null) {
            try {
                CBC_DEFINE_SYNCHED_DATA.invoke(this);
            } catch (Throwable e) {
                throw new RuntimeException("Failed to call AbstractCannonProjectile.defineSynchedData via MethodHandle", e);
            }
        } else {
            if (CBC_PROJECTILE_MASS != null) {
                try {
                    this.entityData.define(CBC_PROJECTILE_MASS, 0);
                } catch (IllegalArgumentException e) {
                    // already defined
                }
            }
        }
        this.entityData.define(DEPLOYED, false);
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickFlare();
        }
        super.tick();
    }

    /** 展开后放宽实体默认视距，配合 clientTrackingRange 覆盖 ~400m */
    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        if (isDeployed()) {
            return distance < 400.0 * 400.0;
        }
        return super.shouldRenderAtSqrDistance(distance);
    }

    private void tickFlare() {
        int tick = this.getPersistentData().getInt("illumination_tick");
        tick++;
        this.getPersistentData().putInt("illumination_tick", tick);

        if (tick <= FLARE_DELAY_TICKS) {
            return;
        }

        int flareTick = tick - FLARE_DELAY_TICKS;

        if (!isDeployed()) {
            setDeployed(true);
            if (level() instanceof ServerLevel sl) {
                BreadMunitionFx.flareBurst(sl, getX(), getY(), getZ());
            }
        }

        if (flareTick > FLARE_DURATION_TICKS) {
            clearLights();
            this.discard();
            return;
        }

        Vec3 vel = this.getDeltaMovement();
        double newVx = vel.x * HORIZONTAL_DAMPING;
        double newVz = vel.z * HORIZONTAL_DAMPING;
        this.setDeltaMovement(newVx, DESCENT_SPEED, newVz);

        if (level() instanceof ServerLevel sl) {
            Vec3 pos = this.position();
            if (flareTick % 2 == 0) {
                BreadMunitionFx.flare(sl, pos.x, pos.y, pos.z);
            }
            // Only rebuild light grid when the flare moved enough (avoids thrashing)
            BlockPos center = BlockPos.containing(pos);
            int lx = this.getPersistentData().getInt("grid_cx");
            int ly = this.getPersistentData().getInt("grid_cy");
            int lz = this.getPersistentData().getInt("grid_cz");
            boolean needRefresh = !this.getPersistentData().getBoolean("grid_placed")
                    || center.distManhattan(new BlockPos(lx, ly, lz)) >= 3;
            if (needRefresh) {
                refreshLightGrid(sl, center);
                this.getPersistentData().putBoolean("grid_placed", true);
                this.getPersistentData().putInt("grid_cx", center.getX());
                this.getPersistentData().putInt("grid_cy", center.getY());
                this.getPersistentData().putInt("grid_cz", center.getZ());
            }
        }
    }

    private void refreshLightGrid(ServerLevel sl, BlockPos center) {
        clearLights();
        for (int[] off : LIGHT_OFFSETS) {
            BlockPos pos = center.offset(off[0], off[1], off[2]);
            if (!canPlaceLight(sl, pos)) {
                pos = findNearbyAir(sl, pos);
                if (pos == null) continue;
            }
            BlockState light = Blocks.LIGHT.defaultBlockState().setValue(BlockStateProperties.LEVEL, LIGHT_LEVEL);
            sl.setBlock(pos, light, 3);
            lightPositions.add(pos.immutable());
        }
    }

    private static boolean canPlaceLight(ServerLevel sl, BlockPos pos) {
        BlockState state = sl.getBlockState(pos);
        return state.isAir() || state.canBeReplaced() || state.is(Blocks.LIGHT);
    }

    private static BlockPos findNearbyAir(ServerLevel sl, BlockPos origin) {
        for (int dy = 0; dy <= 3; dy++) {
            BlockPos up = origin.above(dy);
            if (canPlaceLight(sl, up)) return up;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = origin.relative(d);
            if (canPlaceLight(sl, side)) return side;
        }
        return null;
    }

    private void clearLights() {
        if (!(level() instanceof ServerLevel sl)) return;
        for (BlockPos pos : lightPositions) {
            if (sl.getBlockState(pos).is(Blocks.LIGHT)) {
                sl.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            }
        }
        lightPositions.clear();
        // Legacy single-light cleanup
        if (this.getPersistentData().getBoolean("has_light")) {
            BlockPos old = new BlockPos(
                    this.getPersistentData().getInt("light_x"),
                    this.getPersistentData().getInt("light_y"),
                    this.getPersistentData().getInt("light_z"));
            if (sl.getBlockState(old).is(Blocks.LIGHT)) {
                sl.setBlock(old, Blocks.AIR.defaultBlockState(), 3);
            }
            this.getPersistentData().putBoolean("has_light", false);
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide()) {
            clearLights();
        }
        super.remove(reason);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Deployed", isDeployed());
        ListTag list = new ListTag();
        for (BlockPos p : lightPositions) {
            list.add(LongTag.valueOf(p.asLong()));
        }
        tag.put("LightPositions", list);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setDeployed(tag.getBoolean("Deployed"));
        lightPositions.clear();
        ListTag list = tag.getList("LightPositions", Tag.TAG_LONG);
        for (int i = 0; i < list.size(); i++) {
            lightPositions.add(BlockPos.of(((LongTag) list.get(i)).getAsLong()));
        }
    }

    @Override
    protected void detonate(Position position) {
        int tick = this.getPersistentData().getInt("illumination_tick");
        if (tick <= FLARE_DELAY_TICKS) {
            this.getPersistentData().putInt("illumination_tick", FLARE_DELAY_TICKS);
            Vec3 vel = this.getDeltaMovement();
            this.setDeltaMovement(vel.x * 0.15, Math.min(vel.y, -0.03), vel.z * 0.15);
            return;
        }
        clearLights();
        this.discard();
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = RadarAddonMod.ILLUMINATION_SHELL_BLOCK.get().defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) {
            state = state.setValue(BlockStateProperties.FACING, Direction.NORTH);
        }
        return state;
    }

    @Nonnull
    @Override
    protected BigCannonFuzePropertiesComponent getFuzeProperties() {
        return this.getAllProperties().fuze();
    }

    @Nonnull
    @Override
    protected BigCannonProjectilePropertiesComponent getBigCannonProjectileProperties() {
        return this.getAllProperties().bigCannonProperties();
    }

    @Nonnull
    @Override
    public EntityDamagePropertiesComponent getDamageProperties() {
        return this.getAllProperties().damage();
    }

    @Nonnull
    @Override
    protected BallisticPropertiesComponent getBallisticProperties() {
        return this.getAllProperties().ballistics();
    }

    protected BigCannonCommonShellProperties getAllProperties() {
        BigCannonCommonShellProperties props = CBCMunitionPropertiesHandlers.COMMON_SHELL_BIG_CANNON_PROJECTILE.getPropertiesOf(this);
        if (props == null) {
            return new BigCannonCommonShellProperties(
                BallisticPropertiesComponent.DEFAULT,
                EntityDamagePropertiesComponent.DEFAULT,
                BigCannonProjectilePropertiesComponent.DEFAULT,
                BigCannonFuzePropertiesComponent.DEFAULT,
                ExplosionPropertiesComponent.DEFAULT
            );
        }
        return props;
    }
}
