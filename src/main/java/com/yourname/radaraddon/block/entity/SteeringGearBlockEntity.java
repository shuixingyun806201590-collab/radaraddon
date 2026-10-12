package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.SteeringGearBlock;
import com.yourname.radaraddon.ship.AirshipForceBus;
import com.yourname.radaraddon.ship.BridgeBusMirror;
import com.yourname.radaraddon.ship.ShipBridgeControls;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * 舵机：舵角驱动 GeckoLib 骨骼 {@code wheel}（渲染器里平滑旋转）。
 */
public class SteeringGearBlockEntity extends BlockEntity implements GeoBlockEntity {

    public static final int MAX_STEP = 7;
    /** 满舵时舵轮约 ±105° */
    private static final float MAX_WHEEL_DEG = 105f;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private int angleStep;
    private int linkedHelms;
    private int tick;
    private int clickPulse;
    private long ignoreMirrorUntilMs;

    private float renderAngle;
    private float prevRenderAngle;
    /** 客户端拖轮时跳过回弹插值 */
    private boolean clientDragHold;

    public SteeringGearBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.STEERING_GEAR_ENTITY.get(), pos, state);
        this.renderAngle = targetAngleDeg(0);
        this.prevRenderAngle = renderAngle;
    }

    public int getAngleStep() {
        return angleStep;
    }

    public double pivot() {
        return angleStep / (double) MAX_STEP;
    }

    public void setAngleStep(int step) {
        step = Math.max(-MAX_STEP, Math.min(MAX_STEP, step));
        if (this.angleStep == step) return;
        this.angleStep = step;
        this.clickPulse = 4;
        this.ignoreMirrorUntilMs = System.currentTimeMillis() + 900L;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            if (st.hasProperty(SteeringGearBlock.ANGLE)) {
                level.setBlock(worldPosition, st.setValue(SteeringGearBlock.ANGLE, step + MAX_STEP), 3);
            }
            pushToHelms();
            sync();
        }
    }

    /** 总线镜像舵角（不回写舵，避免踩航向保持）。 */
    public void mirrorAngleStep(int step) {
        step = Math.max(-MAX_STEP, Math.min(MAX_STEP, step));
        if (this.angleStep == step) return;
        if (System.currentTimeMillis() < ignoreMirrorUntilMs) return;
        this.angleStep = step;
        this.clickPulse = 2;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            if (st.hasProperty(SteeringGearBlock.ANGLE)) {
                level.setBlock(worldPosition, st.setValue(SteeringGearBlock.ANGLE, step + MAX_STEP), 3);
            }
            sync();
        }
    }

    /** 客户端拖动预览角。 */
    public void previewAngle(float deg) {
        if (level == null || !level.isClientSide) return;
        this.clientDragHold = true;
        this.prevRenderAngle = this.renderAngle;
        this.renderAngle = deg;
    }

    public void endClientDrag() {
        this.clientDragHold = false;
    }

    public void nudge(int delta) {
        setAngleStep(angleStep + delta);
    }

    public int linkedHelms() {
        return linkedHelms;
    }

    public static float targetAngleDeg(int angleStep) {
        return (angleStep / (float) MAX_STEP) * MAX_WHEEL_DEG;
    }

    public float wheelAngleRad(float partialTick) {
        return Mth.DEG_TO_RAD * Mth.lerp(partialTick, prevRenderAngle, renderAngle);
    }

    private void pushToHelms() {
        if (!(level instanceof ServerLevel sl)) return;
        try {
            Object ship = VsPhysics.shipAt(sl, worldPosition);
            long shipId = ship == null ? 0L : VS2ReflectionHelper.getShipId(ship);
            // 舵机 UI「右舵」= +angleStep；TAOV pivot 符号相反，取反后左右对齐
            double p = -pivot();
            if (Math.abs(p) > 0.02) {
                if (shipId > 0L) {
                    AirshipForceBus.clearHeadingHold(shipId);
                }
                linkedHelms = ShipBridgeControls.applyPivot(sl, worldPosition, p);
            } else if (shipId <= 0L || !AirshipForceBus.hasHeadingHold(shipId)) {
                linkedHelms = ShipBridgeControls.applyPivot(sl, worldPosition, 0);
            } else {
                linkedHelms = Math.max(1, linkedHelms);
            }
        } catch (Throwable t) {
            linkedHelms = 0;
            RadarAddonMod.LOGGER.warn("[SteeringGear] pushToHelms failed: {}", t.toString());
        }
        setChanged();
        sync();
    }

    public void notifyPlayer(ServerPlayer player) {
        String link = linkedHelms > 0
                ? ("§a已写入总线/舵 ×" + linkedHelms)
                : "§e未连舰（需 VS 船体；可选 TAOV player_helm）";
        String side = angleStep == 0 ? "正舵"
                : (angleStep > 0 ? "右舵 " + angleStep : "左舵 " + (-angleStep));
        player.displayClientMessage(Component.literal(
                "§6舵机 §f" + side
                        + " §7(" + String.format("%+.0f%%", pivot() * 100)
                        + ")  " + link), true);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, SteeringGearBlockEntity be) {
        if (state.hasProperty(SteeringGearBlock.ANGLE)) {
            int fromState = state.getValue(SteeringGearBlock.ANGLE) - MAX_STEP;
            if (fromState != be.angleStep) {
                be.angleStep = fromState;
                be.clickPulse = 4;
            }
        }

        if (level.isClientSide) {
            be.prevRenderAngle = be.renderAngle;
            if (!be.clientDragHold) {
                float target = targetAngleDeg(be.angleStep);
                be.renderAngle = Mth.lerp(0.32f, be.renderAngle, target);
                if (Math.abs(be.renderAngle - target) < 0.2f) be.renderAngle = target;
            }
            if (be.clickPulse > 0) be.clickPulse--;
            return;
        }

        be.tick++;
        if (be.clickPulse > 0) be.clickPulse--;
        if (be.tick % 4 == 0) {
            long shipId = BridgeBusMirror.shipIdAt(level, pos);
            if (shipId > 0L) {
                float piv = BridgeBusMirror.peekCmd(shipId)[1];
                be.mirrorAngleStep(BridgeBusMirror.stepForPivot(piv, MAX_STEP));
            }
        }
        if (be.tick % 5 == 0) {
            long shipId = BridgeBusMirror.shipIdAt(level, pos);
            // 航向保持期间由驾驶台写舵；舵机只镜像外观，避免清掉保持
            if (shipId <= 0L || !AirshipForceBus.hasHeadingHold(shipId)
                    || System.currentTimeMillis() < be.ignoreMirrorUntilMs) {
                be.pushToHelms();
            } else {
                be.linkedHelms = Math.max(1, be.linkedHelms);
            }
        }
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            level.sendBlockUpdated(worldPosition, st, st, 3);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putInt("angle", angleStep);
        tag.putInt("Linked", linkedHelms);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("angle")) {
            angleStep = Math.max(-MAX_STEP, Math.min(MAX_STEP, tag.getInt("angle")));
            renderAngle = targetAngleDeg(angleStep);
            prevRenderAngle = renderAngle;
        }
        if (tag.contains("Linked")) {
            linkedHelms = Math.max(0, tag.getInt("Linked"));
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putInt("angle", angleStep);
        tag.putInt("Linked", linkedHelms);
        return tag;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 2, state -> {
            if (clickPulse > 0) {
                return state.setAndContinue(RawAnimation.begin().thenPlay("click").thenLoop("idle"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("idle"));
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
