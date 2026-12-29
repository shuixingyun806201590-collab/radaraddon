package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.client.ControlCraftCameraCompat;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.guidance.aam.AamProfile;
import com.yourname.radaraddon.guidance.ir.IrSeekerSpec;
import com.yourname.radaraddon.fleet.FleetRackKinds;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 机载空空预热：大圆=三维机头挂架 FOV（未发射较宽），小圆=锁定圈。
 * 必须独立顶层类（HUD 每帧走到），禁止内部 record。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class AamWarmupClient {

    private static final int LOCK_HOLD = 2;
    private static final int UNLOCK_HOLD = 30;
    private static final int EMPTY_HOLD = 40;
    private static final double IR_GATE_DEG = 7.0;

    private static boolean warm;
    private static boolean irMode;
    private static byte lastKind;
    private static int lastRail;
    private static BlockPos lastSeat;
    private static BlockPos lastRack;
    private static long lockShipId;
    private static long serverShip;
    private static int serverCode = -1;
    private static long serverTick = Long.MIN_VALUE;
    private static BlockPos serverRack;
    private static int serverSeq;
    private static int serverSession;
    private static String serverDetail = "";
    // Receipt timestamps are for HUD text only. The action gate retains its original observation clock.
    private static long displayAckTick = Long.MIN_VALUE;
    private static long rejectTick = Long.MIN_VALUE;
    private static int observeSeq;
    private static int sessionEpoch;
    private static long dingedShip;
    private static int acquireTicks;
    private static int loseTicks;
    private static boolean wasSpace;
    private static boolean spaceArmed;
    private static long lastLockTick = Long.MIN_VALUE;
    private static AamProfile tickProf;
    private static long emptySince = Long.MIN_VALUE;
    /** 服务端挂架导引头（IR-R2）：光轴（世界方向）、锁定、信号 0..1、收到时的客户端 tick。 */
    private static Vec3 seekAxis;
    private static int seekSeq;
    private static double seekSignal;
    private static long seekTick = Long.MIN_VALUE;
    private static int toneTicks;
    /** 导引头数据多久没更新就当没有（回到挂架正前方显示）。 */
    private static final int SEEK_FRESH = 10;

    private AamWarmupClient() {}

    public static boolean isWarm() {
        return warm;
    }

    public static boolean isLocked() {
        long now = lastLockTick;
        if (emptySince != Long.MIN_VALUE) {
            var level = Minecraft.getInstance().level;
            if (level == null) return false;
            now = level.getGameTime();
        }
        return AamFireGate.isLocked(warm, irMode, lockShipId, serverCode, serverShip, serverTick, now,
                rackKey(serverRack), rackKey(lastRack), serverSession, sessionEpoch);
    }

    public static long fireShipId() {
        return AamFireGate.fireShipId(irMode, isLocked(), lockShipId, serverShip);
    }

    public static void acceptServer(long ship, int code, BlockPos rack, int seq, int session) {
        acceptServer(ship, code, rack, seq, session, "");
    }

    public static void acceptServer(long ship, int code, BlockPos rack, int seq, int session, String detail) {
        if (!warm) return;
        if (!AamFireGate.ackAcceptable(session, sessionEpoch, rackKey(rack), rackKey(lastRack),
                seq, observeSeq, serverSeq)) {
            rejectTick = clientTick();
            return;
        }
        if (seq != serverSeq) displayAckTick = clientTick();
        serverDetail = detail == null ? "" : detail;
        serverShip = ship;
        serverCode = code;
        serverTick = lastLockTick;
        serverRack = rack == null ? null : rack.immutable();
        serverSeq = seq;
        serverSession = session;
    }

    /** 扩展通道导引头状态；会话代次或挂架不对就丢弃。 */
    public static void acceptSeeker(BlockPos rack, int seq, int session, float ax, float ay, float az,
                                    boolean locked, double signal, int code) {
        if (!warm || !irMode) return;
        if (session == 0 || session != sessionEpoch || rack == null || lastRack == null || !rack.equals(lastRack)) return;
        long now = clientTick();
        if (now == Long.MIN_VALUE || seq <= seekSeq || seq > observeSeq) return;
        Vec3 a = new Vec3(ax, ay, az);
        if (!Double.isFinite(a.lengthSqr()) || a.lengthSqr() < 0.25) return;
        seekAxis = a.normalize();
        seekSeq = seq;
        seekSignal = Math.max(0.0, Math.min(1.0, signal));
        seekTick = now;
    }

    private static long clientTick() {
        var level = Minecraft.getInstance().level;
        return level == null ? Long.MIN_VALUE : level.getGameTime();
    }

    private static boolean seekFresh(long now) {
        return seekAxis != null && seekTick != Long.MIN_VALUE && now >= seekTick && now - seekTick <= SEEK_FRESH;
    }

    private static void clearServerAck() {
        serverShip = 0L;
        serverCode = -1;
        serverTick = Long.MIN_VALUE;
        serverRack = null;
        serverSeq = 0;
        serverSession = 0;
        serverDetail = "";
        displayAckTick = Long.MIN_VALUE;
        rejectTick = Long.MIN_VALUE;
        seekAxis = null;
        seekSeq = 0;
        seekSignal = 0.0;
        seekTick = Long.MIN_VALUE;
    }

    private static void beginSession() {
        sessionEpoch = AamFireGate.nextSeq(sessionEpoch);
        observeSeq = 0;
        clearServerAck();
    }

    private static long rackKey(BlockPos pos) {
        return pos == null ? 0L : pos.asLong();
    }

    public static void reset() {
        warm = false;
        irMode = false;
        lastKind = 0;
        lastRail = 0;
        lastSeat = null;
        lastRack = null;
        lockShipId = 0L;
        beginSession();
        dingedShip = 0L;
        acquireTicks = 0;
        loseTicks = 0;
        wasSpace = true;
        spaceArmed = false;
        lastLockTick = Long.MIN_VALUE;
        tickProf = null;
        emptySince = Long.MIN_VALUE;
    }

    public static void toggle(BlockPos seat, AirbornePylonSnap pylon) {
        if (pylon == null || !pylon.aamFamily() || !pylon.loaded()) {
            reset();
            return;
        }
        if (warm) {
            reset();
            return;
        }
        warm = true;
        tickProf = AamProfile.forRack(pylon.aamKind(), FleetRackKinds.base(pylon.kind()));
        lastSeat = seat == null ? null : seat.immutable();
        lastKind = pylon.kind();
        lastRail = pylon.rail;
        irMode = pylon.irAam();
        lastRack = pylon.pos() == null ? null : pylon.pos().immutable();
        lockShipId = 0L;
        beginSession();
        dingedShip = 0L;
        acquireTicks = 0;
        loseTicks = 0;
        emptySince = Long.MIN_VALUE;
        spaceArmed = false;
        wasSpace = true;
    }

    /**
     * 空格上升沿。预热刚打开时必须先松开空格，避免开圈同一下发射。
     */
    public static boolean pollSpaceEdge(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) {
            wasSpace = true;
            spaceArmed = false;
            return false;
        }
        long win = mc.getWindow().getWindow();
        boolean space = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_SPACE) == GLFW.GLFW_PRESS;
        if (!spaceArmed) {
            if (!space) spaceArmed = true;
            wasSpace = space;
            return false;
        }
        boolean edge = space && !wasSpace;
        wasSpace = space;
        return edge;
    }

    /**
     * 空格边沿：未开圈则打开；已锁则发射；未锁则关圈。
     */
    public static int spaceAction() {
        return AamFireGate.spaceAction(warm, isLocked());
    }

    /**
     * @deprecated 用 {@link #pollSpaceEdge} + {@link #spaceAction}
     */
    public static boolean consumeFirePress(Minecraft mc) {
        return pollSpaceEdge(mc) && isLocked();
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!warm) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) return;
        if (HeadTrackRenderer.activeRadarPos == null && HeadTrackRenderer.activeFcrPos == null) return;
        event.getInput().jumping = false;
    }

    public static void tickAndDraw(GuiGraphics g, Font font, Minecraft mc, BlockPos seat,
                                   @Nullable SensorFeedCache.AirborneFeed feed, float alpha, boolean draw) {
        if (!warm) return;
        if (mc.level == null || (lastSeat != null && !lastSeat.equals(seat))) {
            reset();
            return;
        }
        long gt = mc.level.getGameTime();
        AirbornePylonSnap pylon = HudRadarScope.selectedAam(seat);
        if (pylon == null) pylon = HudRadarScope.firstLoadedAam(seat);
        boolean empty = pylon == null || !pylon.loaded() || !pylon.aamFamily();
        // The lock check and the displayed ring must use the same aircraft pose. A remote radar can
        // report its own position, and even an onboard radar packet can be several ticks old.
        boolean needsPose = draw || (!empty && !pylon.irAam() && gt != lastLockTick);
        Vec3 origin = null;
        Vec3 nose = null;
        if (needsPose) {
            boolean infrared = empty ? irMode : pylon.irAam();
            BlockPos rack = empty ? lastRack : pylon.pos();
            var state = infrared && rack != null && mc.level.hasChunkAt(rack) ? mc.level.getBlockState(rack) : null;
            boolean haveRack = state != null && !state.isAir();
            BlockPos anchor = haveRack ? rack : seat;
            Object owner = anchor == null ? null : VS2ReflectionHelper.getShipManagingPos(mc.level, anchor);
            Object ship = owner == null ? null : VsPhysics.loadedShipById(mc.level, VsPhysics.shipId(owner));
            if (haveRack) {
                var facing = RackVsLaunch.facing(state);
                Vec3 local = RackVsLaunch.localOpticalOrigin(rack, state, facing);
                Vec3 axis = new Vec3(facing.getStepX(), facing.getStepY(), facing.getStepZ());
                if (ship != null) {
                    origin = VsPhysics.pointToWorld(ship, local, true);
                    nose = VsPhysics.directionToWorld(ship, axis, true);
                } else if (owner == null && !VsPhysics.isShipyardBlock(mc.level, rack)) {
                    origin = local;
                    nose = axis;
                }
            } else {
                origin = seatOrigin(mc, seat, owner, ship);
                nose = ship != null ? VS2ReflectionHelper.getShipNose(ship) : ControlCraftCameraCompat.lookVec(mc);
            }
        }
        if (empty) {
            if (emptySince == Long.MIN_VALUE || gt < emptySince) emptySince = gt;
            if (gt - emptySince >= EMPTY_HOLD) {
                reset();
            } else if (draw) {
                drawRings(g, font, mc, origin, nose, feed, alpha, true);
            }
            return;
        }
        emptySince = Long.MIN_VALUE;
        if (pylon.kind() != lastKind || pylon.rail != lastRail) {
            lastKind = pylon.kind();
            lastRail = pylon.rail;
            irMode = pylon.irAam();
            lockShipId = 0L;
            dingedShip = 0L;
            acquireTicks = 0;
            loseTicks = 0;
            beginSession();
        }
        irMode = pylon.irAam();
        if (pylon.pos() != null && (lastRack == null || !lastRack.equals(pylon.pos()))) {
            lastRack = pylon.pos().immutable();
            beginSession();
        }
        if (lastSeat == null || seat == null || lastSeat.asLong() != seat.asLong()) {
            lastSeat = seat == null ? null : seat.immutable();
        }

        if (gt != lastLockTick) {
            lastLockTick = gt;
            tickProf = AamProfile.forRack(pylon.aamKind(), FleetRackKinds.base(pylon.kind()));
            double railCone = tickProf.railHalfConeDeg();
            long lok = radarLok(feed);
            if (irMode) {
                // IR-R2: no client-side target pick. The server rack seeker looks for heat; the radar lock is only a pointing cue.
                lockShipId = serverCode == com.yourname.radaraddon.guidance.aam.IrCaptureRules.CAPTURED ? serverShip : 0L;
                tone(mc);
                if (pylon.pos() != null) {
                    observeSeq = AamFireGate.nextSeq(observeSeq);
                    com.yourname.radaraddon.network.RadarAddonNetwork.INSTANCE.sendToServer(
                            new com.yourname.radaraddon.network.SetHudCuesPacket(
                                    seat, java.util.List.of(), true, pylon.pos(), 0L, lok,
                                    observeSeq, sessionEpoch, pylon.rail));
                }
            } else {
                long cand = 0L;
                if (lok != 0L && inSeekerPos(mc, lok, feed, origin, nose,
                        railCone, tickProf.seekerRange())) {
                    cand = lok;
                }
                applyLock(mc, cand);
            }
        }

        if (draw) drawRings(g, font, mc, origin, nose, feed, alpha, false);
    }

    private static void drawRings(GuiGraphics g, Font font, Minecraft mc, @Nullable Vec3 origin, @Nullable Vec3 nose,
                                  @Nullable SensorFeedCache.AirborneFeed feed, float alpha, boolean held) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int largeR = coneRadiusPx(tickProf.railHalfConeDeg(), sh);
        double gate = irMode ? IrSeekerSpec.forRack(FleetRackKinds.base(lastKind)).gateHalfDeg : IR_GATE_DEG;
        int smallR = Mth.clamp(coneRadiusPx(gate, sh), 10, Math.max(12, largeR / 3));

        AirborneHmdHudPos bore = projectAxis(mc, origin, nose, sw, sh);
        boolean locked = isLocked();
        int base = locked ? HmdSymbology.MISSILE : (irMode && !held ? 0xFFE8F0F8 : HmdSymbology.PHOS);
        int col = HmdSymbology.withAlpha(base, alpha);
        if (bore != null) {
            HmdSymbology.drawHudRing(g, bore.x, bore.y, largeR, col);
            drawCardinals(g, bore.x, bore.y, largeR, col);
        }

        AirborneHmdHudPos small = bore;
        if (irMode) {
            if (seekFresh(mc.level.getGameTime())) {
                small = projectAxis(mc, origin, seekAxis, sw, sh);
            }
        } else {
            long targetId = radarLok(feed);
            if (targetId != 0L) {
                AirborneHmdHudPos target = projectShip(mc, targetId, feed, sw / 2, sh / 2, sw, sh);
                if (target != null) small = target;
            }
        }
        if (small == null) return;
        int scx = small.x;
        int scy = small.y;
        HmdSymbology.drawHudRing(g, scx, scy, smallR, col);
        if (locked) {
            HmdSymbology.textCentered(g, font, "LOCK", scx, scy - smallR - 10, col);
            if (!held) HmdSymbology.textCentered(g, font, "SPC FIRE", scx, scy + smallR + 4,
                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
        } else if (irMode) {
            long now = mc.level.getGameTime();
            boolean fresh = displayAckTick != Long.MIN_VALUE && now >= displayAckTick
                    && now - displayAckTick <= AamFireGate.ACK_HOLD_TICKS;
            String label = !fresh ? "等待回执" : switch (serverCode) {
                case IrCaptureRules.WARMUP -> "捕获中";
                case IrCaptureRules.CAPTURED -> "捕获回执";
                case IrCaptureRules.DENIED -> "挂架观测被拒绝";
                default -> IrCaptureRules.message(serverCode);
            };
            HmdSymbology.textCentered(g, font, label, scx, scy - smallR - 10, col);
            String why = AamFireGate.reason(serverCode, fresh ? displayAckTick : Long.MIN_VALUE,
                    rejectTick <= now ? rejectTick : Long.MIN_VALUE, now, serverDetail);
            HmdSymbology.textCentered(g, font, why, scx, scy + smallR + 4,
                    HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha));
        } else {
            HmdSymbology.textCentered(g, font, held ? "CUE" : "SLV", scx, scy - smallR - 10, col);
        }
    }

    private static void applyLock(Minecraft mc, long cand) {
        if (cand != 0L && cand == lockShipId) {
            loseTicks = 0;
            acquireTicks = LOCK_HOLD;
            return;
        }
        if (cand != 0L && lockShipId == 0L) {
            acquireTicks++;
            loseTicks = 0;
            if (acquireTicks >= LOCK_HOLD) {
                lockShipId = cand;
                ding(mc, cand);
            }
            return;
        }
        if (cand != 0L) {
            lockShipId = cand;
            ding(mc, cand);
            acquireTicks = LOCK_HOLD;
            loseTicks = 0;
            return;
        }
        acquireTicks = 0;
        if (lockShipId == 0L) {
            loseTicks = 0;
            return;
        }
        loseTicks++;
        if (loseTicks >= UNLOCK_HOLD) {
            lockShipId = 0L;
            dingedShip = 0L;
            loseTicks = 0;
        }
    }

    private static void ding(Minecraft mc, long shipId) {
        if (shipId == 0L || shipId == dingedShip) return;
        dingedShip = shipId;
        if (mc.player != null) {
            mc.player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.85f, 1.35f);
        }
    }

    /**
     * 红外音调：锁定后高音短促连响；未锁时按信号强弱的低沉嗡嗡声（音高/音量跟信号走）；没热源静音。
     */
    private static void tone(Minecraft mc) {
        if (mc.player == null || !irMode || !warm) return;
        toneTicks++;
        boolean fresh = seekFresh(lastLockTick);
        if (isLocked()) {
            if (toneTicks % 2 == 0) mc.player.playSound(SoundEvents.NOTE_BLOCK_BIT.value(), 0.35f, 1.9f);
            return;
        }
        if (!fresh || seekSignal < 0.04) return;
        if (toneTicks % 4 == 0) {
            float s = (float) seekSignal;
            mc.player.playSound(SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 0.12f + 0.45f * s, 0.5f + 1.0f * s);
        }
    }

    /**
     * Radar-lock target position: the client ship when it is loaded, else the radar feed's own track (same fallback the LOK box uses).
     * Without it a target the client has no ship for (campaign virtual unit, a real ship beyond VS sync range) never reached LOCK,
     * and SPACE just closed the warm-up circle: "locked but the missile will not launch".
     */
    @Nullable
    private static Vec3 lockPin(Minecraft mc, long id, @Nullable SensorFeedCache.AirborneFeed feed) {
        Vec3 fb = null, fv = Vec3.ZERO;
        long at = 0L;
        if (feed != null) {
            at = feed.observationUpdatedAtMs > 0L ? feed.observationUpdatedAtMs : feed.updatedAtMs;
            if (id == feed.primaryLockedId && feed.targetPos != null && feed.targetPos.lengthSqr() > 1) {
                fb = feed.targetPos;
                fv = feed.targetVel;
            } else if (feed.targets != null) {
                for (var t : feed.targets) if (t != null && t.shipId() == id) { fb = t.pos(); fv = t.vel(); break; }
            }
        }
        return AirborneHmdHud.visorPin(mc, id, fb, fv, at);
    }

    private static boolean inSeekerPos(Minecraft mc, long shipId, @Nullable SensorFeedCache.AirborneFeed feed, Vec3 own, Vec3 fwd, double halfCone, double range) {
        if (shipId == 0L || own == null || fwd == null || fwd.lengthSqr() < 1e-8) return false;
        Vec3 pin = lockPin(mc, shipId, feed);
        if (pin == null) return false;
        Vec3 to = pin.subtract(own);
        double dist = to.length();
        if (!(dist > 0.0 && dist <= range + 8.0)) return false;
        double cos = fwd.normalize().dot(to.scale(1.0 / dist));
        cos = Mth.clamp(cos, -1.0, 1.0);
        return Math.toDegrees(Math.acos(cos)) <= halfCone + 0.75;
    }

    private static long radarLok(@Nullable SensorFeedCache.AirborneFeed feed) {
        if (feed == null) return 0L;
        if (feed.primaryLockedId != 0L) return feed.primaryLockedId;
        if (feed.lockedShipIds != null && !feed.lockedShipIds.isEmpty()) {
            return feed.lockedShipIds.get(0);
        }
        return 0L;
    }

    @Nullable
    private static Vec3 seatOrigin(Minecraft mc, @Nullable BlockPos seat, @Nullable Object owner, @Nullable Object ship) {
        if (seat == null) return null;
        if (ship != null) {
            return VS2ReflectionHelper.shipyardPosToWorld(ship,
                    seat.getX() + 0.5, seat.getY() + 0.5, seat.getZ() + 0.5);
        }
        if (owner != null || VsPhysics.isShipyardBlock(mc.level, seat)) return null;
        return Vec3.atCenterOf(seat);
    }

    @Nullable
    private static AirborneHmdHudPos projectAxis(Minecraft mc, @Nullable Vec3 origin, @Nullable Vec3 axis,
                                                 int sw, int sh) {
        if (origin == null || axis == null || !Double.isFinite(origin.lengthSqr())
                || !Double.isFinite(axis.lengthSqr()) || axis.lengthSqr() < 1e-8) return null;
        int[] xy = HudWorldProjector.projectOnScreen(mc, origin.add(axis.normalize().scale(80.0)), sw, sh);
        return xy == null ? null : new AirborneHmdHudPos(xy[0], xy[1], true);
    }

    @Nullable
    private static AirborneHmdHudPos projectShip(Minecraft mc, long shipId, @Nullable SensorFeedCache.AirborneFeed feed, int cx, int cy, int sw, int sh) {
        Vec3 pin = lockPin(mc, shipId, feed);
        if (pin == null) return null;
        int[] on = HudWorldProjector.projectOnScreen(mc, pin, sw, sh);
        if (on != null) return new AirborneHmdHudPos(on[0], on[1], true);
        int[] edge = HudWorldProjector.project(mc, pin, cx, cy, sw, sh);
        return new AirborneHmdHudPos(edge[0], edge[1], edge[2] != 0);
    }

    private static int coneRadiusPx(double halfConeDeg, int sh) {
        double vfov = HudWorldProjector.worldFovDeg();
        if (vfov < 10.0) vfov = 70.0;
        double t = Math.tan(Math.toRadians(halfConeDeg)) / Math.tan(Math.toRadians(vfov * 0.5));
        int r = (int) Math.round(t * (sh * 0.5));
        int cap = halfConeDeg >= 48.0
                ? Math.max(28, (int) Math.round(sh * 0.66))
                : Math.max(28, sh / 2 - 8);
        return Mth.clamp(r, 18, cap);
    }

    private static void drawCardinals(GuiGraphics g, int cx, int cy, int r, int color) {
        int tick = Math.max(4, r / 12);
        HmdSymbology.line(g, cx, cy - r, cx, cy - r + tick, color);
        HmdSymbology.line(g, cx, cy + r, cx, cy + r - tick, color);
        HmdSymbology.line(g, cx - r, cy, cx - r + tick, cy, color);
        HmdSymbology.line(g, cx + r, cy, cx + r - tick, cy, color);
    }
}
