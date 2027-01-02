package com.yourname.radaraddon.tank.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.tank.TankStatePacket;
import com.yourname.radaraddon.tank.TurretWeaponCatalog;
import com.yourname.radaraddon.tank.TankWeaponEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;
import java.util.Locale;

import static com.yourname.radaraddon.tank.client.TankSeatClient.AIM;

/** The projected bore comes from the server, never the mouse vector. All sizes below are scaled GUI pixels. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TankHud {
    private static final int PANEL = 0xcc10161b, LINE = 0xa379908c, GREEN = 0xff3ce87a, AMBER = 0xfff5a623;
    private static final int RED = 0xffe84545, WHITE = 0xfff4fbf9, MUTED = 0xffa8bcb9, GOLD = 0xffffcf6a;
    // GPS red-orange reticle & LED palette
    private static final int GPS_RETICLE = 0xffe83c1e, GPS_LED = 0xffff5528, GPS_DIM = 0xffb8381d;
    // Right-side cool silver-gray fluorescent 2D weapon selector palette
    private static final int SILVER_GLOW = 0xffd2e4f0, SILVER_BRIGHT = 0xffeef8ff, SILVER_EDGE = 0x998aa8bc, SILVER_BG = 0xbb0a1015;
    private static final String[] AMMO = {"----", "APFSDS", "HEAT", "HE", "ATGM"};
    private static final String[] MODES = {"DAY", "WHOT", "BHOT"};
    private static final String[] GEARS = {"R2", "R1", "N", "D1", "D2", "D3"};
    private static final VanillaGuiOverlay[] HIDE = {VanillaGuiOverlay.CROSSHAIR, VanillaGuiOverlay.HOTBAR,
            VanillaGuiOverlay.ITEM_NAME, VanillaGuiOverlay.EXPERIENCE_BAR, VanillaGuiOverlay.JUMP_BAR,
            VanillaGuiOverlay.MOUNT_HEALTH, VanillaGuiOverlay.RECORD_OVERLAY};

    // Right-side dual weapon panel geometry constants
    private static final int WPN_W = 94, WPN_H = 44, WPN_GAP = 8, WPN_MARGIN = 10;

    private final Minecraft mc = Minecraft.getInstance();
    private final GuiGraphics g;
    private final TankStatePacket p;
    private final int w, h, x, y;
    private final Vec3 desired;
    private final boolean ready;

    /** All measurements are GUI pixels, including the one-pixel text shadow. */
    static final class Layout {
        static final int DRIVE_X = 6, DRIVE_WIDTH = 129, READOUT_X = 63;
        static final int READOUT_RIGHT = DRIVE_X + DRIVE_WIDTH - 7;
        static final int HEADING_BG = 0xff10161b;

        static int headingHalfWidth(int textWidth) {
            return (textWidth + 1) / 2 + 4;
        }

        static boolean clearOfHeading(int offset, int labelWidth, int halfWidth) {
            return Math.abs(offset) >= halfWidth + (labelWidth + 1) / 2 + 2;
        }
    }

    /** Returns 1 if mouse is over Upper (Primary/LMB) panel, 2 if over Lower (Secondary/RMB) panel, else 0. */
    public static int hoveredWeaponSlot(double mx, double my, int guiW, int guiH) {
        int rx = guiW - WPN_W - WPN_MARGIN;
        int topY = guiH / 2 - WPN_H - WPN_GAP / 2;
        int botY = guiH / 2 + WPN_GAP / 2;
        if (mx >= rx && mx <= rx + WPN_W) {
            if (my >= topY && my <= topY + WPN_H) return 1;
            if (my >= botY && my <= botY + WPN_H) return 2;
        }
        return 0;
    }

    private TankHud(GuiGraphics graphics, TankStatePacket packet) {
        g = graphics;
        p = packet;
        w = g.guiWidth();
        h = g.guiHeight();
        x = w / 2;
        y = h / 2;
        desired = Vec3.directionFromRotation(AIM.pitch(), AIM.yaw());
        ready = TankAim.ready(desired.dot(p.bore()), p.chamber(), p.progress(), p.damaged(), p.limited())
                || (!p.primaryWeapons().isEmpty() && !p.damaged());
    }

    @SubscribeEvent public static void suppress(RenderGuiOverlayEvent.Pre event) {
        if (!TankSeatClient.active()) return;
        for (VanillaGuiOverlay layer : HIDE) {
            if (layer.id().equals(event.getOverlay().id())) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SuppressWarnings("deprecation")
    @SubscribeEvent public static void render(RenderGuiEvent.Post event) {
        TankStatePacket state = TankSeatClient.state();
        Minecraft mc = Minecraft.getInstance();
        if (state == null || mc.options.hideGui || mc.screen != null || mc.getCameraEntity() != mc.player) return;
        TankHud hud = new TankHud(event.getGuiGraphics(), state);
        hud.g.drawManaged(hud::draw);
    }

    private boolean hasAnyMainWeapon() {
        return p.caliber() > 0 || !p.primaryWeapons().isEmpty();
    }

    private void draw() {
        double blend = TankSeatClient.scopeBlend();
        if (blend < 0.85) {
            drive();
            weaponsCompact();
            if (h > 260 && blend < 0.15) {
                String roofTip = TankSeatClient.commanderRoof()
                        ? "短按右键 返回第三人称   H 切换左/中/右   长按右键 副武器"
                        : "短按右键 车长视角   长按右键 副武器   按住/短按 " + TankKeys.SIGHT.label() + " 炮镜";
                center(roofTip + "   长按 " + TankKeys.EXIT.label() + " 离座", x, h - 11, MUTED);
            }
        }
        if (blend > 0.04) scope((float) blend);
        compass();
        if (blend < 0.55) reticles();
        if (TankSeatClient.messageTime > 0) badge(TankSeatClient.message, x, 35, GOLD);
        else if (!AIM.scoped() && TankSeatClient.inspectionTime > 0) {
            String mainLbl = p.caliber() > 0 ? (p.caliber() + " mm")
                    : (!p.primaryWeapons().isEmpty() ? p.primaryWeapons().get(0).label() : "搜索中");
            String systems = "行走部件 " + p.wheels() + "   主武器 " + mainLbl
                    + (p.hasPanorama() ? "   周视已连接" : "");
            badge(systems, x, 35, hasAnyMainWeapon() ? GREEN : AMBER);
        }
        float exit = TankKeys.exitProgress();
        if (exit > .28f) {
            badge("正在离座", x, y - 37, AMBER);
            bar(x - 28, y - 26, 56, 2, exit, AMBER);
        }
        if (p.damaged() || p.limited() || !hasAnyMainWeapon()) {
            String warning = p.damaged() ? "火控受损" : !hasAnyMainWeapon() ? "主炮离线" : "LIMIT";
            badge(warning, x, y - 22, p.limited() && !p.damaged() ? AMBER : RED);
        }
    }

    /** Sleek 1px thin circle crosshairs for 3rd-person & Commander Roof View (replaces thick circle & chunky '+'). */
    private void reticles() {
        int[] ring = AIM.independent() ? project(mc.gameRenderer.getMainCamera().getPosition().add(desired.scale(1200)))
                : new int[]{x, y, 1};
        int rx = ring[0], ry = ring[1];
        if (!AIM.scoped() || AIM.independent()) {
            if (ring[2] == 0) {
                center("○", rx, ry - 4, 0xccffffff);
            } else {
                circle(rx, ry, 9, 0xd8f4fbf9);
                box(rx, ry, 1, 1, 0xe0ffffff);
            }
        }
        if (hasAnyMainWeapon() && p.bore().lengthSqr() > .9) {
            Vec3 muzzle = p.muzzle().add(TankSeatClient.renderOffset(mc.getFrameTime()));
            int[] point = project(muzzle.add(p.bore().scale(p.range() > 0 ? p.range() : 1200)));
            int bx = point[0], by = point[1], ink = p.damaged() ? RED : GREEN;
            if (point[2] != 0) {
                circle(bx, by, 5, 0x88040c0a);
                circle(bx, by, 4, ink);
                box(bx, by, 1, 1, ink);
            } else if (!AIM.panoramic()) {
                center("◦", bx, by - 4, ink);
            }
        }
        if (!AIM.scoped()) {
            if (p.range() != 0 || TankSeatClient.laseTime > 0) badge(laser(), x, y + 22, WHITE);
        }
    }

    private int[] project(Vec3 point) {
        return HudWorldProjector.project(mc, point, x, y, w, h);
    }

    private void drive() {
        int t = h - 71;
        frame(Layout.DRIVE_X, t, Layout.DRIVE_WIDTH, 55, GREEN);
        int a = 34, b = t + 27;
        circle(a, b, 22, LINE);
        box(a - 1, b - 23, 3, 4, WHITE);
        rotate(a, b, p.hullYaw() - AIM.viewYaw());
        box(-7, -12, 15, 25, 0xff435457);
        box(-5, -14, 11, 3, MUTED);
        for (int side : new int[]{-1, 1}) {
            int health = side < 0 ? p.leftTracks() : p.rightTracks();
            box(side * 10 - 1, -12, 3, 25, 0x99565555);
            int length = Math.round(25 * health / 100f);
            box(side * 10 - 1, 13 - length, 3, length, health <= 25 ? RED : health <= 65 ? AMBER : GREEN);
        }
        g.pose().mulPose(Axis.ZP.rotationDegrees(p.turretYaw()));
        box(-5, -5, 11, 11, 0xffa4b4b1);
        box(-1, -21, 3, 20, GREEN);
        box(-2, -21, 5, 2, WHITE);
        g.pose().popPose();
        String gear = GEARS[Math.max(0, Math.min(5, p.gear() + 2))];
        text(gear, 63, t + 6, GREEN);
        text(Math.round(p.speed() * 3.6) + " km/h", 79, t + 6, WHITE);
        bar(Layout.READOUT_X, t + 18, Layout.READOUT_RIGHT - Layout.READOUT_X, 2, Math.abs(p.throttle()), GREEN);
        text("L " + p.leftTracks(), Layout.READOUT_X, t + 25, MUTED);
        right("R " + p.rightTracks(), Layout.READOUT_RIGHT, t + 25, MUTED);
        text(p.damaged() || !hasAnyMainWeapon() ? "STAB OFF" : "STAB ON", 63, t + 39,
                p.damaged() || !hasAnyMainWeapon() ? RED : GREEN);
    }

    /** Compact 3rd-person weapon readout showing active LMB primary, active RMB secondary, and read-only loaded shell. */
    private void weaponsCompact() {
        int a = w - 166, b = h - 71;
        frame(a, b, 160, 55, SILVER_GLOW);
        TankWeaponEntry prim = TurretWeaponCatalog.pick(p.primaryWeapons(), TankSeatClient.primaryIdx());
        TankWeaponEntry sec = TurretWeaponCatalog.pick(p.secondaryWeapons(), TankSeatClient.secondaryIdx());
        String primTxt = prim != null ? (prim.label() + (prim.count() > 1 ? " ×" + prim.count() : ""))
                : (p.caliber() > 0 ? p.caliber() + "MM" : "NONE");
        String secTxt = sec != null ? (sec.label() + (sec.count() > 1 ? " ×" + sec.count() : "")) : "NONE";
        text("LMB  " + primTxt, a + 6, b + 6, WHITE);
        String shell = loadedShellText();
        text("膛内 " + (shell.isEmpty() ? "----" : shell), a + 6, b + 19, GOLD);
        right(loadState(), a + 154, b + 19, loaded() ? GREEN : AMBER);
        bar(a + 6, b + 30, 148, 2, p.progress() > 0 ? p.progress() : 1.0f, GREEN);
        text("RMB  " + secTxt, a + 6, b + 37, sec != null ? SILVER_GLOW : MUTED);
        if (sec != null && p.heat() > 0.01f) {
            bar(a + 96, b + 40, 58, 3, p.heat(), p.heat() > .85 ? RED : AMBER);
        }
    }

    private void compass() {
        int color = AIM.panoramic() ? GOLD : WHITE;
        int half = Math.min(113, x - 14);
        int bearing = Math.floorMod(Math.round(AIM.viewYaw() + 180), 360);
        String heading = three(bearing) + "°";
        int radius = Layout.headingHalfWidth(mc.font.width(heading));
        box(x - half, 5, half * 2, 24, 0x9410161b);
        box(x - radius, 6, radius * 2 + 1, 14, Layout.HEADING_BG);
        for (int d = -45; d <= 45; d++) {
            int mark = Math.floorMod(bearing + d, 360), a = x + d * 2;
            if (mark % 5 != 0 || Math.abs(d) < 10) continue;
            int length = mark % 15 == 0 ? 6 : 3;
            box(a, 21, 1, length, MUTED);
            if (mark % 15 == 0) {
                String label = three(mark);
                if (Layout.clearOfHeading(a - x, mc.font.width(label), radius)) center(label, a, 10, MUTED);
            }
        }
        center(heading, x, 9, color);
        box(x - 4, 20, 9, 1, color);
        box(x - 2, 21, 5, 1, color);
        box(x, 22, 1, 5, color);
        if (AIM.panoramic() || AIM.free()) {
            float delta = (float)Math.IEEEremainder(p.hullYaw() + p.turretYaw() - AIM.viewYaw(), 360);
            int at = x + Math.round(Math.max(-half + 6, Math.min(half - 6, delta * 2)));
            for (int i = 0; i < 5; i++) box(at - i, 25 + i, i * 2 + 1, 1, GOLD);
        }
    }

    private static int fade(int argb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 0xff) * alpha)));
        return (a << 24) | (argb & 0x00ffffff);
    }

    /**
     * GPS (Gunner's Primary Sight) optical overlay:
     * <ul>
     *   <li>Luminous red-orange ballistic reticle with open center aiming dot, horizontal lead mil-ticks,
     *       vertical ballistic stadia &amp; choke rangefinder ticks, and wide-FOV corner brackets.</li>
     *   <li>Compact bottom red-amber LED bar (LRF range, read-only loaded shell, READY/RELOAD, zoom).</li>
     *   <li>Right-side cool silver-gray fluorescent 2D dual weapon selector (Upper = LMB Primary, Lower = RMB Secondary;
     *       hold Left Alt to unlock cursor and scroll over Upper/Lower box to cycle weapons on THIS turret).</li>
     * </ul>
     */
    private void scope(float alpha) {
        boolean commander = AIM.panoramic();
        int ret = fade(commander ? GOLD : GPS_RETICLE, alpha);
        int led = fade(commander ? GOLD : GPS_LED, alpha);
        int dim = fade(commander ? 0xffa8893a : GPS_DIM, alpha);
        int vig = fade(0x22040608, alpha);
        int edge = Math.min(w, h) / 7;
        for (int i = 0; i < 5; i++) {
            int n = edge / (i + 1);
            box(0, 0, w, n, vig);
            box(0, h - n, w, n, vig);
            box(0, n, n, h - 2 * n, vig);
            box(w - n, n, n, h - 2 * n, vig);
        }
        if (alpha < 0.25f) return;

        // Subtle optical border
        g.renderOutline(2, 2, w - 4, h - 4, fade(0x7014191e, alpha));
        if (commander) g.renderOutline(4, 4, w - 8, h - 8, fade(0xb6ffcf6a, alpha));

        // ---- GPS Reticle ----
        // 1. Center precision open aiming dot (1px dot, 5px clear gap)
        box(x, y, 1, 1, ret);

        // 2. Horizontal lead stadia lines + mil lead ticks (5, 10, 15, 20 mil) + thick outer posts
        int innerGap = 6;
        int fineSpan = Math.min(72, x - 95);
        int heavySpan = Math.min(130, x - 38);
        for (int sign : new int[]{-1, 1}) {
            // Fine horizontal stadia line
            int fx0 = sign < 0 ? x - fineSpan : x + innerGap;
            box(fx0, y, fineSpan - innerGap, 1, ret);
            // Heavy outer horizontal post
            if (heavySpan > fineSpan + 4) {
                int hx0 = sign < 0 ? x - heavySpan : x + fineSpan;
                box(hx0, y - 1, heavySpan - fineSpan, 3, ret);
            }
            // Crisp vertical lead ticks along fine stadia
            for (int k = 1; k <= 4; k++) {
                int tx = x + sign * (innerGap + k * 14);
                if (Math.abs(tx - x) >= fineSpan) break;
                int th = (k % 2 == 0) ? 5 : 3;
                box(tx, y - th, 1, th * 2 + 1, ret);
            }
        }

        // 3. Vertical upper fine post + lower ballistic stadia & choke rangefinder ticks
        int upFine = Math.min(48, y - 48);
        int upHeavy = Math.min(82, y - 34);
        box(x, y - upFine, 1, upFine - innerGap, ret);
        if (upHeavy > upFine + 4) {
            box(x - 1, y - upHeavy, 3, upHeavy - upFine, ret);
        }
        int dnFine = Math.min(68, y - 62);
        box(x, y + innerGap, 1, dnFine - innerGap, ret);
        // ballistic elevation / stadiametric choke ticks below center
        int[] dropY = {14, 24, 36, 50};
        int[] dropHalfW = {12, 9, 7, 5};
        for (int i = 0; i < dropY.length; i++) {
            int dy = dropY[i];
            if (dy >= dnFine) break;
            int hw = dropHalfW[i];
            box(x - hw, y + dy, hw * 2 + 1, 1, ret);
            // Tiny downward choke end-ticks (stadiametric brackets)
            box(x - hw, y + dy, 1, 3, ret);
            box(x + hw, y + dy, 1, 3, ret);
        }

        // 4. Wide-FOV corner L-brackets (indicates 10x narrow FOV gate when in 3x wide view)
        int gateX = Math.min(96, x - 64);
        int gateY = Math.min(62, y - 54);
        int brk = 10;
        for (int sx : new int[]{-1, 1}) {
            for (int sy : new int[]{-1, 1}) {
                int cx = x + sx * gateX;
                int cy = y + sy * gateY;
                box(sx < 0 ? cx : cx - brk, cy, brk + 1, 1, dim);
                box(cx, sy < 0 ? cy : cy - brk, 1, brk + 1, dim);
            }
        }

        // ---- Top-left compact sight mode tag ----
        box(10, 34, 62, 22, fade(0xaa080a0c, alpha));
        g.renderOutline(10, 34, 62, 22, fade(0x883c2420, alpha));
        text((commander ? "CITV " : "GPS ") + MODES[AIM.channel()], 14, 38, led);
        text(AIM.zoomLabel() + "X", 14, 47, fade(WHITE, alpha));

        // ---- Compact Bottom Red-Amber LED Bar ----
        int barW = 248, barH = 20;
        int bx = x - barW / 2, by = h - 34;
        box(bx, by, barW, barH, fade(0xd407090b, alpha));
        g.renderOutline(bx, by, barW, barH, fade(0x8844221a, alpha));
        String lrfTxt = (TankSeatClient.laseTime > 0 ? "----" : p.range() > 0
                ? String.format(Locale.ROOT, "%04d", Math.round(p.range())) : "0000") + "M";
        String shellTxt = loadedShellText();
        if (shellTxt.isEmpty()) shellTxt = "----";
        String rdyTxt = p.damaged() ? "FAULT" : (loaded() ? "READY" : loadState());
        text(lrfTxt, bx + 8, by + 6, led);
        box(bx + 54, by + 4, 1, 12, fade(0x6644221a, alpha));
        center(shellTxt, bx + 108, by + 6, led);
        box(bx + 160, by + 4, 1, 12, fade(0x6644221a, alpha));
        center(rdyTxt, bx + 188, by + 6, p.damaged() ? RED : led);
        box(bx + 216, by + 4, 1, 12, fade(0x6644221a, alpha));
        right(AIM.zoomLabel() + "X", bx + barW - 6, by + 6, led);

        // ---- Right-Side Cool Silver-Gray Fluorescent 2D Dual Weapon Selector ----
        drawRightWeaponPanels(alpha);
    }

    private void drawRightWeaponPanels(float alpha) {
        int rx = w - WPN_W - WPN_MARGIN;
        int topY = y - WPN_H - WPN_GAP / 2;
        int botY = y + WPN_GAP / 2;
        boolean alt = TankSeatClient.cursorUnlocked();
        int hovered = 0;
        if (alt) {
            double mx = mc.mouseHandler.xpos() * w / Math.max(1, mc.getWindow().getScreenWidth());
            double my = mc.mouseHandler.ypos() * h / Math.max(1, mc.getWindow().getScreenHeight());
            hovered = hoveredWeaponSlot(mx, my, w, h);
        }

        drawWeaponSlotBox(rx, topY, "LMB", p.primaryWeapons(), TankSeatClient.primaryIdx(), hovered == 1, alpha);
        drawWeaponSlotBox(rx, botY, "RMB", p.secondaryWeapons(), TankSeatClient.secondaryIdx(), hovered == 2, alpha);

        int hintColor = fade(alt ? SILVER_BRIGHT : SILVER_EDGE, alpha);
        center(alt ? "滚轮切换悬停栏位" : "ALT+滚轮切换武器", rx + WPN_W / 2, botY + WPN_H + 5, hintColor);
    }

    private void drawWeaponSlotBox(int sx, int sy, String keyTag, List<TankWeaponEntry> list,
            int idx, boolean hover, float alpha) {
        int bg = fade(hover ? 0xd812202a : SILVER_BG, alpha);
        int border = fade(hover ? SILVER_BRIGHT : SILVER_EDGE, alpha);
        int glow = fade(hover ? SILVER_BRIGHT : SILVER_GLOW, alpha);
        box(sx, sy, WPN_W, WPN_H, bg);
        g.renderOutline(sx, sy, WPN_W, WPN_H, border);
        // Subtle corner accent ticks
        box(sx, sy, 8, 1, glow);
        box(sx, sy, 1, 6, glow);
        box(sx + WPN_W - 8, sy + WPN_H - 1, 8, 1, glow);
        box(sx + WPN_W - 1, sy + WPN_H - 6, 1, 6, glow);

        text(keyTag, sx + 4, sy + 3, fade(hover ? SILVER_BRIGHT : MUTED, alpha));

        TankWeaponEntry active = TurretWeaponCatalog.pick(list, idx);
        if (active == null) {
            center("NO WEAPON", sx + WPN_W / 2, sy + 19, fade(0xff52636b, alpha));
            return;
        }
        // Count badge (x2, x3...) & multi-weapon scroll dots
        if (active.count() > 1) {
            right("×" + active.count(), sx + WPN_W - 4, sy + 3, glow);
        }
        if (list.size() > 1) {
            int cur = Math.floorMod(idx, list.size());
            int dotStart = sx + WPN_W / 2 - (list.size() * 4) / 2;
            for (int i = 0; i < list.size(); i++) {
                box(dotStart + i * 5, sy + 5, 3, 2, fade(i == cur ? SILVER_BRIGHT : 0x666c8492, alpha));
            }
        }

        // 2D Cool Silver-Gray Fluorescent Side-Profile Weapon Silhouette
        drawWeaponSilhouette(sx + 8, sy + 14, WPN_W - 16, 16, active.icon(), glow, fade(0x40a4c8dc, alpha));

        // Weapon label at bottom of slot
        center(active.label(), sx + WPN_W / 2, sy + WPN_H - 11, glow);
    }

    /** Crisp 2D side-profile fluorescent cool silver-gray silhouettes for each turret weapon class. */
    private void drawWeaponSilhouette(int ox, int oy, int sw, int sh, int icon, int fg, int halo) {
        int midY = oy + sh / 2;
        switch (icon) {
            case TurretWeaponCatalog.ICON_CBC -> {
                // mantlet collar -> stepped thick breech -> bore evacuator -> tapered tube -> slotted muzzle brake
                box(ox, midY - 4, 10, 9, halo);
                box(ox + 1, midY - 3, 8, 7, fg);
                box(ox + 9, midY - 3, 26, 6, fg);
                // Bore evacuator bulge
                box(ox + 35, midY - 4, 14, 8, halo);
                box(ox + 36, midY - 3, 12, 6, fg);
                // Forward barrel tube
                box(ox + 49, midY - 2, 16, 4, fg);
                // Slotted muzzle brake
                box(ox + 65, midY - 4, 11, 8, fg);
                box(ox + 68, midY - 2, 2, 4, 0xff0a1015);
                box(ox + 72, midY - 2, 2, 4, 0xff0a1015);
            }
            case TurretWeaponCatalog.ICON_LANCE -> {
                // Light Lance: twin energy accelerator rails + glowing core slit + housing
                box(ox + 2, midY - 5, 20, 10, halo);
                box(ox + 3, midY - 4, 18, 8, fg);
                box(ox + 21, midY - 4, 46, 2, fg);
                box(ox + 21, midY + 2, 46, 2, fg);
                box(ox + 23, midY - 1, 50, 2, SILVER_BRIGHT);
                box(ox + 67, midY - 3, 7, 6, halo);
            }
            case TurretWeaponCatalog.ICON_HEAVY_AUTO -> {
                // >30mm Heavy Autocannon: receiver + recoil jacket + long barrel + flash hider
                box(ox + 4, midY - 4, 18, 8, fg);
                box(ox + 22, midY - 3, 16, 6, halo);
                box(ox + 22, midY - 2, 42, 4, fg);
                box(ox + 64, midY - 3, 9, 6, fg);
            }
            case TurretWeaponCatalog.ICON_MISSILE -> {
                // Missile Pod / Rail Launcher: twin stacked warhead tubes
                box(ox + 12, midY - 6, 40, 12, halo);
                g.renderOutline(ox + 12, midY - 6, 40, 12, fg);
                box(ox + 16, midY - 4, 34, 3, fg);
                box(ox + 50, midY - 3, 8, 1, fg);
                box(ox + 16, midY + 1, 34, 3, fg);
                box(ox + 50, midY + 2, 8, 1, fg);
            }
            case TurretWeaponCatalog.ICON_ROTARY_AUTO -> {
                // <=30mm Rotary Autocannon: motor drum + multi-barrel cluster + clamp rings
                box(ox + 6, midY - 5, 18, 10, fg);
                box(ox + 24, midY - 3, 44, 1, fg);
                box(ox + 24, midY, 46, 1, fg);
                box(ox + 24, midY + 3, 44, 1, fg);
                box(ox + 38, midY - 4, 3, 9, halo);
                box(ox + 56, midY - 4, 3, 9, halo);
            }
            case TurretWeaponCatalog.ICON_FLAME -> {
                // Flamethrower: pressurized cylinder + nozzle wand + igniter pilot
                box(ox + 6, midY - 4, 22, 8, halo);
                g.renderOutline(ox + 6, midY - 4, 22, 8, fg);
                box(ox + 28, midY - 2, 32, 4, fg);
                box(ox + 60, midY - 3, 8, 6, fg);
                box(ox + 69, midY - 1, 4, 2, SILVER_BRIGHT);
            }
            default -> {
                // 12.7mm HMG: receiver + ammo box + slender heavy barrel
                box(ox + 8, midY - 3, 22, 6, fg);
                box(ox + 14, midY + 3, 10, 4, halo);
                box(ox + 30, midY - 2, 36, 3, fg);
                box(ox + 66, midY - 3, 5, 5, fg);
            }
        }
    }

    private String loadedShellText() {
        if (p.loadedShell() != null && !p.loadedShell().isEmpty()) {
            return p.loadedShell();
        }
        int idx = p.chamber() == 0 ? p.selected() : p.chamber();
        return idx > 0 && idx < AMMO.length ? AMMO[idx] : "";
    }

    private String laser() {
        return "LRF " + (TankSeatClient.laseTime > 0 ? "...." : p.range() > 0
                ? String.format(Locale.ROOT, "%04d", Math.round(p.range())) : "----") + " M";
    }

    private boolean loaded() {
        if ("EMPTY".equals(p.loadedShell())) return false;
        return (p.chamber() != 0 && p.progress() >= .999f) || (p.caliber() == 0 && !p.primaryWeapons().isEmpty());
    }

    private String loadState() {
        if (p.damaged()) return "OFF";
        if ("EMPTY".equals(p.loadedShell())) return "EMPTY";
        if (p.horizontalCannon()) return "LINK";
        if (loaded()) return "RDY";
        return p.reloadSeconds() > 0 ? String.format(Locale.ROOT, "%.1f s", p.reloadSeconds()) : "RDY";
    }

    private static String three(int val) { return val < 10 ? "00" + val : val < 100 ? "0" + val : Integer.toString(val); }
    private void bar(int a, int b, int width, int height, float fill, int ink) {
        box(a, b, width, height, 0xff324044);
        box(a, b, Math.round(width * Math.min(1, Math.max(0, fill))), height, ink);
    }
    private void rotate(int a, int b, float degrees) {
        g.pose().pushPose();
        g.pose().translate(a, b, 0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(degrees));
    }
    private void frame(int a, int b, int width, int height, int ink) {
        box(a, b, width, height, PANEL);
        g.renderOutline(a, b, width, height, LINE);
        box(a, b, 12, 1, ink);
        box(a, b, 1, 6, ink);
    }
    private void circle(int a, int b, int radius, int ink) {
        for (int i = 0; i <= radius * .72; i++) {
            int j = (int)Math.round(Math.sqrt(radius * radius - i * i));
            for (int dx = -1; dx <= 1; dx += 2) for (int dy = -1; dy <= 1; dy += 2) {
                box(a + i * dx, b + j * dy, 1, 1, ink);
                box(a + j * dx, b + i * dy, 1, 1, ink);
            }
        }
    }
    private void badge(String text, int a, int b, int ink) {
        int width = mc.font.width(text);
        box(a - width / 2 - 5, b - 3, width + 10, 14, PANEL);
        center(text, a, b, ink);
    }
    private void text(String text, int a, int b, int ink) { g.drawString(mc.font, text, a, b, ink, true); }
    private void center(String text, int a, int b, int ink) { text(text, a - mc.font.width(text) / 2, b, ink); }
    private void right(String text, int a, int b, int ink) { text(text, a - mc.font.width(text), b, ink); }
    private void box(int a, int b, int width, int height, int ink) {
        if (width > 0 && height > 0) g.fill(a, b, a + width, b + height, ink);
    }
}
