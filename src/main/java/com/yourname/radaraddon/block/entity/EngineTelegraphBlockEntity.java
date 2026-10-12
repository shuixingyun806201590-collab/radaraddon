package com.yourname.radaraddon.block.entity;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.EngineTelegraphBlock;
import com.yourname.radaraddon.ship.BridgeBusMirror;
import com.yourname.radaraddon.ship.EngineOrder;
import com.yourname.radaraddon.ship.ShipBridgeControls;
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
 * 车钟：档位驱动 GeckoLib 骨骼 {@code handle}/{@code pointer}（渲染器里平滑旋转）。
 */
public class EngineTelegraphBlockEntity extends BlockEntity implements GeoBlockEntity {

    /** 全速前进 → 停车 → 全速后退：手柄约 +60°…0…−60° */
    private static final float DEG_PER_STEP = 20f;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private EngineOrder order = EngineOrder.STOP;
    private int linkedHelms;
    private int tick;
    private int clickPulse;
    /** 手动操作后短时不从总线回写档位，避免和拖动手柄打架 */
    private long ignoreMirrorUntilMs;

    /** 客户端平滑角（度，绕 Z） */
    private float renderAngle;
    private float prevRenderAngle;
    /** 客户端：正在被拖动手柄时跳过自动回弹插值 */
    private boolean clientDragHold;

    public EngineTelegraphBlockEntity(BlockPos pos, BlockState state) {
        super(RadarAddonMod.ENGINE_TELEGRAPH_ENTITY.get(), pos, state);
        this.renderAngle = targetAngleDeg(order);
        this.prevRenderAngle = renderAngle;
    }

    public EngineOrder getOrder() {
        return order;
    }

    public void setOrder(EngineOrder o) {
        if (o == null) o = EngineOrder.STOP;
        if (this.order == o) return;
        this.order = o;
        this.clickPulse = 4;
        this.ignoreMirrorUntilMs = System.currentTimeMillis() + 900L;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            if (st.hasProperty(EngineTelegraphBlock.ORDER)) {
                level.setBlock(worldPosition, st.setValue(EngineTelegraphBlock.ORDER, o.ordinal()), 3);
            }
            pushToHelms();
            sync();
        }
    }

    /** 仅同步外观档位（来自驾驶台总线），不回写推力。 */
    public void mirrorOrder(EngineOrder o) {
        if (o == null) o = EngineOrder.STOP;
        if (this.order == o) return;
        if (System.currentTimeMillis() < ignoreMirrorUntilMs) return;
        this.order = o;
        this.clickPulse = 2;
        setChanged();
        if (level != null && !level.isClientSide) {
            BlockState st = getBlockState();
            if (st.hasProperty(EngineTelegraphBlock.ORDER)) {
                level.setBlock(worldPosition, st.setValue(EngineTelegraphBlock.ORDER, o.ordinal()), 3);
            }
            sync();
        }
    }

    /** 客户端拖动时让手柄跟鼠标，不完全吸附档位角。 */
    public void previewAngle(float deg) {
        if (level == null || !level.isClientSide) return;
        this.clientDragHold = true;
        this.prevRenderAngle = this.renderAngle;
        this.renderAngle = deg;
    }

    public void endClientDrag() {
        this.clientDragHold = false;
    }

    public void cycle(boolean reverse) {
        setOrder(reverse ? order.prev() : order.next());
    }

    public int linkedHelms() {
        return linkedHelms;
    }

    /** 目标手柄角（度）。FULL_AHEAD=+60，STOP=0，FULL_ASTERN=−60 */
    public static float targetAngleDeg(EngineOrder order) {
        return (EngineOrder.STOP.ordinal() - order.ordinal()) * DEG_PER_STEP;
    }

    public float handleAngleRad(float partialTick) {
        return Mth.DEG_TO_RAD * Mth.lerp(partialTick, prevRenderAngle, renderAngle);
    }

    public boolean consumeClickPulse() {
        return clickPulse > 0;
    }

    private void pushToHelms() {
        if (!(level instanceof ServerLevel sl)) return;
        try {
            linkedHelms = ShipBridgeControls.applyThrust(sl, worldPosition, order.thrust());
        } catch (Throwable t) {
            linkedHelms = 0;
            RadarAddonMod.LOGGER.warn("[EngineTelegraph] pushToHelms failed: {}", t.toString());
        }
        setChanged();
        sync();
    }

    public void notifyPlayer(ServerPlayer player) {
        String link = linkedHelms > 0
                ? ("§a已写入总线/舵 ×" + linkedHelms)
                : "§e未连舰（需 VS 船体；可选 TAOV player_helm）";
        player.displayClientMessage(Component.literal(
                "§6车钟 §f" + order.labelZh()
                        + " §7(" + String.format("%+.0f%%", order.thrust() * 100)
                        + ")  " + link), true);
    }

    public static void tick(Level level, BlockPos pos, BlockState state, EngineTelegraphBlockEntity be) {
        if (state.hasProperty(EngineTelegraphBlock.ORDER)) {
            EngineOrder fromState = EngineOrder.byIndex(state.getValue(EngineTelegraphBlock.ORDER));
            if (fromState != be.order) {
                be.order = fromState;
                be.clickPulse = 4;
            }
        }

        if (level.isClientSide) {
            be.prevRenderAngle = be.renderAngle;
            if (!be.clientDragHold) {
                float target = targetAngleDeg(be.order);
                be.renderAngle = Mth.lerp(0.28f, be.renderAngle, target);
                if (Math.abs(be.renderAngle - target) < 0.15f) be.renderAngle = target;
            }
            if (be.clickPulse > 0) be.clickPulse--;
            return;
        }

        be.tick++;
        if (be.clickPulse > 0) be.clickPulse--;
        // 驾驶台滑条 → 车钟档位镜像
        if (be.tick % 4 == 0) {
            long shipId = BridgeBusMirror.shipIdAt(level, pos);
            if (shipId > 0L) {
                float thrust = BridgeBusMirror.peekCmd(shipId)[0];
                be.mirrorOrder(BridgeBusMirror.orderForThrust(thrust));
            }
        }
        if (be.tick % 5 == 0) {
            be.pushToHelms();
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
        tag.putInt("order", order.ordinal());
        tag.putInt("Linked", linkedHelms);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("order")) {
            order = EngineOrder.byIndex(tag.getInt("order"));
            renderAngle = targetAngleDeg(order);
            prevRenderAngle = renderAngle;
        }
        if (tag.contains("Linked")) {
            linkedHelms = Math.max(0, tag.getInt("Linked"));
        }
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        tag.putInt("order", order.ordinal());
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
