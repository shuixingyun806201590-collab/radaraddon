package com.yourname.radaraddon.munitions.big_cannon;

import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.munitions.ExplosionSequence;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.munitions.BreadMunitionFx;
import com.yourname.radaraddon.munitions.EmpPulseTracker;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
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
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;

import javax.annotation.Nonnull;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * EMP shell — arming delay + ignore launch ship so it does not muzzle-blast self.
 */
public class EMPProjectile extends FuzedBigCannonProjectile {

    private static final double EMP_RADIUS = 55.0;
    private static final double EMP_DAMPENING = 0.01;
    private static final int EMP_DURATION_TICKS = 120;
    private static final double DETONATION_RANGE = 16.0;
    /** Do not proximity-fuse until clear of own hull. */
    private static final int ARMING_TICKS = 45;
    private static final double MIN_ARM_DISTANCE = 28.0;

    private static final MethodHandle CBC_DEFINE_SYNCHED_DATA;
    private static final EntityDataAccessor<Integer> CBC_PROJECTILE_MASS;

    static {
        MethodHandle mh = null;
        try {
            Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                    .getDeclaredMethod("defineSynchedData");
            m.setAccessible(true);
            mh = MethodHandles.lookup().unreflectSpecial(m, EMPProjectile.class);
        } catch (Throwable ignored) {
            try {
                Method m = rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile.class
                        .getDeclaredMethod("m_8097_");
                m.setAccessible(true);
                mh = MethodHandles.lookup().unreflectSpecial(m, EMPProjectile.class);
            } catch (Throwable e) {
                System.err.println("[雷达附属] 警告：无法获取 AbstractCannonProjectile.defineSynchedData 的 MethodHandle，"
                        + "EMP 弹发射时可能因缺少 PROJECTILE_MASS 而崩溃。错误：" + e.getMessage());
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

    public EMPProjectile(EntityType<? extends EMPProjectile> type, Level level) {
        super(type, level);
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
    }

    @Override
    public void tick() {
        if (!level().isClientSide()) {
            tickEmp();
        }
        super.tick();
    }

    private void rememberLaunchShip(ServerLevel sl) {
        if (this.getPersistentData().contains("launch_ship")) return;
        Object ship = VS2ReflectionHelper.getShipManagingPos(sl, BlockPos.containing(this.position()));
        long id = ship != null ? VS2ReflectionHelper.getShipId(ship) : 0L;
        this.getPersistentData().putLong("launch_ship", id);
        this.getPersistentData().putDouble("spawn_x", getX());
        this.getPersistentData().putDouble("spawn_y", getY());
        this.getPersistentData().putDouble("spawn_z", getZ());
    }

    private void tickEmp() {
        if (!(level() instanceof ServerLevel sl)) return;
        rememberLaunchShip(sl);

        int tick = this.getPersistentData().getInt("emp_tick");
        tick++;
        this.getPersistentData().putInt("emp_tick", tick);

        Vec3 pos = this.position();
        Vec3 vel = this.getDeltaMovement();
        double speed = vel.length();

        if (speed < 0.05) {
            int stuck = this.getPersistentData().getInt("stuck_tick");
            stuck++;
            this.getPersistentData().putInt("stuck_tick", stuck);
            // Stuck only after arming — avoid muzzle "stuck" on ship blocks
            if (tick >= ARMING_TICKS && stuck >= 20) {
                triggerEmp(pos);
                this.discard();
                return;
            }
        } else {
            this.getPersistentData().putInt("stuck_tick", 0);
        }

        if (tick < ARMING_TICKS) return;

        Vec3 spawn = new Vec3(
                this.getPersistentData().getDouble("spawn_x"),
                this.getPersistentData().getDouble("spawn_y"),
                this.getPersistentData().getDouble("spawn_z"));
        if (pos.distanceTo(spawn) < MIN_ARM_DISTANCE) return;

        long launchShip = this.getPersistentData().getLong("launch_ship");
        BlockPos origin = BlockPos.containing(pos);
        for (VsShipCache.CachedShip ship : VsShipCache.query(sl, origin, 80.0, Double.NEGATIVE_INFINITY)) {
            if (launchShip != 0 && ship.id() == launchShip) continue;
            Vec3 shipPos = ship.predictedPos(sl.getGameTime());
            if (pos.distanceTo(shipPos) < DETONATION_RANGE) {
                triggerEmp(pos);
                this.discard();
                return;
            }
        }
    }

    @Override
    protected void detonate(Position position) {
        // Impact fuze still works, but skip if still inside arming envelope on own ship
        if (level() instanceof ServerLevel sl) {
            rememberLaunchShip(sl);
            int tick = this.getPersistentData().getInt("emp_tick");
            if (tick < ARMING_TICKS) {
                // Soft-dud until armed: do nothing (CBC may discard; force arm next ticks via stuck)
                com.yourname.radaraddon.destruction.TerminalDiag.declined(this, "emp_shell_unarmed", new Vec3(position.x(), position.y(), position.z()));
                return;
            }
        }
        triggerEmp(new Vec3(position.x(), position.y(), position.z()));
    }

    private void triggerEmp(Vec3 pos) {
        if (this.getPersistentData().getBoolean("emp_triggered")) return;
        this.getPersistentData().putBoolean("emp_triggered", true);

        if (level() instanceof ServerLevel sl) {
            sl.explode(this, pos.x, pos.y, pos.z, 1.5f, false,
                    net.minecraft.world.level.Level.ExplosionInteraction.NONE);
            level().playSound(null, pos.x, pos.y, pos.z, ModSounds.EMP_PULSE.get(), SoundSource.BLOCKS, 4.0f, 0.85f);
            BreadMunitionFx.empBlast(sl, pos);
            EmpPulseTracker.start(sl, pos, EMP_RADIUS, EMP_DAMPENING, EMP_DURATION_TICKS);
        }
        ExplosionSequence.emp(level(), pos).triggerAll();
    }

    @Override
    public BlockState getRenderedBlockState() {
        BlockState state = RadarAddonMod.EMP_BLOCK.get().defaultBlockState();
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
