package com.yourname.radaraddon.rotor;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.init.ModParticles;
import com.yourname.radaraddon.menu.HeliRotorMenu;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 螺旋桨：底部吃 Create 轴，推力对齐控制学喷气（指令牛顿 × 转速/256 × 完好度）。
 * 不走飞艇总控总线。
 */
public class HeliRotorBlockEntity extends KineticBlockEntity
        implements GeoBlockEntity, MenuProvider, IHaveGoggleInformation {

    /** 控制学喷气默认上限 300000 N；我们略高。 */
    public static final double JET_REF_THRUST = 300_000.0;
    public static final double THRUST_VS_JET = 1.25;
    public static final float FULL_RPM = 256f;
    private static final double TILT_MAX = Math.toRadians(45.0);
    private static final double DUST_MAX_HEIGHT = 24.0;
    private static final double DUST_MIN_CLEARANCE = 1.5;
    private static final int DUST_INTERVAL = 3;
    private static final float BLADE_RAD_PER_TICK = 0.95f;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final RotorKind kind;
    /** GUI / 飞控指令推力（牛顿，可负）。 */
    private double commandedThrust;
    private double deliveredThrust;
    private double horizontalTilt;
    private double verticalTilt;
    private float bladeAngle;
    private Object cachedShip;
    private Object forceApplier;
    private boolean forceAttached;
    private int shipRefresh;
    private int dustCooldown;
    private int syncCooldown;
    private String playingAnim = "1";
    private float integrity = 1f;
    private float wingmanSpin;

    private final SimpleContainerData containerData = new SimpleContainerData(HeliRotorMenu.DATA_COUNT);

    public HeliRotorBlockEntity(BlockPos pos, BlockState state) {
        this(pos, state, kindFromState(state));
    }

    public HeliRotorBlockEntity(BlockPos pos, BlockState state, RotorKind kind) {
        super(RadarAddonMod.HELI_ROTOR_ENTITY.get(), pos, state);
        this.kind = kind;
    }

    private static RotorKind kindFromState(BlockState state) {
        if (state.getBlock() instanceof HeliRotorBlock hb) return hb.kind();
        return RotorKind.HELI_2;
    }

    public RotorKind kind() {
        return kind;
    }

    public double maxThrustNewtons() {
        return JET_REF_THRUST * THRUST_VS_JET * kind.liftMult;
    }

    public double getCommandedThrust() {
        return commandedThrust;
    }

    public double getDeliveredThrust() {
        return deliveredThrust;
    }

    public double getHorizontalTilt() {
        return horizontalTilt;
    }

    public double getVerticalTilt() {
        return verticalTilt;
    }

    /** 声音 / 旧 GUI：指令占最大推力的比例。 */
    public float getThrottle() {
        double max = Math.max(1.0, maxThrustNewtons());
        return Mth.clamp((float) (Math.abs(commandedThrust) / max), 0f, 1f);
    }

    public float getTargetThrottle() {
        return getThrottle();
    }

    public boolean isAutoEnabled() {
        return false;
    }

    public float getRpm() {
        return Math.abs(getSpeed());
    }

    public float spinRatio() {
        if (wingmanSpin > 0.001f) {
            return Mth.clamp(wingmanSpin, 0f, 1.25f);
        }
        return Mth.clamp(Math.abs(getSpeed()) / FULL_RPM, 0f, 1.25f);
    }

    /** 僚机组装件上没有 Create 轴，用这个转桨，不要走 VS 推力 tick。 */
    public void setWingmanSpin(float ratio) {
        float next = Mth.clamp(ratio, 0f, 1.25f);
        if (Math.abs(next - wingmanSpin) < 0.02f) {
            return;
        }
        wingmanSpin = next;
        setChanged();
        sendData();
    }

    public void tickWingmanVisual() {
        bladeAngle += spinRatio() * BLADE_RAD_PER_TICK;
        if (bladeAngle > Mth.TWO_PI * 64f) bladeAngle %= Mth.TWO_PI;
    }

    public double kineticFactor() {
        if (isOverStressed()) return 0.0;
        return Mth.clamp(Math.abs(getSpeed()) / (double) FULL_RPM, 0.0, 1.25);
    }

    public float getIntegrity() {
        return integrity;
    }

    public void damageIntegrity(float amount) {
        integrity = Mth.clamp(integrity - amount, 0f, 1f);
        setChanged();
        sendData();
    }

    public void repairIntegrity(float amount) {
        integrity = Mth.clamp(integrity + amount, 0f, 1f);
        setChanged();
        sendData();
    }

    public float stressDemandSu() {
        return kind.stressSu();
    }

    public float bladeAngleRad(float partialTick) {
        return bladeAngle + spinRatio() * BLADE_RAD_PER_TICK * partialTick;
    }

    public String spinAnimName() {
        return "1";
    }

    @Override
    public float calculateStressApplied() {
        float impact = kind.stressSu();
        this.lastStressApplied = impact;
        return impact;
    }

    public void setCommandedThrust(double newtons) {
        double max = maxThrustNewtons();
        commandedThrust = Mth.clamp(newtons, -max, max);
        setChanged();
        syncContainerData();
        sendData();
    }

    public void setHorizontalTilt(double radians) {
        horizontalTilt = Mth.clamp(radians, -TILT_MAX, TILT_MAX);
        setChanged();
        sendData();
    }

    public void setVerticalTilt(double radians) {
        verticalTilt = Mth.clamp(radians, -TILT_MAX, TILT_MAX);
        setChanged();
        sendData();
    }

    public void setHorizontalTiltDeg(double deg) {
        setHorizontalTilt(Math.toRadians(deg));
    }

    public void setVerticalTiltDeg(double deg) {
        setVerticalTilt(Math.toRadians(deg));
    }

    public void adjustHorizontalTiltDeg(int deltaDeg) {
        setHorizontalTiltDeg(Math.toDegrees(horizontalTilt) + deltaDeg);
    }

    public void adjustVerticalTiltDeg(int deltaDeg) {
        setVerticalTiltDeg(Math.toDegrees(verticalTilt) + deltaDeg);
    }

    /** 控制学喷气 setOutputThrust(hx,hy,hz)：模长=推力，方向拆水平/垂直倾角。 */
    public void setOutputThrust(double hx, double hy, double hz) {
        double scale = Math.sqrt(hx * hx + hy * hy + hz * hz);
        if (scale < 1e-9) {
            setCommandedThrust(0);
            return;
        }
        double nx = hx / scale;
        double ny = hy / scale;
        double h = Math.asin(Mth.clamp(nx, -1.0, 1.0));
        double cosh = Math.cos(h);
        if (Math.abs(cosh) < 1e-10) cosh = Math.copySign(1e-10, cosh);
        double v = Math.asin(Mth.clamp(ny / cosh, -1.0, 1.0));
        setHorizontalTilt(h);
        setVerticalTilt(v);
        setCommandedThrust(scale);
    }

    public void toggleAuto() {
        // 已取消 AUTO / 飞艇总控
    }

    public void setAutoEnabled(boolean on) {
        // 已取消 AUTO / 飞艇总控
    }

    public void adjustTargetThrottlePct(int deltaPct) {
        setTargetThrottlePct(Math.round(getThrottle() * 100f) + deltaPct);
    }

    public void setTargetThrottlePct(int pct) {
        double frac = Mth.clamp(pct, 0, 100) / 100.0;
        setCommandedThrust(frac * maxThrustNewtons());
    }

    public int comparatorOutput() {
        double max = Math.max(1.0, maxThrustNewtons());
        return Mth.clamp((int) Math.round(Math.abs(deliveredThrust) / max * 15.0), 0, 15);
    }

    private void syncContainerData() {
        double max = Math.max(1.0, maxThrustNewtons());
        containerData.set(HeliRotorMenu.DATA_TARGET,
                Mth.clamp((int) Math.round(Math.abs(commandedThrust) / max * 1000.0), 0, 1000));
        containerData.set(HeliRotorMenu.DATA_THROTTLE,
                Mth.clamp((int) Math.round(Math.abs(deliveredThrust) / max * 1000.0), 0, 1000));
        containerData.set(HeliRotorMenu.DATA_RPM, Math.round(Math.abs(getSpeed()) * 10f));
        containerData.set(HeliRotorMenu.DATA_AUTO, isOverStressed() ? 1 : 0);
        containerData.set(HeliRotorMenu.DATA_CONNECTED, cachedShip != null ? 1 : 0);
        containerData.set(HeliRotorMenu.DATA_KIND, kind.ordinal());
        containerData.set(HeliRotorMenu.DATA_H_TILT, (int) Math.round(Math.toDegrees(horizontalTilt) * 10.0));
        containerData.set(HeliRotorMenu.DATA_V_TILT, (int) Math.round(Math.toDegrees(verticalTilt) * 10.0));
        containerData.set(HeliRotorMenu.DATA_KINETIC, Mth.clamp((int) Math.round(kineticFactor() * 1000.0), 0, 1500));
        containerData.set(HeliRotorMenu.DATA_DELIVERED, (int) Math.round(deliveredThrust));
        containerData.set(HeliRotorMenu.DATA_MAX, (int) Math.round(max));
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable(getBlockState().getBlock().getDescriptionId());
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        syncContainerData();
        return new HeliRotorMenu(id, worldPosition, containerData);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
        super.addToGoggleTooltip(tooltip, sneaking);
        String size = kind.isTail() ? "尾桨" : (kind.isLarge() ? "大型" : "轻型");
        tooltip.add(Component.literal("    " + size + " " + kind.blades + "桨"));
        tooltip.add(Component.literal(String.format("    推力 %.0f / %.0f N", deliveredThrust, maxThrustNewtons())));
        tooltip.add(Component.literal(String.format("    转速 %.0f RPM  应力 %.1f SU",
                Math.abs(getSpeed()), kind.stressSu())));
        if (isOverStressed()) {
            tooltip.add(Component.literal("    §c应力过载"));
        }
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;
        if (level.isClientSide) {
            bladeAngle += spinRatio() * BLADE_RAD_PER_TICK;
            if (bladeAngle > Mth.TWO_PI * 64f) bladeAngle %= Mth.TWO_PI;
            try {
                Class.forName("com.yourname.radaraddon.client.HeliRotorClientHooks")
                        .getMethod("onTick", HeliRotorBlockEntity.class, Level.class, BlockPos.class)
                        .invoke(null, this, level, worldPosition);
            } catch (Throwable ignored) {}
            return;
        }
        tickServer();
    }

    private void tickServer() {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;

        int analog = analogCommand();
        if (analog > 0) {
            commandedThrust = (analog / 15.0) * maxThrustNewtons();
        }

        double k = kineticFactor() * Math.max(0.0, integrity);
        deliveredThrust = commandedThrust * k;

        shipRefresh++;
        if (cachedShip == null || shipRefresh >= 40) {
            shipRefresh = 0;
            Object ship0 = VsPhysics.shipAt(level, worldPosition);
            if (ship0 != cachedShip) {
                cachedShip = ship0;
                forceApplier = null;
                forceAttached = false;
            }
        }

        Object ship = cachedShip;
        if (ship == null || Math.abs(deliveredThrust) < 1.0 || integrity < 0.05f) {
            syncContainerData();
            if (syncCooldown-- <= 0) {
                syncCooldown = 12;
                sendData();
            }
            return;
        }

        if (!forceAttached || forceApplier == null) {
            forceApplier = VsPhysics.attachApplier(ship);
            forceAttached = forceApplier != null;
        }

        Vec3 localDir = thrustDirLocal();
        Vec3 worldDir = VSCompat.transformDirectionToWorld(ship, localDir);
        if (worldDir == null || worldDir.lengthSqr() < 1e-8) worldDir = localDir;
        else worldDir = worldDir.normalize();
        Vec3 worldForce = worldDir.scale(deliveredThrust);
        VsPhysics.applyForce(ship, forceApplier, worldForce);

        Vec3 applyAt = null;
        if (level instanceof ServerLevel sl) {
            applyAt = VsShipCache.getBlockWorldPos(sl, worldPosition);
        }
        Vec3 massCenter = VS2ReflectionHelper.getShipPos(ship);
        if (massCenter != null && applyAt != null) {
            Vec3 r = applyAt.subtract(massCenter);
            Vec3 torque = r.cross(worldForce);
            if (torque.lengthSqr() > 1e-6) {
                VsPhysics.applyTorque(ship, forceApplier, torque);
            }
        }

        dustCooldown--;
        if (dustCooldown <= 0 && spinRatio() > 0.2f && level instanceof ServerLevel sl
                && !kind.isTail()
                && com.yourname.radaraddon.vs2.PhysicsLoadGovernor.allowDust()) {
            dustCooldown = DUST_INTERVAL;
            try {
                spawnDust(sl, worldPosition, spinRatio());
            } catch (Throwable ignored) {
            }
        }

        syncContainerData();
        if (syncCooldown-- <= 0) {
            syncCooldown = 12;
            sendData();
        }
    }

    /** 侧面 + 上方红石（底部是轴，不读）。0 = 不覆盖 GUI/飞控。 */
    private int analogCommand() {
        int max = 0;
        max = Math.max(max, level.getSignal(worldPosition.above(), Direction.DOWN));
        for (Direction d : Direction.Plane.HORIZONTAL) {
            max = Math.max(max, level.getSignal(worldPosition.relative(d), d.getOpposite()));
        }
        return Mth.clamp(max, 0, 15);
    }

    private Vec3 thrustDirLocal() {
        Direction facing = getBlockState().getValue(HeliRotorBlock.FACING);
        Vec3 basisT;
        Vec3 basisV;
        if (kind.isTail()) {
            basisT = Vec3.atLowerCornerOf(facing.getNormal());
            basisV = new Vec3(0, 1, 0);
            if (Math.abs(basisT.dot(basisV)) > 0.9) basisV = new Vec3(1, 0, 0);
        } else {
            basisT = new Vec3(0, 1, 0);
            basisV = Vec3.atLowerCornerOf(facing.getOpposite().getNormal());
        }
        Vec3 basisH = basisT.cross(basisV);
        if (basisH.lengthSqr() < 1e-8) basisH = new Vec3(1, 0, 0);
        else basisH = basisH.normalize();
        basisV = basisH.cross(basisT);
        if (basisV.lengthSqr() < 1e-8) basisV = new Vec3(0, 0, 1);
        else basisV = basisV.normalize();
        if (basisT.lengthSqr() > 1e-8) basisT = basisT.normalize();

        double h = horizontalTilt;
        double v = verticalTilt;
        double sh = Math.sin(h);
        double sv = Math.sin(v) * Math.cos(h);
        double st = Math.cos(v) * Math.cos(h);
        Vec3 dir = basisH.scale(sh).add(basisV.scale(sv)).add(basisT.scale(st));
        if (dir.lengthSqr() < 1e-8) return basisT;
        return dir.normalize();
    }

    private static void spawnDust(ServerLevel sl, BlockPos rotorPos, float spin) {
        Vec3 world = VsShipCache.getBlockWorldPos(sl, rotorPos);
        if (world == null || !Double.isFinite(world.x)) return;

        int gx = Mth.floor(world.x);
        int gz = Mth.floor(world.z);
        if (!sl.hasChunk(gx >> 4, gz >> 4)) return;

        double groundY = findTerrainY(sl, gx, gz, world.y);
        if (Double.isNaN(groundY)) return;

        double clearance = world.y - groundY;
        if (clearance < DUST_MIN_CLEARANCE || clearance > DUST_MAX_HEIGHT) return;

        double strength = spin * (1.0 - clearance / DUST_MAX_HEIGHT);
        if (strength < 0.1) return;

        int count = Mth.clamp((int) (16 + strength * 36), 14, 52);
        double discR = 3.5 + strength * 7.0;
        double blow = 0.28 + strength * 0.75;
        double cx = world.x;
        double cy = groundY + 0.12;
        double cz = world.z;
        var rand = sl.random;

        for (int i = 0; i < count; i++) {
            double angle = rand.nextDouble() * Mth.TWO_PI;
            double r = Math.sqrt(rand.nextDouble()) * discR;
            double px = cx + Math.cos(angle) * r;
            double pz = cz + Math.sin(angle) * r;
            double nx = Math.cos(angle);
            double nz = Math.sin(angle);
            double speed = blow * (0.55 + rand.nextDouble() * 0.85);
            double vx = nx * speed;
            double vz = nz * speed;
            double vy = 0.02 + rand.nextDouble() * 0.07 * strength;

            sl.sendParticles(ModParticles.ROTOR_DUST.get(),
                    px, cy, pz, 0, vx, vy, vz, 1.0);
            if ((i & 1) == 0) {
                sl.sendParticles(ModParticles.ROTOR_DUST.get(),
                        px, cy + 0.05, pz, 0, vx * 0.85, vy * 1.1, vz * 0.85, 1.0);
            }
            if (strength > 0.25 && (i % 3) == 0) {
                sl.sendParticles(ModParticles.ROTOR_SAND.get(),
                        px, cy, pz, 0, vx * 1.25, vy * 0.45, vz * 1.25, 1.0);
            }
        }
    }

    private static double findTerrainY(Level level, int gx, int gz, double rotorWorldY) {
        int hm = level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
        if (hm > level.getMinBuildHeight() && (rotorWorldY - hm) <= DUST_MAX_HEIGHT + 2) {
            return hm;
        }
        int startY = Math.min(Mth.floor(rotorWorldY) - 1, level.getMaxBuildHeight() - 1);
        int minY = Math.max(level.getMinBuildHeight(), startY - (int) DUST_MAX_HEIGHT - 2);
        for (int y = startY; y >= minY; y--) {
            BlockPos p = new BlockPos(gx, y, gz);
            BlockState st = level.getBlockState(p);
            if (st.isAir()) continue;
            if (st.getCollisionShape(level, p).isEmpty() && st.getFluidState().isEmpty()) continue;
            return y + 1.0;
        }
        return Double.NaN;
    }

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        tag.putDouble("CmdThrust", commandedThrust);
        tag.putDouble("HTilt", horizontalTilt);
        tag.putDouble("VTilt", verticalTilt);
        tag.putFloat("Integrity", integrity);
        tag.putDouble("Delivered", deliveredThrust);
        tag.putFloat("WmSpin", wingmanSpin);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        if (tag.contains("CmdThrust")) {
            commandedThrust = tag.getDouble("CmdThrust");
        } else if (tag.contains("Throttle")) {
            commandedThrust = tag.getFloat("Throttle") * maxThrustNewtons();
        }
        horizontalTilt = tag.contains("HTilt") ? tag.getDouble("HTilt") : 0.0;
        verticalTilt = tag.contains("VTilt") ? tag.getDouble("VTilt") : 0.0;
        integrity = tag.contains("Integrity") ? Mth.clamp(tag.getFloat("Integrity"), 0f, 1f) : 1f;
        deliveredThrust = tag.contains("Delivered") ? tag.getDouble("Delivered") : 0.0;
        wingmanSpin = tag.contains("WmSpin") ? Mth.clamp(tag.getFloat("WmSpin"), 0f, 1.25f) : wingmanSpin;
        double max = maxThrustNewtons();
        commandedThrust = Mth.clamp(commandedThrust, -max, max);
        horizontalTilt = Mth.clamp(horizontalTilt, -TILT_MAX, TILT_MAX);
        verticalTilt = Mth.clamp(verticalTilt, -TILT_MAX, TILT_MAX);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "spin", 5, state -> {
            if (!"1".equals(playingAnim) || state.getController().getCurrentAnimation() == null) {
                playingAnim = "1";
                return state.setAndContinue(RawAnimation.begin().thenLoop("1"));
            }
            return PlayState.CONTINUE;
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
