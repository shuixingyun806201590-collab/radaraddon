package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SubmersibleControllerBlock;
import com.yourname.radaraddon.compat.BeyondOxygenCompat;
import com.yourname.radaraddon.menu.SubmersibleControllerMenu;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SubmarineSyncPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VSCompat;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 潜艇深度控制器。
 * <p>
 * 控力：按剩余距离定期望速度；偏慢就加力、偏快就减力；
 * 加速度已经很大时慢加，加速度不足时快加。
 */
public class SubmersibleControllerBlockEntity extends BlockEntity implements MenuProvider {

    public static final int PHASE_IDLE = 0;
    public static final int PHASE_RAMP = 1;
    public static final int PHASE_CRUISE = 2;
    public static final int PHASE_BRAKE = 3;
    public static final int PHASE_HOLD = 4;

    private static final double MIN_ALT = -64.0;
    /** 潜水器：最高只到海平面 +5，禁止飞到 Y100 */
    private static final double SURFACE_Y = 63.0;
    private static final double MAX_ALT = SURFACE_Y + 5.0;

    /** 到位死区（格）——进入 HOLD */
    private static final double ARRIVE_ERR = 1.1;
    /** HOLD 锁定死区：误差+速度都小于此则钉死偏置，不再微抖 */
    private static final double HOLD_LOCK_ERR = 0.22;
    private static final double HOLD_LOCK_VEL = 0.045;
    /** 速度匹配死区（格/秒） */
    private static final double SPEED_DEAD = 0.12;
    /** 远距最大期望速度 */
    private static final double V_MAX = 4.5;

    private static final int CONTROL_INTERVAL = 4;
    private static final int MASS_UPDATE_INTERVAL = 40;
    private static final int SHIP_REFRESH_INTERVAL = 40;
    private static final double DT = CONTROL_INTERVAL / 20.0;

    private double targetAltitude = 60.0;
    private double currentAltitude = 60.0;
    private boolean enabled = true;
    private boolean connected = false;
    private boolean beyondOxygenSealedHint = false;
    private boolean forceReady = false;

    private Object forceApplier = null;
    private boolean forceApplierAttached = false;

    public boolean wasTopPowered = false;
    public boolean wasBottomPowered = false;

    private transient Object cachedShip = null;
    /** VS 真实质量：只用于 PD 增益，避免体积放大后震荡 */
    private transient double cachedMass = 100000.0;
    /** 力预算质量：体积代理抬高上限，专供 maxForce */
    private transient double cachedBudgetMass = 100000.0;
    private transient int controlTick = 0;
    private transient int syncTick = 0;
    private transient int massTick = 0;
    private transient int shipRefreshTick = 0;

    /** 当前指令力（+上 / -下） */
    private double commandForce = 0.0;
    private double lastForce = 0.0;
    private double lastVelY = 0.0;
    /** HOLD 自适应浮力偏置（缓慢积分，对抗恒定浮力） */
    private double holdBias = 0.0;
    private int phase = PHASE_IDLE;

    private final SimpleContainerData containerData = new SimpleContainerData(SubmersibleControllerMenu.DATA_COUNT);

    public SubmersibleControllerBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.SUBMERSIBLE_CONTROLLER_ENTITY.get(), pos, state);
        syncContainerData();
    }

    private void syncContainerData() {
        containerData.set(SubmersibleControllerMenu.DATA_TARGET, (int) Math.round(targetAltitude * 10));
        containerData.set(SubmersibleControllerMenu.DATA_CURRENT, (int) Math.round(currentAltitude * 10));
        containerData.set(SubmersibleControllerMenu.DATA_CONNECTED, connected ? 1 : 0);
        containerData.set(SubmersibleControllerMenu.DATA_AUTO, enabled ? 1 : 0);
        containerData.set(SubmersibleControllerMenu.DATA_FORCE, (int) Math.round(lastForce / 1000.0));
        containerData.set(SubmersibleControllerMenu.DATA_BO, beyondOxygenSealedHint ? 1 : 0);
        containerData.set(SubmersibleControllerMenu.DATA_READY, forceReady ? 1 : 0);
        containerData.set(SubmersibleControllerMenu.DATA_PHASE, phase);
    }

    public ContainerData getContainerData() {
        return containerData;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.radaraddon.submersible_controller");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory inventory, Player player) {
        return new SubmersibleControllerMenu(containerId, this.worldPosition, this.containerData);
    }

    public void adjustTargetAltitude(int delta) {
        setTargetAltitude(this.targetAltitude + delta);
    }

    public void setTargetAltitude(double y) {
        double next = Math.min(Math.max(y, MIN_ALT), MAX_ALT);
        if (Math.abs(next - this.targetAltitude) > 0.05) {
            // 换目标：强制重新爬坡，避免短距目标一上来就被 BRAKE 收力
            this.phase = PHASE_RAMP;
        }
        this.targetAltitude = next;
        syncContainerData();
        setChanged();
    }

    public void setTargetSurface() {
        setTargetAltitude(SURFACE_Y);
    }

    public void setTargetDive(int depthBelowSurface) {
        setTargetAltitude(SURFACE_Y - Math.max(1, depthBelowSurface));
    }

    public void toggleAuto() {
        setEnabled(!enabled);
    }

    public void handleSync(SubmarineSyncPacket packet) {
        this.targetAltitude = packet.targetAlt;
        this.currentAltitude = packet.currentAlt;
        this.connected = packet.connected;
        this.enabled = packet.enabled;
        this.forceReady = packet.forceReady;
        this.lastForce = packet.lastForce;
        this.beyondOxygenSealedHint = packet.boHint;
        syncContainerData();
    }

    public double getTargetAltitude() { return targetAltitude; }
    public double getCurrentAltitude() { return currentAltitude; }
    public boolean isEnabled() { return enabled; }
    public boolean isConnected() { return connected; }
    public boolean isBeyondOxygenSealedHint() { return beyondOxygenSealedHint; }
    public boolean isForceReady() { return forceReady; }
    public double getLastForce() { return lastForce; }
    public int getPhase() { return phase; }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) {
            commandForce = 0.0;
            lastForce = 0.0;
            holdBias = 0.0;
            phase = PHASE_IDLE;
            if (this.forceApplier != null) {
                VsPhysics.applyForce(null, this.forceApplier, new net.minecraft.world.phys.Vec3(0, 0, 0));
            }
        }
        syncContainerData();
        setChanged();
        updateActiveState();
    }

    private void updateActiveState() {
        if (level == null || level.isClientSide) return;
        BlockState state = getBlockState();
        boolean want = enabled && connected && forceReady;
        if (state.hasProperty(SubmersibleControllerBlock.ACTIVE)
                && state.getValue(SubmersibleControllerBlock.ACTIVE) != want) {
            level.setBlock(worldPosition, state.setValue(SubmersibleControllerBlock.ACTIVE, want), 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putDouble("TargetAltitude", targetAltitude);
        tag.putDouble("CurrentAltitude", currentAltitude);
        tag.putBoolean("Enabled", enabled);
        tag.putBoolean("Connected", connected);
        tag.putDouble("CommandForce", commandForce);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        targetAltitude = tag.contains("TargetAltitude") ? tag.getDouble("TargetAltitude") : 60.0;
        targetAltitude = clamp(targetAltitude, MIN_ALT, MAX_ALT);
        currentAltitude = tag.contains("CurrentAltitude") ? tag.getDouble("CurrentAltitude") : targetAltitude;
        enabled = !tag.contains("Enabled") || tag.getBoolean("Enabled");
        if (tag.contains("Connected")) connected = tag.getBoolean("Connected");
        commandForce = tag.contains("CommandForce") ? tag.getDouble("CommandForce") : 0.0;
        forceApplier = null;
        forceApplierAttached = false;
        forceReady = false;
        lastForce = commandForce;
        lastVelY = 0.0;
        holdBias = commandForce; // 从上次力起步，减少重载后猛冲
        phase = PHASE_IDLE;
        cachedShip = null;
        syncContainerData();
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SubmersibleControllerBlockEntity be) {
        if (level.isClientSide) return;

        be.shipRefreshTick++;
        if (be.cachedShip == null || be.shipRefreshTick >= SHIP_REFRESH_INTERVAL) {
            be.shipRefreshTick = 0;
            Object found = VsPhysics.shipAt(level, pos);
            if (found != be.cachedShip) {
                be.cachedShip = found;
                be.forceApplier = null;
                be.forceApplierAttached = false;
                be.forceReady = false;
                be.holdBias = 0.0;
            }
        }

        Object ship = be.cachedShip;
        be.connected = ship != null;

        if (ship == null) {
            be.currentAltitude = pos.getY();
            be.forceApplierAttached = false;
            be.forceApplier = null;
            be.forceReady = false;
            be.commandForce = 0.0;
            be.lastForce = 0.0;
            be.phase = PHASE_IDLE;
            be.beyondOxygenSealedHint = false;
            be.syncContainerData();
            be.updateActiveState();
            be.setChanged();
            return;
        }

        double shipY = VSCompat.getShipCenterY(ship);
        be.currentAltitude = shipY;

        if (level instanceof ServerLevel server && BeyondOxygenCompat.isLoaded()) {
            be.beyondOxygenSealedHint = BeyondOxygenCompat.isBlockBreathable(server, pos);
        } else {
            be.beyondOxygenSealedHint = false;
        }

        if (!be.forceApplierAttached) {
            be.forceApplier = VsPhysics.attachApplier(ship);
            be.forceApplierAttached = be.forceApplier != null;
        }
        be.forceReady = be.connected;

        be.controlTick++;
        boolean shouldCalculate = be.controlTick >= CONTROL_INTERVAL;

        if (be.enabled) {
            if (shouldCalculate) {
                be.controlTick = 0;
                be.massTick++;
                if (be.massTick >= MASS_UPDATE_INTERVAL / CONTROL_INTERVAL) {
                    be.massTick = 0;
                    be.cachedMass = Math.max(5_000.0, VsPhysics.mass(ship));
                    be.cachedBudgetMass = be.forceBudgetMass(ship, be.cachedMass);
                }
                be.updateDepthForce(ship);
            }
            if (Math.abs(be.lastForce) > 1.0) {
                VsPhysics.applyForce(ship, be.forceApplier, new net.minecraft.world.phys.Vec3(0, be.lastForce, 0));
            }
        } else {
            be.commandForce = 0.0;
            be.lastForce = 0.0;
            be.phase = PHASE_IDLE;
            be.controlTick = 0;
        }

        be.syncTick++;
        if (be.syncTick >= 10) {
            be.syncTick = 0;
            SubmarineSyncPacket packet = new SubmarineSyncPacket(
                    pos, be.targetAltitude, be.currentAltitude, be.connected,
                    be.enabled, be.forceReady, be.lastForce, be.beyondOxygenSealedHint);
            RadarAddonNetwork.sendToNearbyPlayers((ServerLevel) level, pos, packet);
        }

        be.syncContainerData();
        be.updateActiveState();
        setChanged(level, pos, state);
    }

    /**
     * 距离 → 期望速度；测速纠偏；按加速度调节加力快慢。
     */
    private void updateDepthForce(Object ship) {
        double mass = Math.max(5_000.0, cachedMass);
        double budget = Math.max(mass, cachedBudgetMass);
        double velY = VSCompat.getShipVelocityY(ship);
        double accelY = (velY - lastVelY) / DT;
        lastVelY = velY;

        double err = targetAltitude - currentAltitude;
        double absErr = Math.abs(err);
        double maxForce = maxForceForMass(budget);

        int dir = err > 0.12 ? 1 : (err < -0.12 ? -1 : 0);

        // —— 到位 HOLD：强阻尼刹惯性 + 积分学浮力偏置 ——
        // 旧逻辑 trim 太弱/偏置学太慢 → 在 ±1000 力附近晃很久才稳
        if (dir == 0 || absErr < ARRIVE_ERR) {
            phase = PHASE_HOLD;

            boolean locked = Math.abs(velY) < HOLD_LOCK_VEL && absErr < HOLD_LOCK_ERR;
            if (locked) {
                // 已钉住：只极慢修偏置，输出钉死，避免噪声来回打
                holdBias = holdBias * 0.995 + commandForce * 0.005;
                commandForce = holdBias;
                lastForce = lastForce * 0.85 + holdBias * 0.15;
            } else {
                // PD：P 纠高度，D 吃惯性（过阻尼，宁可慢贴也不过冲晃）
                double kp = mass * 2.2;   // N / 格
                double kd = mass * 14.0;  // N / (格/秒) —— 专门刹惯性
                double pd = kp * err - kd * velY;

                // 积分：把净浮力/重力差收敛进 holdBias（有速度时慢学，近停时快学）
                double ki = mass * (Math.abs(velY) < 0.15 ? 2.4 : 0.9);
                holdBias += ki * err * DT;
                // 近零速时把当前总力里「非阻尼」部分吸进偏置，加速收敛
                if (Math.abs(velY) < 0.20) {
                    double eqGuess = holdBias + kp * err; // 去掉 D 后的准静态力
                    holdBias = holdBias * 0.90 + eqGuess * 0.10;
                }

                commandForce = holdBias + pd;
                commandForce = clamp(commandForce, -maxForce, maxForce);
                holdBias = clamp(holdBias, -maxForce * 0.75, maxForce * 0.75);
                // 阻尼要跟手：低通别太狠
                lastForce = lastForce * 0.30 + commandForce * 0.70;
            }
            commandForce = clamp(commandForce, -maxForce, maxForce);
            holdBias = clamp(holdBias, -maxForce * 0.75, maxForce * 0.75);
            return;
        }

        // —— 期望速度：越近越慢，越远越快 ——
        double vDes = desiredSpeedForDistance(absErr);
        double speedToward = velY * dir;   // >0 朝目标
        double accelToward = accelY * dir; // >0 朝目标加速
        double speedErr = vDes - speedToward; // >0 太慢，<0 太快

        double step;
        if (speedErr > SPEED_DEAD) {
            // 太慢 → 加力；加速度已经很大则慢加，不足则快加
            if (accelToward > 1.8) {
                step = mass * 0.7;          // 加速度过猛：慢慢加
                phase = PHASE_CRUISE;
            } else if (accelToward > 0.5) {
                step = mass * 1.8;
                phase = PHASE_RAMP;
            } else if (accelToward > -0.2) {
                step = mass * 3.2;          // 加速度不够：快点加
                phase = PHASE_RAMP;
            } else {
                // 在减速/被顶回去：更快加压（大船用 budget）
                step = Math.min(budget, mass * 5.0) * 1.4;
                phase = PHASE_RAMP;
            }
            double urgency = clamp(0.35 + speedErr / Math.max(vDes, 0.4), 0.35, 2.2);
            step *= urgency;
            commandForce += dir * step;
        } else if (speedErr < -SPEED_DEAD) {
            // 太快 → 减力；近目标时更狠刹（吃惯性）
            phase = PHASE_BRAKE;
            if (accelToward > 0.8) {
                step = mass * 4.5;
            } else if (accelToward > 0.0) {
                step = mass * 3.0;
            } else if (accelToward > -1.0) {
                step = mass * 1.8;
            } else {
                step = mass * 0.9;
            }
            double proximity = absErr < 4.0 ? 1.35 : 1.0;
            double urgency = clamp(0.45 + (-speedErr) / Math.max(vDes, 0.4), 0.45, 2.8) * proximity;
            step *= urgency;
            commandForce -= dir * step;
            // 近距额外按速度反向刹
            if (absErr < 3.5) {
                commandForce -= velY * mass * 2.5;
            }
        } else {
            // 速度合适：微调保持
            phase = PHASE_CRUISE;
            commandForce += dir * mass * 0.2 * Math.signum(speedErr);
            holdBias = holdBias * 0.985 + commandForce * 0.015;
        }

        commandForce = clamp(commandForce, -maxForce, maxForce);
        holdBias = clamp(holdBias, -maxForce * 0.7, maxForce * 0.7);
        lastForce = lastForce * 0.55 + commandForce * 0.45;
    }

    /** 剩余距离 → 期望速率（格/秒）：近处更慢，给惯性留刹车距离 */
    private static double desiredSpeedForDistance(double absErr) {
        if (absErr < 1.2) return 0.06 + absErr * 0.06;
        if (absErr < 3.0) return 0.14 + (absErr - 1.2) * 0.18;
        if (absErr < 8.0) return 0.46 + (absErr - 3.0) * 0.22;
        if (absErr < 25.0) return 1.56 + (absErr - 8.0) * 0.12;
        return V_MAX;
    }

    /**
     * 力预算质量：体积代理抬高上限，供 maxForce。
     */
    private double forceBudgetMass(Object ship, double physicsMass) {
        double mass = physicsMass;
        try {
            var aabb = VS2ReflectionHelper.getShipAABB(ship);
            if (aabb != null) {
                double vol = Math.max(1.0, aabb.getXsize() * aabb.getYsize() * aabb.getZsize());
                mass = Math.max(mass, vol * 180.0);
            }
        } catch (Throwable ignored) {}
        return mass;
    }

    private static double maxForceForMass(double budgetMass) {
        return Math.max(25_000_000.0, budgetMass * 90.0);
    }

    private static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        saveAdditional(tag);
        return tag;
    }
}
