package com.yourname.radaraddon.rotor;

import com.simibubi.create.content.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.menu.HeliRotorMenu;
import com.yourname.radaraddon.testflight.craft.RotorLaw;
import com.yourname.radaraddon.testflight.craft.PropellerEngine;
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
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;

/**
 * 螺旋桨：内置驱动，底部 Create 轴可选，推力对齐控制学喷气（指令牛顿 × 转速/256 × 完好度）。
 * 不走飞艇总控总线。
 */
public class HeliRotorBlockEntity extends KineticBlockEntity
        implements GeoBlockEntity, MenuProvider, IHaveGoggleInformation {

    /** 原始推力基准。主桨升力系数单独应用，尾桨只控制偏航。 */
    public static final double JET_REF_THRUST = 300_000.0;
    public static final double THRUST_VS_JET = 2.5;
    public static final float FULL_RPM = 256f;
    private static final double TILT_MAX = Math.toRadians(45.0);
    private static final float BLADE_RAD_PER_TICK = 0.95f;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final RotorKind kind;
    /** GUI / 飞控指令推力（牛顿，可负）。 */
    private double commandedThrust;
    private double deliveredThrust;
    // Runtime only. Keep the original redstone/CC setpoint for handback.
    private long pilotUntil = Long.MIN_VALUE;
    private double pilotFraction;
    private int pilotPhase;
    private long spinUntil=Long.MIN_VALUE;

    private boolean piloted() {
        return level != null && !level.isClientSide && level.getGameTime() <= pilotUntil;
    }

    public void seatDrive(double fraction, int phase) {
        pilotPhase = phase;
        spinUntil = level.getGameTime() + phase;
        pilotUntil = level.getGameTime() + 2;
        pilotFraction = Mth.clamp(fraction, 0.0, 1.0);
    }

    public void releaseSeatDrive() {
        pilotUntil = Long.MIN_VALUE;
        pilotFraction = 0;
    }

    // Capacity is needed while detecting the airframe, before the first pilot tick.
    public float seatSpin() {
        return (float) RotorLaw.spin(0, true, false, false, integrity);
    }

    public double seatCapacity() {
        return seatSpin() * integrity * maxThrustNewtons();
    }
    private double horizontalTilt;
    private double verticalTilt;
    private float bladeAngle;
    private Object cachedShip;
    private Object forceApplier;
    private boolean forceAttached;
    private int shipRefresh;
    private int syncCooldown;
    /** RS-1 服务端：按世界坐标给附近玩家下发转速比。 */
    private final RotorSpinSync spinSync = new RotorSpinSync();
    /** RS-1 客户端：服务端下发的转速比；小于 0 = 没收到，用本地转速。 */
    private float syncedSpin = -1f;
    /** RS-1 客户端：渲染时按游戏时间积分的桨叶角，不靠客户端方块实体 tick。 */
    private float clientAngle;
    private double clientAngleTime = -1.0;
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
        return RotorLaw.ratedThrust(JET_REF_THRUST * THRUST_VS_JET * kind.liftMult, kind.isTail());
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
        return spinRatio() * FULL_RPM;
    }

    public float spinRatio() {
        if (syncedSpin >= 0f && level != null && level.isClientSide) {
            return syncedSpin;
        }
        if (piloted()) return seatSpin() * (float) PropellerEngine.speed(pilotPhase);
        if (wingmanSpin > 0.001f) {
            return Mth.clamp(wingmanSpin, 0f, 1.25f);
        }
        float driven = (float) kineticFactor();
        // On dismount only the visual spin coasts. The original ports own thrust immediately.
        if (driven == 0 && level != null && spinUntil > level.getGameTime())
            return seatSpin() * (float) PropellerEngine.speed((int) (spinUntil - level.getGameTime()));
        return driven;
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
        if (piloted()) return seatSpin() * PropellerEngine.speed(pilotPhase);
        double shaft = isOverStressed() ? 0 : Math.abs(getSpeed()) / (double) FULL_RPM;
        return RotorLaw.spin(shaft, false, Math.abs(commandedThrust) > 0, wingmanSpin > .001f, integrity);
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
        if (level == null || !level.isClientSide) {
            return bladeAngle + spinRatio() * BLADE_RAD_PER_TICK * partialTick;
        }
        double now = level.getGameTime() + partialTick;
        double dt = clientAngleTime < 0.0 ? 0.0 : now - clientAngleTime;
        if (dt < 0.0 || dt > 20.0) dt = 0.0;
        clientAngleTime = now;
        clientAngle += (float) (spinRatio() * BLADE_RAD_PER_TICK * (kind.isTail() ? kind.rpmMult : 1f) * dt);
        if (clientAngle > Mth.TWO_PI * 64f) clientAngle %= Mth.TWO_PI;
        return clientAngle;
    }

    /** RS-1 客户端：{@code RotorSpinSyncPacket} 到达。 */
    public void applySyncedSpin(float spin) {
        syncedSpin = Mth.clamp(spin, 0f, 1.25f);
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
        containerData.set(HeliRotorMenu.DATA_RPM, Math.round(getRpm() * 10f));
        containerData.set(HeliRotorMenu.DATA_AUTO, 0);
        containerData.set(HeliRotorMenu.DATA_CONNECTED, cachedShip != null ? 1 : 0);
        containerData.set(HeliRotorMenu.DATA_KIND, kind.ordinal());
        containerData.set(HeliRotorMenu.DATA_H_TILT, (int) Math.round(Math.toDegrees(horizontalTilt) * 10.0));
        containerData.set(HeliRotorMenu.DATA_V_TILT, (int) Math.round(Math.toDegrees(verticalTilt) * 10.0));
        containerData.set(HeliRotorMenu.DATA_KINETIC, Mth.clamp((int) Math.round(spinRatio() * 1000.0), 0, 1500));
        HeliRotorMenu.writeThrust(containerData, (int) Math.round(deliveredThrust), (int) Math.round(max));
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
        tooltip.add(Component.literal(String.format("    转速 %.0f RPM  内置驱动", getRpm())));
        return true;
    }

    private static volatile MethodHandle clientTick;
    private static boolean tickFailureReported;

    private static synchronized MethodHandle resolveClientTick() {
        if (clientTick != null) return clientTick;
        MethodType signature = MethodType.methodType(void.class, HeliRotorBlockEntity.class, Level.class, BlockPos.class);
        try {
            Class<?> hooks = Class.forName("com.yourname.radaraddon.client.HeliRotorClientHooks", true,
                    HeliRotorBlockEntity.class.getClassLoader());
            clientTick = MethodHandles.lookup().findStatic(hooks, "onTick", signature);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            clientTick = MethodHandles.empty(signature);
            RadarAddonMod.LOGGER.warn("[rotor] Client tick hook unavailable", failure);
        }
        return clientTick;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;
        if (level.isClientSide) {
            MethodHandle hook = clientTick;
            if (hook == null) hook = resolveClientTick();
            try {
                hook.invokeExact(this, level, worldPosition);
            } catch (Throwable failure) {
                if (!tickFailureReported) {
                    tickFailureReported = true;
                    RadarAddonMod.LOGGER.warn("[rotor] Client tick hook failed", failure);
                }
            }
            return;
        }
        tickServer();
    }

    private void tickServer() {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;

        if (level.getGameTime() <= pilotUntil) {
            // One bounded disk force at the physics step replaces per-block impulses.
            deliveredThrust = pilotFraction * seatCapacity() * PropellerEngine.speed(pilotPhase);
            if (level instanceof ServerLevel sl) spinSync.tick(sl, worldPosition, spinRatio());
            syncContainerData();
            if (syncCooldown-- <= 0) { syncCooldown = 12; sendData(); }
            return;
        }
        int analog = analogCommand();
        if (analog > 0) {
            commandedThrust = (analog / 15.0) * maxThrustNewtons();
        }

        double k = kineticFactor() * Math.max(0.0, integrity);
        deliveredThrust = commandedThrust * k;
        if (level instanceof ServerLevel sl) {
            spinSync.tick(sl, worldPosition, spinRatio());
        }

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

    @Override
    protected void write(CompoundTag tag, boolean clientPacket) {
        super.write(tag, clientPacket);
        tag.putDouble("CmdThrust", clientPacket && level != null && level.getGameTime() <= pilotUntil ? pilotFraction * maxThrustNewtons() : commandedThrust);
        // Late tracking can miss the one-off spin packet before the client has this BE.
        if (clientPacket) tag.putFloat("RotorSpin", spinRatio());
        tag.putDouble("HTilt", horizontalTilt);
        tag.putDouble("VTilt", verticalTilt);
        tag.putFloat("Integrity", integrity);
        tag.putDouble("Delivered", deliveredThrust);
        tag.putFloat("WmSpin", wingmanSpin);
    }

    @Override
    protected void read(CompoundTag tag, boolean clientPacket) {
        super.read(tag, clientPacket);
        if (clientPacket && tag.contains("RotorSpin")) applySyncedSpin(tag.getFloat("RotorSpin"));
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
