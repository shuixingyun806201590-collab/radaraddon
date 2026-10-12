package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.block.EngineTelegraphBlock;
import com.yourname.radaraddon.block.SteeringGearBlock;
import com.yourname.radaraddon.block.entity.EngineTelegraphBlockEntity;
import com.yourname.radaraddon.block.entity.SteeringGearBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetEngineTelegraphOrderPacket;
import com.yourname.radaraddon.network.SetSteeringGearAnglePacket;
import com.yourname.radaraddon.ship.EngineOrder;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 对着车钟把手 / 舵轮按住右键推拉，或准星对准时滚轮换挡/打舵（不开 GUI）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class BridgeControlDragClient {

    private enum Mode { TELEGRAPH, STEERING }

    private static final float TELE_MAX_DEG = 60f;
    private static final float WHEEL_MAX_DEG = 105f;

    private static final double TELE_MX = 0, TELE_MY = 16.0, TELE_MZ = -2.05;
    private static final double WHEEL_MX = 0, WHEEL_MY = 15.8, WHEEL_MZ = -5.0;
    private static final double TELE_DIAL_R = 1.35;
    private static final double WHEEL_DIAL_R = 3.5;
    private static final double WHEEL_HALF_DEPTH = 1.2;
    /** 舵机抓取球半径（世界格）：略大于轮盘，略小于整段描边 */
    private static final double STEER_GRAB_SPHERE = 1.85;

    private static final double TELE_GRAB_MIN = 0.35, TELE_GRAB_MAX = 12.0, TELE_GRAB_RAD = 0.75;

    /** 视角→舵角 */
    private static final float YAW_TO_WHEEL = 1.8f;
    private static final float PITCH_TO_WHEEL = 1.15f;

    private static boolean dragging;
    private static Mode mode;
    private static BlockPos target;
    private static Direction facing = Direction.NORTH;
    /** 逻辑角（已限幅） */
    private static float dragAngleDeg;
    /** 显示用平滑角，减轻抖动 */
    private static float smoothAngleDeg;
    private static int lastSent = Integer.MIN_VALUE;
    /** 上一帧准星在盘面上的角；用于逐帧累加，避免跨 ±180° 整圈跳变 */
    private static float lastLookDeg;
    private static boolean hasLastLook;
    /** 舵机拖动：上一帧玩家视角（点中大方块后扭头即可打舵） */
    private static float lastCamYaw;
    private static float lastCamPitch;
    private static boolean hasCamRef;
    /** 单帧允许的最大转角（度），超过视为射线闪烁丢弃 */
    private static final float MAX_FRAME_DELTA = 45f;
    private static final float SMOOTH = 0.42f;

    private BridgeControlDragClient() {}

    @SubscribeEvent
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) return;
        if (event.getHand() != InteractionHand.MAIN_HAND) return;

        BlockState state = event.getLevel().getBlockState(event.getPos());
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        if (state.getBlock() instanceof EngineTelegraphBlock) {
            if (tryStartTelegraphAt(mc, event.getPos().immutable(), state)) {
                quietCancel(event);
            } else {
                mc.player.displayClientMessage(Component.literal("§8瞄准红色把手或连杆后按住右键推拉"), true);
                quietCancel(event);
            }
            return;
        }
        if (state.getBlock() instanceof SteeringGearBlock) {
            tryStartSteeringAt(mc, event.getPos().immutable(), state);
            quietCancel(event);
        }
    }

    /**
     * 准星对着把手/轮子但点不中方块时，仍允许开拖。
     * 舵机：只要准星穿过抓取球就开拖（比描边命中更宽）。
     */
    @SubscribeEvent
    public static void onMouseButton(InputEvent.MouseButton.Pre event) {
        if (event.getAction() != GLFW.GLFW_PRESS) return;
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_RIGHT) return;
        if (dragging) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;

        // 优先：准星抓取球内的舵机（描边外圈/邻格也能抓）
        BlockPos steer = findSteeringByGrabSphere(mc);
        if (steer != null) {
            BlockState st = mc.level.getBlockState(steer);
            if (st.getBlock() instanceof SteeringGearBlock && tryStartSteeringAt(mc, steer, st)) {
                event.setCanceled(true);
                return;
            }
        }

        BlockPos pos = findBridgeUnderCrosshair(mc);
        if (pos == null) return;
        BlockState state = mc.level.getBlockState(pos);
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr
                && bhr.getBlockPos().equals(pos)) {
            return;
        }
        boolean ok = false;
        if (state.getBlock() instanceof EngineTelegraphBlock) {
            ok = tryStartTelegraphAt(mc, pos, state);
        } else if (state.getBlock() instanceof SteeringGearBlock) {
            ok = tryStartSteeringAt(mc, pos, state);
        }
        if (ok) event.setCanceled(true);
    }

    /** 准星对着车钟/舵机时，滚轮逐档调节（并拦截热键栏滚动）。 */
    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        if (event.isCanceled()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        double delta = event.getScrollDelta();
        if (delta == 0) return;

        BlockPos pos = resolveBridgeScrollTarget(mc);
        if (pos == null) return;
        if (!NetworkGuards.isPlayerNear(mc.player, mc.level, pos, 8.0)) return;

        BlockState state = mc.level.getBlockState(pos);
        // 上滚：车钟更前进 / 舵机更右舵
        int dir = delta > 0 ? 1 : -1;
        boolean ok = false;
        if (state.getBlock() instanceof EngineTelegraphBlock) {
            ok = scrollTelegraph(mc, pos, -dir);
        } else if (state.getBlock() instanceof SteeringGearBlock) {
            ok = scrollSteering(mc, pos, dir);
        }
        if (ok) event.setCanceled(true);
    }

    @Nullable
    private static BlockPos resolveBridgeScrollTarget(Minecraft mc) {
        if (dragging && target != null) return target;
        if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult bhr) {
            BlockState st = mc.level.getBlockState(bhr.getBlockPos());
            if (st.getBlock() instanceof EngineTelegraphBlock
                    || st.getBlock() instanceof SteeringGearBlock) {
                return bhr.getBlockPos().immutable();
            }
        }
        BlockPos steer = findSteeringByGrabSphere(mc);
        if (steer != null) return steer;
        return findBridgeUnderCrosshairLoose(mc);
    }

    /** 准星射线距舵机抓取锚点足够近即视为对准（盖住大方块+轮盘） */
    @Nullable
    private static BlockPos findSteeringByGrabSphere(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 look = mc.player.getViewVector(1f);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, BlockPos.containing(mc.player.position()));

        for (double t = 0.2; t <= 8.0; t += 0.15) {
            Vec3 wp = eye.add(look.scale(t));
            BlockPos worldPos = BlockPos.containing(wp);
            best = considerSteeringNear(mc, worldPos, eye, look, best, bestDist);
            if (best != null) bestDist = eye.distanceToSqr(steeringGrabAnchor(mc.level, best));

            if (ship != null) {
                BlockPos yard = VS2ReflectionHelper.worldToShipyard(ship, worldPos);
                if (yard != null) {
                    BlockPos prev = best;
                    best = considerSteeringNear(mc, yard, eye, look, best, bestDist);
                    if (best != null && best != prev) {
                        bestDist = eye.distanceToSqr(steeringGrabAnchor(mc.level, best));
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private static BlockPos considerSteeringNear(Minecraft mc, BlockPos around, Vec3 eye, Vec3 look,
                                                @Nullable BlockPos best, double bestDist) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 2; dy++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos pos = around.offset(dx, dy, dz);
                    BlockState st = mc.level.getBlockState(pos);
                    if (!(st.getBlock() instanceof SteeringGearBlock)) continue;
                    if (!lookingAtSteeringGrab(mc.level, pos, st.getValue(SteeringGearBlock.FACING), eye, look)) {
                        continue;
                    }
                    double d = eye.distanceToSqr(steeringGrabAnchor(mc.level, pos));
                    if (d < bestDist) {
                        best = pos.immutable();
                        bestDist = d;
                    }
                }
            }
        }
        return best;
    }

    private static Vec3 steeringGrabAnchor(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        Direction face = st.hasProperty(SteeringGearBlock.FACING)
                ? st.getValue(SteeringGearBlock.FACING) : Direction.NORTH;
        // 底座与舵轮之间，覆盖整段模型
        return modelToWorld(level, pos, face, 0, 12.0, -3.0);
    }

    private static boolean lookingAtSteeringGrab(Level level, BlockPos pos, Direction facing,
                                                Vec3 eye, Vec3 look) {
        Vec3 anchor = modelToWorld(level, pos, facing, 0, 12.0, -3.0);
        double t = Mth.clamp(anchor.subtract(eye).dot(look), 0.0, 8.5);
        Vec3 closest = eye.add(look.scale(t));
        return closest.distanceToSqr(anchor) <= STEER_GRAB_SPHERE * STEER_GRAB_SPHERE;
    }

    /** 滚轮用：只要准星打到盘面即可，不要求精确把手/辐条 */
    @Nullable
    private static BlockPos findBridgeUnderCrosshairLoose(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 look = mc.player.getViewVector(1f);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, BlockPos.containing(mc.player.position()));

        for (double t = 0.25; t <= 7.0; t += 0.18) {
            Vec3 wp = eye.add(look.scale(t));
            BlockPos worldPos = BlockPos.containing(wp);
            best = betterBridgeLoose(mc, worldPos, eye, look, best, bestDist);
            if (best != null) {
                BridgeDialFrame d = dialAt(mc, best);
                if (d != null) bestDist = eye.distanceToSqr(d.center);
            }
            if (ship != null) {
                BlockPos yard = VS2ReflectionHelper.worldToShipyard(ship, worldPos);
                if (yard != null) {
                    BlockPos prev = best;
                    best = betterBridgeLoose(mc, yard, eye, look, best, bestDist);
                    if (best != null && best != prev) {
                        BridgeDialFrame d = dialAt(mc, best);
                        if (d != null) bestDist = eye.distanceToSqr(d.center);
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private static BlockPos betterBridgeLoose(Minecraft mc, BlockPos pos, Vec3 eye, Vec3 look,
                                             @Nullable BlockPos best, double bestDist) {
        BlockState st = mc.level.getBlockState(pos);
        BridgeDialFrame dial = dialAt(mc, pos);
        if (dial == null) return best;
        boolean hitOk;
        if (st.getBlock() instanceof SteeringGearBlock) {
            hitOk = lookingAtSteeringGrab(mc.level, pos, st.getValue(SteeringGearBlock.FACING), eye, look);
        } else {
            hitOk = dial.raycast(eye, look, 8.0) != null;
        }
        if (!hitOk) return best;
        double d = eye.distanceToSqr(dial.center);
        if (d < bestDist) return pos.immutable();
        return best;
    }

    private static boolean scrollTelegraph(Minecraft mc, BlockPos pos, int ordinalDelta) {
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (!(be instanceof EngineTelegraphBlockEntity telegraph)) return false;
        EngineOrder cur = telegraph.getOrder();
        EngineOrder next = EngineOrder.byIndex(cur.ordinal() + ordinalDelta);
        if (next == cur) return true;

        if (dragging && mode == Mode.TELEGRAPH && pos.equals(target)) {
            dragAngleDeg = EngineTelegraphBlockEntity.targetAngleDeg(next);
            smoothAngleDeg = dragAngleDeg;
            lastSent = Integer.MIN_VALUE;
            telegraph.previewAngle(smoothAngleDeg);
            applyTelegraph(mc, telegraph, true);
            return true;
        }

        telegraph.setOrder(next);
        telegraph.previewAngle(EngineTelegraphBlockEntity.targetAngleDeg(next));
        telegraph.endClientDrag();
        RadarAddonNetwork.sendToServer(new SetEngineTelegraphOrderPacket(pos, next.ordinal()));
        showTele(mc, next, telegraph.linkedHelms());
        return true;
    }

    private static boolean scrollSteering(Minecraft mc, BlockPos pos, int stepDelta) {
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (!(be instanceof SteeringGearBlockEntity gear)) return false;
        int cur = gear.getAngleStep();
        int next = Mth.clamp(cur + stepDelta, -SteeringGearBlockEntity.MAX_STEP, SteeringGearBlockEntity.MAX_STEP);
        if (next == cur) return true;

        if (dragging && mode == Mode.STEERING && pos.equals(target)) {
            dragAngleDeg = SteeringGearBlockEntity.targetAngleDeg(next);
            smoothAngleDeg = dragAngleDeg;
            lastSent = Integer.MIN_VALUE;
            gear.previewAngle(smoothAngleDeg);
            applySteering(mc, gear, true);
            return true;
        }

        gear.setAngleStep(next);
        gear.previewAngle(SteeringGearBlockEntity.targetAngleDeg(next));
        gear.endClientDrag();
        RadarAddonNetwork.sendToServer(new SetSteeringGearAnglePacket(pos, next));
        showSteer(mc, next, gear.linkedHelms());
        return true;
    }

    private static boolean tryStartTelegraphAt(Minecraft mc, BlockPos pos, BlockState state) {
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (!(be instanceof EngineTelegraphBlockEntity telegraph)) return false;

        Direction face = state.getValue(EngineTelegraphBlock.FACING);
        BridgeDialFrame dial = BridgeDialFrame.resolve(mc.level, pos, face, TELE_MX, TELE_MY, TELE_MZ, TELE_DIAL_R);
        if (dial == null) return false;

        BridgeDialHit hit = dial.raycast(mc.player.getEyePosition(1f), mc.player.getViewVector(1f), 8.0);
        if (hit == null || !isNearTeleHandle(hit, telegraph.handleAngleRad(1f))) return false;

        dragging = true;
        mode = Mode.TELEGRAPH;
        target = pos.immutable();
        facing = face;
        dragAngleDeg = Mth.clamp(hit.angleDeg(), -TELE_MAX_DEG, TELE_MAX_DEG);
        smoothAngleDeg = dragAngleDeg;
        lastLookDeg = hit.angleDeg();
        hasLastLook = true;
        lastSent = Integer.MIN_VALUE;
        telegraph.previewAngle(smoothAngleDeg);
        applyTelegraph(mc, telegraph, true);
        return true;
    }

    private static boolean tryStartSteeringAt(Minecraft mc, BlockPos pos, BlockState state) {
        BlockEntity be = mc.level.getBlockEntity(pos);
        if (!(be instanceof SteeringGearBlockEntity gear)) return false;

        Direction face = state.getValue(SteeringGearBlock.FACING);

        dragging = true;
        mode = Mode.STEERING;
        target = pos.immutable();
        facing = face;
        dragAngleDeg = SteeringGearBlockEntity.targetAngleDeg(gear.getAngleStep());
        smoothAngleDeg = dragAngleDeg;
        // 点中大方块后靠扭头打舵，不再要求准星钉在轮盘内圈
        hasLastLook = false;
        lastCamYaw = mc.player.getYRot();
        lastCamPitch = mc.player.getXRot();
        hasCamRef = true;
        lastSent = Integer.MIN_VALUE;
        gear.previewAngle(smoothAngleDeg);
        applySteering(mc, gear, true);
        return true;
    }

    /** 沿准星找车钟/舵机：世界格 +（若在船上）船坞格 */
    @Nullable
    private static BlockPos findBridgeUnderCrosshair(Minecraft mc) {
        Vec3 eye = mc.player.getEyePosition(1f);
        Vec3 look = mc.player.getViewVector(1f);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, BlockPos.containing(mc.player.position()));

        for (double t = 0.25; t <= 7.0; t += 0.18) {
            Vec3 wp = eye.add(look.scale(t));
            BlockPos worldPos = BlockPos.containing(wp);
            best = betterBridge(mc, worldPos, eye, look, best, bestDist);
            if (best != null) {
                BridgeDialFrame d = dialAt(mc, best);
                if (d != null) bestDist = eye.distanceToSqr(d.center);
            }

            if (ship != null) {
                BlockPos yard = VS2ReflectionHelper.worldToShipyard(ship, worldPos);
                if (yard != null) {
                    BlockPos prev = best;
                    best = betterBridge(mc, yard, eye, look, best, bestDist);
                    if (best != null && best != prev) {
                        BridgeDialFrame d = dialAt(mc, best);
                        if (d != null) bestDist = eye.distanceToSqr(d.center);
                    }
                }
            }
        }
        return best;
    }

    @Nullable
    private static BridgeDialFrame dialAt(Minecraft mc, BlockPos pos) {
        BlockState st = mc.level.getBlockState(pos);
        if (st.getBlock() instanceof SteeringGearBlock) {
            return BridgeDialFrame.resolve(mc.level, pos, st.getValue(SteeringGearBlock.FACING),
                    WHEEL_MX, WHEEL_MY, WHEEL_MZ, WHEEL_DIAL_R);
        }
        if (st.getBlock() instanceof EngineTelegraphBlock) {
            return BridgeDialFrame.resolve(mc.level, pos, st.getValue(EngineTelegraphBlock.FACING),
                    TELE_MX, TELE_MY, TELE_MZ, TELE_DIAL_R);
        }
        return null;
    }

    @Nullable
    private static BlockPos betterBridge(Minecraft mc, BlockPos pos, Vec3 eye, Vec3 look,
                                        @Nullable BlockPos best, double bestDist) {
        BlockState st = mc.level.getBlockState(pos);
        BridgeDialFrame dial = dialAt(mc, pos);
        if (dial == null) return best;
        if (st.getBlock() instanceof SteeringGearBlock) {
            // 舵机：抓取球（大方块任意处），不再卡轮盘内圈
            if (!lookingAtSteeringGrab(mc.level, pos, st.getValue(SteeringGearBlock.FACING), eye, look)) {
                return best;
            }
        } else if (st.getBlock() instanceof EngineTelegraphBlock) {
            BridgeDialHit hit = dial.raycast(eye, look, 8.0);
            if (hit == null) return best;
            BlockEntity be = mc.level.getBlockEntity(pos);
            float handle = be instanceof EngineTelegraphBlockEntity t ? t.handleAngleRad(1f) : 0f;
            if (!isNearTeleHandle(hit, handle)) return best;
        } else {
            return best;
        }
        double d = eye.distanceToSqr(dial.center);
        if (d < bestDist) return pos.immutable();
        return best;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!dragging || target == null || mode == null) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) {
            stopDrag();
            return;
        }
        long win = mc.getWindow().getWindow();
        if (GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_PRESS) {
            stopDrag();
            return;
        }
        if (!NetworkGuards.isPlayerNear(mc.player, mc.level, target, 8.0)) {
            stopDrag();
            return;
        }

        mc.player.swinging = false;
        mc.player.swingTime = 0;

        if (mode == Mode.TELEGRAPH) {
            tickTelegraph(mc);
        } else {
            tickSteering(mc);
        }
    }

    private static void tickTelegraph(Minecraft mc) {
        BlockEntity be = mc.level.getBlockEntity(target);
        if (!(be instanceof EngineTelegraphBlockEntity telegraph)) {
            stopDrag();
            return;
        }
        BlockState st = mc.level.getBlockState(target);
        if (!(st.getBlock() instanceof EngineTelegraphBlock)) {
            stopDrag();
            return;
        }
        facing = st.getValue(EngineTelegraphBlock.FACING);
        BridgeDialFrame dial = BridgeDialFrame.resolve(mc.level, target, facing, TELE_MX, TELE_MY, TELE_MZ, TELE_DIAL_R);
        if (dial == null) return;

        BridgeDialHit hit = dial.raycast(mc.player.getEyePosition(1f), mc.player.getViewVector(1f), 8.0);
        if (hit != null) {
            // 车钟：准星指向目标角，平滑跟上；拒绝单帧乱跳
            float want = Mth.clamp(hit.angleDeg(), -TELE_MAX_DEG, TELE_MAX_DEG);
            float jump = Math.abs(shortestDeltaDeg(want - dragAngleDeg));
            if (jump <= MAX_FRAME_DELTA * 2.5f) {
                dragAngleDeg = want;
            }
            lastLookDeg = hit.angleDeg();
            hasLastLook = true;
        }
        smoothAngleDeg = Mth.lerp(SMOOTH, smoothAngleDeg, dragAngleDeg);
        telegraph.previewAngle(smoothAngleDeg);
        applyTelegraph(mc, telegraph, false);
    }

    private static void tickSteering(Minecraft mc) {
        BlockEntity be = mc.level.getBlockEntity(target);
        if (!(be instanceof SteeringGearBlockEntity gear)) {
            stopDrag();
            return;
        }
        BlockState st = mc.level.getBlockState(target);
        if (!(st.getBlock() instanceof SteeringGearBlock)) {
            stopDrag();
            return;
        }
        facing = st.getValue(SteeringGearBlock.FACING);

        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        if (hasCamRef) {
            // 扭头打舵：不必一直瞄着轮盘内圈
            float frame = shortestDeltaDeg(yaw - lastCamYaw) * YAW_TO_WHEEL
                    + (lastCamPitch - pitch) * PITCH_TO_WHEEL;
            if (Math.abs(frame) <= MAX_FRAME_DELTA) {
                dragAngleDeg = Mth.clamp(dragAngleDeg + frame, -WHEEL_MAX_DEG, WHEEL_MAX_DEG);
            }
        }
        lastCamYaw = yaw;
        lastCamPitch = pitch;
        hasCamRef = true;

        smoothAngleDeg = Mth.lerp(SMOOTH, smoothAngleDeg, dragAngleDeg);
        gear.previewAngle(smoothAngleDeg);
        applySteering(mc, gear, false);
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!dragging) return;
        if (event.isUseItem()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private static void applyTelegraph(Minecraft mc, EngineTelegraphBlockEntity telegraph, boolean forceMsg) {
        EngineOrder order = teleAngleToOrder(dragAngleDeg);
        if (order.ordinal() == lastSent) {
            if (forceMsg) showTele(mc, order, telegraph.linkedHelms());
            return;
        }
        lastSent = order.ordinal();
        telegraph.setOrder(order);
        RadarAddonNetwork.sendToServer(new SetEngineTelegraphOrderPacket(target, order.ordinal()));
        showTele(mc, order, telegraph.linkedHelms());
    }

    private static void applySteering(Minecraft mc, SteeringGearBlockEntity gear, boolean forceMsg) {
        int step = wheelAngleToStep(dragAngleDeg);
        if (step == lastSent) {
            if (forceMsg) showSteer(mc, step, gear.linkedHelms());
            return;
        }
        lastSent = step;
        gear.setAngleStep(step);
        RadarAddonNetwork.sendToServer(new SetSteeringGearAnglePacket(target, step));
        showSteer(mc, step, gear.linkedHelms());
    }

    private static boolean isNearTeleHandle(BridgeDialHit hit, float handleRad) {
        double lx = hit.localX(), ly = hit.localY();
        double hx = -Math.sin(handleRad), hy = Math.cos(handleRad);
        double along = lx * hx + ly * hy;
        double modelAlong = along * 16.0;
        if (modelAlong < TELE_GRAB_MIN || modelAlong > TELE_GRAB_MAX) return false;
        double px = hx * along, py = hy * along;
        double dist = Math.sqrt((lx - px) * (lx - px) + (ly - py) * (ly - py));
        return dist <= TELE_GRAB_RAD;
    }

    private static EngineOrder teleAngleToOrder(float angleDeg) {
        int ordinal = Math.round(EngineOrder.STOP.ordinal() - angleDeg / 20f);
        return EngineOrder.byIndex(ordinal);
    }

    private static int wheelAngleToStep(float angleDeg) {
        int step = Math.round(angleDeg / WHEEL_MAX_DEG * SteeringGearBlockEntity.MAX_STEP);
        return Mth.clamp(step, -SteeringGearBlockEntity.MAX_STEP, SteeringGearBlockEntity.MAX_STEP);
    }

    private static float shortestDeltaDeg(float d) {
        while (d > 180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }

    private static void showTele(Minecraft mc, EngineOrder order, int linked) {
        if (mc.player == null) return;
        String link = linked > 0 ? ("§a联动×" + linked) : "§e写入中…";
        mc.player.displayClientMessage(Component.literal(
                "§6车钟 §f" + order.labelZh()
                        + " §7(" + String.format("%+.0f%%", order.thrust() * 100)
                        + ")  " + link + " §8· 推拉/滚轮"), true);
    }

    private static void showSteer(Minecraft mc, int step, int linked) {
        if (mc.player == null) return;
        String link = linked > 0 ? ("§a联动×" + linked) : "§e写入中…";
        String side = step == 0 ? "正舵" : (step > 0 ? "右舵 " + step : "左舵 " + (-step));
        mc.player.displayClientMessage(Component.literal(
                "§6舵机 §f" + side
                        + " §7(" + String.format("%+.0f%%", step / (double) SteeringGearBlockEntity.MAX_STEP * 100)
                        + ")  " + link + " §8· 右键扭头/滚轮"), true);
    }

    private static void stopDrag() {
        if (dragging && target != null) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level != null) {
                BlockEntity be = mc.level.getBlockEntity(target);
                if (be instanceof EngineTelegraphBlockEntity telegraph) telegraph.endClientDrag();
                if (be instanceof SteeringGearBlockEntity gear) gear.endClientDrag();
            }
        }
        dragging = false;
        mode = null;
        target = null;
        lastSent = Integer.MIN_VALUE;
        hasLastLook = false;
        hasCamRef = false;
    }

    private static void quietCancel(PlayerInteractEvent.RightClickBlock event) {
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        var p = event.getEntity();
        if (p != null) {
            p.swinging = false;
            p.swingTime = 0;
            p.attackAnim = 0f;
            p.oAttackAnim = 0f;
        }
    }

    static Vec3 modelToWorld(Level level, BlockPos pos, Direction facing,
                                    double mx, double my, double mz) {
        Vec3 off = rotateModel(facing, mx / 16.0, my / 16.0, mz / 16.0);
        double lx = pos.getX() + 0.5 + off.x;
        double ly = pos.getY() + off.y;
        double lz = pos.getZ() + 0.5 + off.z;
        Object ship = VS2ReflectionHelper.getShipManagingPos(level, pos);
        if (ship != null) {
            Vec3 w = VS2ReflectionHelper.shipyardPosToWorld(ship, lx, ly, lz);
            if (w != null) return w;
        }
        return new Vec3(lx, ly, lz);
    }

    static Vec3 rotateModel(Direction facing, double x, double y, double z) {
        return switch (facing) {
            case SOUTH -> new Vec3(-x, y, -z);
            case WEST -> new Vec3(z, y, -x);
            case EAST -> new Vec3(-z, y, x);
            default -> new Vec3(x, y, z);
        };
    }
}
