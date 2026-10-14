package com.yourname.radaraddon.client.eo;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.bread.procedures.RackVsLaunch;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MissileChaseCamController;
import com.yourname.radaraddon.client.MitlFlightRoster;
import com.yourname.radaraddon.client.display.MissileChaseFeedCapture;
import com.yourname.radaraddon.client.hmd.HudRadarScope;
import com.yourname.radaraddon.client.screen.HeadTrackRenderer;
import com.yourname.radaraddon.eo.net.EoAction;
import com.yourname.radaraddon.eo.net.EoStatePacket;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * The selected weapon's own seeker while it is still on the rack, in a small top-right picture (the Maverick
 * "weapon video" of a jet cockpit).
 * <ul>
 *   <li>Cockpit: caged on boresight until I uncages it; then the mouse slews the head (±60°), F locks (track plus
 *   weapon acquire on the rack's own seeker session), the fire key releases. A laser round is refused by the server.</li>
 *   <li>Targeting pod: the head is slaved to the pod's line of sight; lock and release stay with the pod.</li>
 * </ul>
 * The player's own view never changes. Top-level: tick, render and input hooks read it.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class RackSeekerTile {
    /** Seeker field of view, degrees (a narrow imaging head). */
    public static final float FOV = 8f;

    private static BlockPos rack;
    private static String label = "";
    private static boolean slaved, controlling, sessionOurs, acquirePending;
    private static float yaw, pitch;
    private static long lastAimMs;
    private static boolean wasF, wasG;
    private static Vec3 eye, look, frameUp;

    private RackSeekerTile() {}

    public static boolean active() { return rack != null; }
    public static boolean controlling() { return rack != null && controlling && !slaved; }

    /** I in the cockpit: uncage / cage the seeker. */
    public static void toggleControl() {
        var mc = Minecraft.getInstance();
        if (rack == null) { say(mc, "§e选中挂架没有导引头"); return; }
        if (slaved) { say(mc, "§7吊舱随动中：在吊舱里锁定和发射"); return; }
        controlling = !controlling;
        if (controlling && (!sessionOurs || !rack.equals(EoClientSession.position()))) { EoClientSession.beginSubview(rack); sessionOurs = true; }
        say(mc, controlling ? "§a导引头接管：鼠标转动  F 锁定  开火键发射  I 释放" : "§7导引头释放（保持锁定）");
    }

    /** Mouse while uncaged: slews the head; finer at the seeker's narrow field of view. */
    public static boolean captureMouse(double dYawDeg, double dPitchDeg) {
        if (!controlling()) return false;
        if (Minecraft.getInstance().screen != null) return true;
        float k = FOV / 70f;
        yaw = RackSeekerMath.clamp(yaw + (float) (dYawDeg * k));
        pitch = RackSeekerMath.clamp(pitch + (float) (dPitchDeg * k));
        return true;
    }

    /** Fire key while uncaged. The server answers with the result or the reason on screen. */
    public static void fire() {
        if (sessionOurs && EoClientSession.ready()) EoClientSession.action(EoAction.FIRE);
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || MissileChaseCamController.isActive()) { if (mc.level == null) stop(); return; }

        BlockPos want = null;
        boolean slave = false;
        String name = "";
        if (LaserPodClientController.isActive()) {
            // In the pod an in-flight weapon's video has the corner; otherwise the selected rack, slaved.
            if (!LaserPodClientController.isRackView() && MitlFlightRoster.selectedSlot() == null) {
                want = LaserPodClientController.selectedSeekerRack();
                slave = true;
            }
        } else {
            BlockPos seat = HeadTrackRenderer.activeFcrPos != null ? HeadTrackRenderer.activeFcrPos : HeadTrackRenderer.activeRadarPos;
            var p = seat == null ? null : HudRadarScope.selectedPylon(seat);
            if (p != null && p.loaded() && p.pos() != null && LaserPodRackScan.isOpticalSeekerKind(p.kind())) {
                want = p.pos();
                name = p.label();
            }
        }
        if (want == null) { stop(); return; }
        if (!want.equals(rack)) { stop(); rack = want.immutable(); yaw = pitch = 0f; }
        slaved = slave;
        label = name == null || name.isEmpty() ? LaserPodRackScan.zhName(LaserPodRackScan.kindOf(mc.level.getBlockState(rack)), 1) : name;
        if (slaved && sessionOurs) { endOwnSession(); controlling = false; }

        if (!frame(mc)) return;
        if (slaved) {
            EoStatePacket s = EoClientSession.state();
            if (s != null && s.aim != null) {
                float[] a = RackSeekerMath.angles(arr(fwd), arr(right), arr(up), arr(s.aim.subtract(eye)));
                yaw = a[0]; pitch = a[1];
            }
        }
        look = vec(RackSeekerMath.direction(arr(fwd), arr(right), arr(up), yaw, pitch));
        frameUp = up;
        MissileChaseFeedCapture.requestPose(eye, look, FOV);

        if (controlling()) {
            long now = System.currentTimeMillis();
            if (EoClientSession.ready() && now - lastAimMs >= 100) { EoClientSession.sendAim(yaw, pitch, .28f); lastAimMs = now; }
            if (acquirePending && EoClientSession.ready()) { EoClientSession.action(EoAction.ACQUIRE_WEAPON); acquirePending = false; }
            boolean f = EoKeys.down(EoKeys.TRACK), g = EoKeys.down(EoKeys.UNTRACK);
            if (f && !wasF && EoClientSession.ready()) {
                EoStatePacket st = EoClientSession.state();
                boolean held = st != null && ("TRACKING".equals(st.trackState) || "ACQUIRING".equals(st.trackState)
                        || "MEMORY".equals(st.trackState));
                if (held) EoClientSession.action(EoAction.UNTRACK);
                else { EoClientSession.sendAim(yaw, pitch, .28f); EoClientSession.action(EoAction.TRACK); acquirePending = true; }
            }
            if (g && !wasG && EoClientSession.ready()) EoClientSession.action(EoAction.UNTRACK);
            wasF = f; wasG = g;
        }
    }

    private static Vec3 fwd, right, up;

    /** Rack frame and seeker eye, the same as the server's rack adapter. */
    private static boolean frame(Minecraft mc) {
        var state = mc.level.getBlockState(rack);
        Direction face = RackVsLaunch.facing(state);
        Object ship = VsPhysics.shipAt(mc.level, rack);
        Vec3 local = new Vec3(rack.getX() + .5 + face.getStepX() * 2.6, rack.getY() - 1 + face.getStepY() * 2.6,
                rack.getZ() + .5 + face.getStepZ() * 2.6);
        Vec3 e = ship == null ? local : VsPhysics.pointToWorld(ship, local, true);
        Vec3 f = dir(ship, new Vec3(face.getStepX(), face.getStepY(), face.getStepZ()));
        Vec3 lu = face.getAxis() == Direction.Axis.Y ? new Vec3(0, 0, -face.getStepY()) : new Vec3(0, 1, 0);
        Vec3 u0 = dir(ship, lu);
        if (e == null || f == null || u0 == null) return false;
        Vec3 r = f.cross(u0);
        if (r.lengthSqr() < 1e-8) return false;
        eye = e; fwd = f; right = r.normalize(); up = right.cross(fwd).normalize();
        return true;
    }

    private static Vec3 dir(Object ship, Vec3 local) {
        Vec3 w = ship == null ? local : VsPhysics.directionToWorld(ship, local, true);
        return w == null || w.lengthSqr() < 1e-8 ? null : w.normalize();
    }

    /** Ends the shared client session only while it is still ours (entering the pod replaces it). */
    private static void endOwnSession() {
        if (sessionOurs && rack != null && rack.equals(EoClientSession.position())) EoClientSession.end();
        sessionOurs = false;
    }

    private static void stop() {
        endOwnSession(); controlling = false; acquirePending = false; rack = null; eye = null; look = null;
    }

    // ---- drawing ----

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (rack == null || LaserPodClientController.isActive() || MissileChaseCamController.isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui) return;
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        int size = Math.min(112, h / 3);
        draw(event.getGuiGraphics(), w - size - 10, 46, size);
    }

    /** The tile itself; the pod calls this for its corner when no weapon is in flight. */
    public static void draw(GuiGraphics g, int x, int y, int size) {
        if (rack == null) return;
        Font font = Minecraft.getInstance().font;
        String head = "SKR  " + label;
        if (font.width(head) > size) head = font.plainSubstrByWidth(head, size);
        EoTgpHud.text(g, font, head, x, y - 11, EoTgpHud.SYM);

        boolean video = MissileChaseFeedCapture.poseFrame();
        if (video) {
            g.blit(MissileChaseFeedCapture.textureLocation(), x, y, size, size, 0f, 320f, 320, -320, 320, 320);
        } else {
            g.fill(x, y, x + size, y + size, 0xC0060B0D);
            EoTgpHud.centered(g, font, "SKR VIDEO", x + size / 2, y + size / 2 - 4, EoTgpHud.SYM_DIM);
        }
        int cx = x + size / 2, cy = y + size / 2;
        EoTgpHud.hLine(g, cx - 7, cx - 3, cy, EoTgpHud.SYM);
        EoTgpHud.hLine(g, cx + 3, cx + 7, cy, EoTgpHud.SYM);
        EoTgpHud.vLine(g, cx, cy - 7, cy - 3, EoTgpHud.SYM);
        EoTgpHud.vLine(g, cx, cy + 3, cy + 7, EoTgpHud.SYM);
        EoTgpHud.brackets(g, cx, cy, size / 2, Math.max(8, size / 6), EoTgpHud.SYM);

        // Track gate where the session's target falls in this picture.
        EoStatePacket s = sessionOurs || slaved ? EoClientSession.state() : null;
        String code = s == null ? (slaved ? "SLAVE" : controlling ? "SRCH" : "CAGED") : EoTgpText.track(s.trackState,
                s.target != null && s.target.kind() == com.yourname.radaraddon.eo.OpticalTargetKind.WORLD_POINT);
        if (s != null && s.aim != null && eye != null && look != null && frameUp != null
                && ("PT".equals(code) || "AREA".equals(code) || "MEM".equals(code))) {
            double[] p = RackSeekerMath.project(arr(look), arr(frameUp), arr(s.aim.subtract(eye)), FOV);
            if (p != null) {
                int gx = cx + (int) Math.round(p[0] * size / 2.0), gy = cy - (int) Math.round(p[1] * size / 2.0);
                int c = "MEM".equals(code) ? EoTgpHud.CAUTION : EoTgpHud.SYM;
                EoTgpHud.brackets(g, gx, gy, 7, 4, c);
            }
        }
        boolean ready = s != null && s.weaponState != null && s.weaponState.contains("可发射");
        String mode = slaved ? "SLAVE" : controlling ? "UNCAGED" : "CAGED";
        EoTgpHud.text(g, font, mode + "  " + code + (ready ? "  RDY" : ""), x, y + size + 3,
                ready ? EoTgpHud.SYM : EoTgpHud.SYM_DIM);
        String keys = slaved ? "吊舱锁定 / 发射" : controlling ? "F 锁定  开火 发射  I 释放" : "I 接管导引头";
        EoTgpHud.text(g, font, keys, x + size - font.width(keys), y + size + 13, EoTgpHud.SYM_DIM);
    }

    private static void say(Minecraft mc, String text) {
        if (mc.player != null) mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal(text), true);
    }

    private static double[] arr(Vec3 v) { return new double[] {v.x, v.y, v.z}; }
    private static Vec3 vec(double[] a) { return new Vec3(a[0], a[1], a[2]); }
}
