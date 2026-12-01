package com.yourname.radaraddon.crew.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.cannon.CannonScopeBallistics;
import com.yourname.radaraddon.client.CannonScopeOptics;
import com.yourname.radaraddon.crew.CrewGunOptics;
import com.yourname.radaraddon.crew.CrewGunRules;
import com.yourname.radaraddon.crew.CrewGunStatusPacket;
import com.yourname.radaraddon.crew.CrewSightRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.valkyrienskies.mod.common.world.RaycastUtilsKt;

/**
 * CREW-P3 (card 3.1): the gun sight's display - a centre cross (white while laying / loading, green when laid and loaded),
 * the next round's kind and the rounds aboard, loaded / loading, the range under the cross (client ray, own hull skipped,
 * at most {@link CrewGunRules#AIM_RAY}) and why it would not fire now. Vanilla's crosshair is hidden while the sight is open.
 * <p>CREW-P3S (card 3.1, review M4'): with a T0 scope on the gun its reticle and mil table ({@link CannonScopeOptics#renderBattery},
 * the scope's own drawing; table from {@link CannonScopeBallistics} for the breech round) are drawn about the line of sight -
 * by hand the gun lays for the zero range along it, so the marks stand as the scope's (each range's mil less the zero's); with
 * the mouse the gun corrects for the range under the cross itself, so the marks are dimmed (reference only) and the centre is
 * what counts. The zero range, magnification and the aim mode are written on screen; by hand a marker shows where the barrel
 * actually points. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewGunHud {
    private CrewGunHud() {}

    static final int WHITE = 0xFFFFFFFF, GREEN = 0xFF55FF55, SHADE = 0x80000000, AMBER = 0xFFFFCC55, BARREL = 0xFFFF8A3D;
    /** Mouse aim: the scope's range marks are drawn at this alpha (reference only, review M4'). */
    static final float DIM = 0.4f;

    /**
     * User 11-19 (the hotbar and the bars were drawn over the sight and its range): vanilla's overlays hidden while the sight
     * is open - only the sight's own display (and chat, titles, the action bar) stays. The sight is drawn in the hotbar's slot.
     */
    static final java.util.Set<net.minecraft.resources.ResourceLocation> HIDDEN = java.util.Set.of(VanillaGuiOverlay.CROSSHAIR.id(),
            VanillaGuiOverlay.HOTBAR.id(), VanillaGuiOverlay.PLAYER_HEALTH.id(), VanillaGuiOverlay.ARMOR_LEVEL.id(), VanillaGuiOverlay.FOOD_LEVEL.id(),
            VanillaGuiOverlay.AIR_LEVEL.id(), VanillaGuiOverlay.MOUNT_HEALTH.id(), VanillaGuiOverlay.JUMP_BAR.id(), VanillaGuiOverlay.EXPERIENCE_BAR.id(),
            VanillaGuiOverlay.ITEM_NAME.id());

    @SubscribeEvent
    public static void pre(RenderGuiOverlayEvent.Pre e) {
        if (!CrewGunView.active()) {                                       // user 11-19: third person - our marks in the crosshair's place
            if (CrewGunView.thirdPerson()) {                               // and, as an arcade tank view, no hotbar / bars
                if (e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) third(e.getGuiGraphics(), (float) e.getPartialTick());
                if (HIDDEN.contains(e.getOverlay().id())) e.setCanceled(true);
            } else if (e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())
                    && (CrewGunnerCam.active() || CrewDesignateClient.overriding())) {
                e.setCanceled(true);                                       // user 11-24: driver / commander on the orbit camera - no aim
                if (CrewDesignateClient.overriding()) {                    // user 11-24: the commander's held override - his aim circle
                    GuiGraphics gg = e.getGuiGraphics();
                    ringSplit(gg, gg.guiWidth() / 2, gg.guiHeight() / 2, RETICLE, 1, LIGHT, LIGHT);
                }
            }
            return;
        }
        net.minecraft.resources.ResourceLocation id = e.getOverlay().id();
        if (id.equals(VanillaGuiOverlay.HOTBAR.id())) draw(e.getGuiGraphics(), (float) e.getPartialTick());
        if (HIDDEN.contains(id)) e.setCanceled(true);
    }

    /** The open sight's display. */
    static void draw(GuiGraphics g, float pt) {
        Minecraft mc = Minecraft.getInstance();
        CrewGunStatusPacket s = CrewGunView.status();
        if (s == null || mc.player == null) return;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        boolean ready = (s.flags & CrewGunStatusPacket.F_LAID) != 0 && (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        int col = ready ? GREEN : WHITE;
        CrewGunOptics o = CrewGunView.scope();
        if (o != null && o.m1()) {                                         // SCOPE-M1 (card 3.4): the M1 gunner's primary sight
            CrewM1Hud.render(g, mc, s, o, pt);
            designateInSight(g, mc, s, pt, w, h);
            return;
        }
        designateInSight(g, mc, s, pt, w, h);
        boolean manual = CrewGunView.manual();
        int zero = o == null ? 0 : manual ? CrewGunRules.manualZero(o.rangeZero()) : o.rangeZero();
        if (o != null) {
            scope(g, mc, o, zero, manual);
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);                   // the reticle is the aim mark: a ready dot only
        } else {
            g.fill(cx - 12, cy, cx - 3, cy + 1, col);
            g.fill(cx + 3, cy, cx + 12, cy + 1, col);
            g.fill(cx, cy + 3, cx + 1, cy + 14, col);
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, col);
        }
        if (manual) barrel(g, mc, pt, w, h);
        else {                                                             // user 11-19: mouse aim - the gun-bore mark (P3 / T0)
            double r0 = range(mc);
            double rr = Double.isNaN(r0) ? (o == null ? 0 : o.rangeZero()) : r0;
            if (rr > 0) CrewBoreMark.draw(g, mc, pt, rr, ready, BARREL);
        }
        Font f = mc.font;
        int y = h - 70;
        int left = o == null ? -1 : 4;                                     // with a scope: the left margin, off its range marks
        String kind = (s.flags & CrewGunStatusPacket.F_HE) != 0 ? "HE" : "AP";
        String sens = String.format(java.util.Locale.ROOT, "%.2f", CrewGunView.sensitivity());
        line(g, f, manual ? Component.translatable("crew.radaraddon.scope_hud_manual", sens) : Component.translatable("crew.radaraddon.scope_hud_mouse"),
                cx, left, y - 11, manual ? AMBER : WHITE);
        if (o != null) {
            line(g, f, Component.translatable("crew.radaraddon.scope_hud_zero", zero, String.format(java.util.Locale.ROOT, "%.1f", CrewGunView.zoom())),
                    cx, left, y - 22, WHITE);
        }
        line(g, f, (s.controls & CrewGunStatusPacket.C_AMMO_COUNT)!=0?Component.translatable("crew.radaraddon.weapon_rounds",s.ap):Component.translatable("crew.radaraddon.gun_hud_rounds", kind, s.ap, s.he, s.carts), cx, left, y, WHITE);
        line(g, f, Component.translatable(com.yourname.radaraddon.crew.CrewSightRules.loadKey(com.yourname.radaraddon.crew.CrewSightRules.loadLine((s.flags & CrewGunStatusPacket.F_LOADED) != 0, s.reason))),
                cx, left, y + 11, (s.flags & CrewGunStatusPacket.F_LOADED) != 0 ? GREEN : WHITE);
        double r = range(mc);
        line(g, f, Component.translatable("crew.radaraddon.gun_hud_range", Double.isNaN(r) ? "---" : String.valueOf(Math.round(r)),
                String.format(java.util.Locale.ROOT, o == null ? "%.0f" : "%.1f", CrewGunView.zoom())), cx, left, y + 22, WHITE);
        if (s.state == CrewGunRules.IDLE || s.reason != CrewGunRules.R_NONE && !ready)
            line(g, f, Component.translatable("crew.radaraddon.gun_why." + s.reason), cx, left, y + 33, AMBER);
    }

    /**
     * The T0 scope's reticle about the line of sight: each range's mil less the zero range's (the aim mark at the centre). Mouse
     * aim: drawn dimmed - the vignette and the opaque surround first, then the reticle with the shader colour at {@link #DIM}
     * for every batch it flushes (container run 11-18: drawing it inside renderBattery left the marks opaque - its vignette
     * resets the shader colour and each fill / text switch flushes the batch before - (6, 6, 6) black on the sky in mouse aim
     * as by hand).
     */
    private static void scope(GuiGraphics g, Minecraft mc, CrewGunOptics o, int zero, boolean manual) {
        float[] table = CrewGunView.milTable();
        float zeroMil = CannonScopeBallistics.milAt(table, zero);
        float[] rel = new float[table.length];
        for (int i = 0; i < table.length; i++) rel[i] = table[i] - zeroMil;
        float fov = (float) CrewGunView.fovDeg();
        if (manual) {
            CannonScopeOptics.renderBattery(g, mc, o.reticle(), rel, 0f, fov, zero);
            return;
        }
        CannonScopeOptics.renderVignette(g, mc);
        surround(g);
        g.flush();
        RenderSystem.setShaderColor(1f, 1f, 1f, DIM);
        try {
            CannonScopeOptics.renderBatteryReticle(g, mc, o.reticle(), rel, 0f, fov, zero);
            g.flush();
        } finally {
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
    }

    /** Black outside the scope's vignette square (the same geometry as CannonScopeOptics' vignette), drawn opaque. */
    private static void surround(GuiGraphics g) {
        int sw = g.guiWidth(), sh = g.guiHeight(), cx = sw / 2, cy = sh / 2;
        int radius = Math.min(sw, sh) * 46 / 100;
        int blit = Math.max(64, Math.round(radius / 0.40f));
        int x0 = cx - blit / 2, y0 = cy - blit / 2;
        if (x0 > 0) g.fill(0, 0, x0, sh, 0xFF000000);
        if (x0 + blit < sw) g.fill(x0 + blit, 0, sw, sh, 0xFF000000);
        if (y0 > 0) g.fill(Math.max(0, x0), 0, Math.min(sw, x0 + blit), y0, 0xFF000000);
        if (y0 + blit < sh) g.fill(Math.max(0, x0), y0 + blit, Math.min(sw, x0 + blit), sh, 0xFF000000);
    }

    /** Manual traverse (review M2'): where the barrel actually points, projected into the sight (the camera = the wanted line). */
    private static void barrel(GuiGraphics g, Minecraft mc, float pt, int w, int h) {
        Vec3 b = CrewGunView.barrelWorld(mc, pt), f = CrewGunView.lookWorld(mc, pt);
        if (b == null || f == null) return;
        double[] cam = CrewGunRules.worldAngles(new double[]{f.x, f.y, f.z});
        if (cam == null) return;
        double[] r = CrewGunRules.dir(cam[0] + 90, 0);               // the camera's right (roll 0)
        if (r == null) return;
        Vec3 right = new Vec3(r[0], r[1], r[2]), up = right.cross(f);
        double depth = b.dot(f);
        if (!(depth > 1e-3)) return;
        double k = (h / 2.0) / Math.tan(Math.toRadians(CrewGunView.fovDeg()) / 2.0);
        int x = (int) Math.round(w / 2.0 + b.dot(right) / depth * k), y = (int) Math.round(h / 2.0 - b.dot(up) / depth * k);
        x = Math.max(4, Math.min(w - 5, x));
        y = Math.max(4, Math.min(h - 5, y));
        g.fill(x - 4, y - 4, x + 5, y - 3, BARREL);
        g.fill(x - 4, y + 4, x + 5, y + 5, BARREL);
        g.fill(x - 4, y - 4, x - 3, y + 5, BARREL);
        g.fill(x + 4, y - 4, x + 5, y + 5, BARREL);
    }

    /**
     * User 11-19 ("至少你得给我整成主流的坦克游戏的第三人称"): third person as an arcade tank game - a thin reticle with four ticks at
     * the screen centre (what the gun lays on; green when laid and loaded), the reload arc around it (fills over the load cycle,
     * {@link CrewReloadClock}; full = loaded), the predicted impact ({@link CrewImpactMark}: a small ring and dot, inside the
     * reticle when laid), the round type and count small under it, and why it would not fire when that is not the reload.
     */
    static void third(GuiGraphics g, float pt) {
        Minecraft mc = Minecraft.getInstance();
        CrewGunStatusPacket s = CrewGunView.status();
        if (s == null || mc.player == null) return;
        int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
        boolean loaded = (s.flags & CrewGunStatusPacket.F_LOADED) != 0;
        // user 11-24 (the gunner's camera is locked to the turret: "中心细圆表示炮管当前指向的落点，另画一个小圆表示鼠标想要的方向，
        // 炮塔转到位后两者重合"): the reload circle sits where the barrel really goes (CrewImpactMark#barrelPoint, near the
        // centre as the camera follows the turret), the small circle where the mouse wants (CrewGunView#thirdAim) - on it = laid
        net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
        org.joml.Vector3f lv = cam.getLookVector();
        Vec3 eye = cam.getPosition(), fwd = new Vec3(lv.x(), lv.y(), lv.z());
        double fov = CrewImpactMark.fovDeg(mc);
        double[] mp = mark(eye, fwd, CrewImpactMark.barrelPoint(), fov, w, h);
        Vec3 want = CrewGunView.thirdAim();
        if (want == null) want = eye.add(mc.player.getViewVector(pt).scale(CrewSightRules.THIRD_RAY));
        double[] dp = mark(eye, fwd, want, fov, w, h);
        double bx = mp != null && mp[2] == 0 ? mp[0] : cx, by = mp != null && mp[2] == 0 ? mp[1] : cy;
        boolean on = dp != null && dp[2] == 0 && CrewSightRules.markOn(dp[0], dp[1], bx, by);
        boolean ready = loaded && (on || (s.flags & CrewGunStatusPacket.F_LAID) != 0);
        // user 11-24 ("准星过于复杂了，需要简洁到单线条"): single 1 px lines in one light colour, no outlines / ticks / extra rings;
        // the barrel's circle is the reload clock itself: loaded part solid, the rest faint
        int solid = ready ? LIGHT : LIGHT_DIM, faint = LIGHT_FAINT;
        if (mp != null && mp[2] != 0) CrewBoreMark.diamondOutline(g, (int) Math.round(mp[0]), (int) Math.round(mp[1]), 3, solid);
        ringSplit(g, (int) Math.round(bx), (int) Math.round(by), RETICLE, CrewReloadClock.arc(mc, pt), solid, faint);
        if (dp != null) {                                                   // where the mouse wants: a small 1 px circle
            int x = (int) Math.round(dp[0]), y = (int) Math.round(dp[1]);
            if (dp[2] == 0) ringSplit(g, x, y, MARK, 1, solid, solid);
            else CrewBoreMark.diamondOutline(g, x, y, 3, solid);          // off screen: a thin caret at the edge towards it
        }
        Font f = mc.font;
        boolean he = (s.flags & CrewGunStatusPacket.F_HE) != 0;
        // user 11-24 ("不要有字在准星上，特别挡视野"): no text near the marks - one small line at the bottom centre (the hidden
        // hotbar's place): round and count, and why it would not fire when that is not shown by the marks themselves
        Component line = Component.literal((he ? "HE " : "AP ") + (he ? s.he : s.ap));
        if (s.designated) {                                                 // CREW-DES-1: the commander's point and the label
            designate(g, mark(eye, fwd, new Vec3(s.dx, s.dy, s.dz), fov, w, h), solid);
            line = line.copy().append("   ").append(Component.translatable("crew.radaraddon.designate_on"));
        }
        if (CrewSightRules.thirdReasonShown(s.reason))
            line = line.copy().append("   ").append(Component.translatable("crew.radaraddon.gun_why." + s.reason));
        small(g, f, line, cx, h - BOTTOM, solid);
    }

    /** CREW-DES-1: the commander's point in the open sight (from the sight's eye along its line) and the label at the bottom. */
    static void designateInSight(GuiGraphics g, Minecraft mc, CrewGunStatusPacket s, float pt, int w, int h) {
        if (!s.designated) return;
        Vec3 eye = CrewGunView.sightWorld(mc, pt), f = CrewGunView.lookWorld(mc, pt);
        if (eye == null || f == null) return;
        designate(g, mark(eye, f.normalize(), new Vec3(s.dx, s.dy, s.dz), CrewGunView.fovDeg(), w, h), LIGHT);
        small(g, mc.font, Component.translatable("crew.radaraddon.designate_on"), w / 2, h - BOTTOM - 10, LIGHT);
    }

    /**
     * CREW-DES-1 (card 3: "单线条小三角，指向 designate 点"): a 1 px triangle - on screen its tip on the point (pointing down at it);
     * off screen at the edge, its tip pointing out towards it.
     */
    static void designate(GuiGraphics g, @org.jetbrains.annotations.Nullable double[] m, int col) {
        if (m == null) return;
        int w = g.guiWidth(), h = g.guiHeight();
        double dx = 0, dy = 1;                                              // on screen: pointing down at the point
        if (m[2] != 0) {
            dx = m[0] - w / 2.0;
            dy = m[1] - h / 2.0;
            double l = Math.hypot(dx, dy);
            if (l < 1e-6) {
                dx = 0;
                dy = 1;
            } else {
                dx /= l;
                dy /= l;
            }
        }
        double tx = m[0], ty = m[1], s = TRI;
        double bx = tx - dx * s * 1.6, by = ty - dy * s * 1.6;              // the base's middle, behind the tip
        double px = -dy * s, py = dx * s;
        int[] a = {(int) Math.round(tx), (int) Math.round(ty)}, b = {(int) Math.round(bx + px), (int) Math.round(by + py)},
                c = {(int) Math.round(bx - px), (int) Math.round(by - py)};
        java.util.HashSet<Long> done = new java.util.HashSet<>();
        seg(g, a, b, col, done);
        seg(g, b, c, col, done);
        seg(g, c, a, col, done);
    }

    /** CREW-DES-1: the triangle's half-base (GUI px). */
    static final int TRI = 4;

    /** A 1 px line a -> b, each pixel once. */
    static void seg(GuiGraphics g, int[] a, int[] b, int col, java.util.Set<Long> done) {
        int n = Math.max(Math.abs(b[0] - a[0]), Math.abs(b[1] - a[1]));
        for (int i = 0; i <= n; i++) {
            int x = n == 0 ? a[0] : a[0] + Math.round((b[0] - a[0]) * (float) i / n), y = n == 0 ? a[1] : a[1] + Math.round((b[1] - a[1]) * (float) i / n);
            if (done.add(((long) x << 32) ^ (y & 0xFFFFFFFFL))) g.fill(x, y, x + 1, y + 1, col);
        }
    }

    /** A world point on the HUD: on screen {x, y, 0}; off screen / behind pinned to the edge {x, y, 1}; null if unknown. */
    @org.jetbrains.annotations.Nullable
    static double[] mark(Vec3 eye, Vec3 fwd, @org.jetbrains.annotations.Nullable Vec3 p, double fov, int w, int h) {
        if (p == null) return null;
        double[] q = CrewBoreMark.screen(eye, fwd, p, fov, w, h);
        if (q != null) return CrewSightRules.markEdge(q[0], q[1], q[2], w, h, RING + 4);
        Vec3 v = p.subtract(eye);                                       // behind the camera: mirror the point in front of it
        Vec3 m = eye.add(v.subtract(fwd.scale(2 * v.dot(fwd))));
        q = CrewBoreMark.screen(eye, fwd, m.add(fwd.scale(1e-2)), fov, w, h);
        return q == null ? null : CrewSightRules.markEdge(q[0], q[1], -1, w, h, RING + 4);
    }

    /** User 11-24: one light colour for third person's marks (solid when ready, a little fainter otherwise) and the unloaded part. */
    static final int LIGHT = 0xF0B4FFA8, LIGHT_DIM = 0xD0B4FFA8, LIGHT_FAINT = 0x58B4FFA8;

    /** A 1 px circle of radius {@code r}: the first {@code frac} (clockwise from the top) in {@code a}, the rest in {@code b}; each pixel once. */
    static void ringSplit(GuiGraphics g, int x, int y, int r, double frac, int a, int b) {
        int n = Math.max(24, r * 8), m = (int) Math.round(n * Math.max(0, Math.min(1, Double.isFinite(frac) ? frac : 0)));
        java.util.HashSet<Long> done = new java.util.HashSet<>();
        for (int i = 0; i < n; i++) {
            double t = i * 2 * Math.PI / n;
            int px = x + (int) Math.round(r * Math.sin(t)), py = y - (int) Math.round(r * Math.cos(t));
            if (!done.add(((long) px << 32) ^ (py & 0xFFFFFFFFL))) continue;
            g.fill(px, py, px + 1, py + 1, i < m ? a : b);
        }
    }

    /** Third person: the reticle's radius and the reload arc's (GUI px). */
    static final int RETICLE = 7, ARC = 11;
    /** User 11-24: the barrel mark's radius; the edge caret's margin (GUI px). */
    static final int MARK = 3, RING = 7;
    /** User 11-24: the text line's top above the screen's bottom (the hidden hotbar's place), GUI px. */
    static final int BOTTOM = 14;

    /** A thin ring of radius {@code r} at x, y - the first {@code frac} of it, clockwise from the top. */
    static void ring(GuiGraphics g, int x, int y, int r, double frac, int col) {
        int n = Math.max(24, r * 8), m = (int) Math.round(n * Math.max(0, Math.min(1, frac)));
        for (int i = 0; i < m; i++) {
            double a = i * 2 * Math.PI / n;
            int px = x + (int) Math.round(r * Math.sin(a)), py = y - (int) Math.round(r * Math.cos(a));
            g.fill(px, py, px + 1, py + 1, col);
        }
    }

    /** A small (0.75) centred line, its top at {@code y} (user 11-24: no box behind it). */
    static void small(GuiGraphics g, Font f, Component c, int cx, int y, int col) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(0.75f, 0.75f, 1f);
        g.drawString(f, c, -f.width(c) / 2, 0, col, false);
        g.pose().popPose();
    }

    /** One HUD line: centred on {@code cx}, or from {@code left} when that is >= 0. */
    private static void line(GuiGraphics g, Font f, Component c, int cx, int left, int y, int col) {
        int tw = f.width(c), x = left >= 0 ? left : cx - tw / 2;
        g.fill(x - 2, y - 1, x + tw + 2, y + 9, SHADE);
        g.drawString(f, c, x, y, col, false);
    }

    /** Distance to whatever is under the cross (blocks and other ships; the own hull skipped); NaN = nothing within reach. */
    static double range(Minecraft mc) {
        Vec3 from = CrewGunView.sightWorld(mc);
        CrewGunStatusPacket s = CrewGunView.status();
        if (from == null || s == null || mc.level == null || mc.player == null) return Double.NaN;
        Vec3 look = CrewGunView.lookWorld(mc, 1.0F);
        if (look == null) return Double.NaN;
        Vec3 to = from.add(look.scale(CrewGunRules.AIM_RAY));
        try {
            BlockHitResult hit = RaycastUtilsKt.clipIncludeShips(mc.level, new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player),
                    true, s.shipId);
            return hit == null || hit.getType() == HitResult.Type.MISS ? Double.NaN : from.distanceTo(hit.getLocation());
        } catch (RuntimeException | LinkageError ex) {
            return Double.NaN;
        }
    }
}
