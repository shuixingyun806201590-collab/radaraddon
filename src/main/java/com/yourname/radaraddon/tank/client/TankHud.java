package com.yourname.radaraddon.tank.client;

import com.mojang.math.Axis;
import com.yourname.radaraddon.client.hmd.HudWorldProjector;
import com.yourname.radaraddon.tank.TankStatePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Locale;

import static com.yourname.radaraddon.tank.client.TankSeatClient.AIM;

/** The projected bore comes from the server, never the mouse vector. All sizes below are scaled GUI pixels. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TankHud {
    private static final int PANEL = 0xcc10161b, LINE = 0xa379908c, GREEN = 0xff3ce87a, AMBER = 0xfff5a623;
    private static final int RED = 0xffe84545, WHITE = 0xfff4fbf9, MUTED = 0xffa8bcb9, GOLD = 0xffffcf6a;
    private static final String[] AMMO = {"----", "APFSDS", "HEAT", "HE", "ATGM"};
    private static final String[] MODES = {"DAY", "WHOT", "BHOT"};
    private static final String[] GEARS = {"R2", "R1", "N", "D1", "D2", "D3"};
    private static final VanillaGuiOverlay[] HIDE = {VanillaGuiOverlay.CROSSHAIR, VanillaGuiOverlay.HOTBAR,
            VanillaGuiOverlay.ITEM_NAME, VanillaGuiOverlay.EXPERIENCE_BAR, VanillaGuiOverlay.JUMP_BAR,
            VanillaGuiOverlay.MOUNT_HEALTH, VanillaGuiOverlay.RECORD_OVERLAY};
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

    private TankHud(GuiGraphics graphics, TankStatePacket packet) {
        g = graphics;
        p = packet;
        w = g.guiWidth();
        h = g.guiHeight();
        x = w / 2;
        y = h / 2;
        desired = Vec3.directionFromRotation(AIM.pitch(), AIM.yaw());
        ready = TankAim.ready(desired.dot(p.bore()), p.chamber(), p.progress(), p.damaged(), p.limited());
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

    private void draw() {
        double blend = TankSeatClient.scopeBlend();
        if (blend < 0.85) {
            drive();
            weapons();
            if (h > 260 && blend < 0.15) center("按住/短按 " + TankKeys.SIGHT.label() + " 瞄准   " + TankKeys.LASE.label() + " 测距   "
                    + (p.hasPanorama() ? TankKeys.PANORAMA.label() + " 周视   " : "") + "长按 " + TankKeys.EXIT.label() + " 离座",
                    x, h - 11, MUTED);
        }
        if (blend > 0.04) scope((float) blend);
        compass();
        reticles();
        if (TankSeatClient.messageTime > 0) badge(TankSeatClient.message, x, 35, GOLD);
        else if (!AIM.scoped() && TankSeatClient.inspectionTime > 0) {
            String systems = "行走部件 " + p.wheels() + "   主炮 " + (p.caliber() > 0 ? p.caliber() + " mm" : p.horizontalCannon() ? "水平联动" : "搜索中")
                    + (p.hasPanorama() ? "   周视已连接" : "");
            badge(systems, x, 35, p.caliber() > 0 || p.horizontalCannon() ? GREEN : AMBER);
        }
        float exit = TankKeys.exitProgress();
        if (exit > .28f) {
            badge("正在离座", x, y - 37, AMBER);
            bar(x - 28, y - 26, 56, 2, exit, AMBER);
        }
        if (p.damaged() || p.limited() || (p.caliber() == 0 && !p.horizontalCannon())) {
            String warning = p.damaged() ? "火控受损" : p.caliber() == 0 ? "主炮离线" : "LIMIT";
            badge(warning, x, y - 22, p.limited() && !p.damaged() ? AMBER : RED);
        }
    }

    private void reticles() {
        int[] ring = AIM.independent() ? project(mc.gameRenderer.getMainCamera().getPosition().add(desired.scale(1200)))
                : new int[]{x, y, 1};
        int rx = ring[0], ry = ring[1];
        if (!AIM.scoped() || AIM.independent()) {
            if (ring[2] == 0) center("◎", rx, ry - 4, WHITE);
            else {
                circle(rx, ry, 12, 0xcc09120d);
                circle(rx, ry, 11, WHITE);
            }
        }
        if ((p.caliber() != 0 || p.horizontalCannon()) && p.bore().lengthSqr() > .9) {
            Vec3 muzzle = p.muzzle().add(TankSeatClient.renderOffset(mc.getFrameTime()));
            int[] point = project(muzzle.add(p.bore().scale(p.range() > 0 ? p.range() : 1200)));
            int bx = point[0], by = point[1], ink = p.damaged() ? RED : GREEN;
            if (point[2] != 0) {
                box(bx - 5, by - 1, 11, 3, 0xb5081212);
                box(bx - 1, by - 5, 3, 11, 0xb5081212);
                box(bx - 4, by, 9, 1, ink);
                box(bx, by - 4, 1, 9, ink);
            } else if (!AIM.panoramic()) center("✚", bx, by - 4, ink);
        }
        if (ring[2] != 0) box(rx - 1, ry - 1, 3, 3, ready ? GREEN : WHITE);
        if (!AIM.scoped()) {
            if (ready && !AIM.independent()) center("READY", x, y + 17, GREEN);
            if (p.range() != 0 || TankSeatClient.laseTime > 0) badge(laser(), x, y + 30, WHITE);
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
        text(p.damaged() || p.caliber() == 0 ? "STAB OFF" : "STAB ON", 63, t + 39, p.damaged() || p.caliber() == 0 ? RED : GREEN);
    }

    private void weapons() {
        int a = w - 182, b = h - 71;
        frame(a, b, 176, 55, GREEN);
        text(p.horizontalCannon() ? "水平联动" : p.caliber() == 0 ? "OFF" : p.caliber() + " mm", a + 6, b + 5, WHITE);
        center(loadState(), a + 87, b + 5, loaded() ? GREEN : AMBER);
        bar(a + 6, b + 16, 164, 2, p.progress(), GREEN);
        for (int i = 1; i <= 4; i++) {
            boolean live = TankAim.accepts(p.caliber(), i), chamber = live && p.chamber() == i;
            boolean next = live && p.selected() == i && !chamber;
            int col = a + 6 + (i - 1) * 42, ink = !live ? 0xff526361 : chamber ? GREEN : next ? GOLD : MUTED;
            box(col, b + 21, 38, 18, chamber ? 0x603ce87a : 0x65060d10);
            text(Integer.toString(i), col + 2, b + 22, ink);
            if (chamber || next) right(chamber ? "膛内" : "预选", col + 36, b + 22, ink);
            center(AMMO[i], col + 19, b + 31, ink);
            if (chamber || next) box(col, b + 40, 38, 1, ink);
        }
        text(p.hasSecondary() ? "副武器" : "无副武器", a + 6, b + 44, MUTED);
        if (p.hasSecondary()) bar(a + 46, b + 46, 124, 4, p.heat(), p.heat() > .85 ? RED : AMBER);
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

    private void scope(float alpha) {
        boolean commander = AIM.panoramic();
        int ink = fade(commander ? GOLD : GREEN, alpha);
        int vig = fade(0x18040c10, alpha);
        int edge = Math.min(w, h) / 8;
        for (int i = 0; i < 5; i++) {
            int n = edge / (i + 1);
            box(0, 0, w, n, vig);
            box(0, h - n, w, n, vig);
            box(0, n, n, h - 2 * n, vig);
            box(w - n, n, n, h - 2 * n, vig);
        }
        if (alpha < 0.25f) return;
        if (commander) g.renderOutline(3, 3, w - 6, h - 6, 0xb6ffcf6a);
        frame(9, 36, 55, 29, ink);
        text(commander ? "CITV" : "GUN", 15, 42, ink);
        text(AIM.zoomLabel() + "X", 15, 53, WHITE);
        right(MODES[AIM.channel()], 59, 53, WHITE);
        frame(w - 79, 36, 70, 29, ink);
        center(AMMO[Math.max(0, Math.min(4, p.chamber() == 0 ? p.selected() : p.chamber()))], w - 44, 42, WHITE);
        center(loadState(), w - 44, 53, loaded() ? GREEN : AMBER);
        int width = Math.min(88, x - 26), height = Math.min(57, y - 54);
        double pixelsPerMil = y / Math.tan(Math.toRadians(HudWorldProjector.worldFovDeg()) / 2) * .001;
        double spacing = pixelsPerMil;
        for (int step : new int[]{1, 2, 5, 10, 20, 50, 100}) {
            spacing = pixelsPerMil * step;
            if (spacing >= 3) break;
        }
        if (!Double.isFinite(spacing) || spacing < 1) spacing = 4;
        for (int sign : new int[]{-1, 1}) {
            int begin = sign < 0 ? x - width : x + 8;
            box(begin, y - 1, width - 7, 3, 0x8703080b);
            box(begin, y, width - 7, 1, ink);
            int top = sign < 0 ? y - height : y + 8;
            box(x - 1, top, 3, height - 7, 0x8703080b);
            box(x, top, 1, height - 7, ink);
            for (int i = 1; i * spacing < width; ++i) {
                int d = (int)Math.round(i * spacing);
                if (d < 8) continue;
                int length = i % 5 == 0 ? 5 : 2;
                box(x + sign * d, y - length, 1, 2 * length + 1, ink);
                if (d < height) box(x - length, y + sign * d, 2 * length + 1, 1, ink);
            }
        }
        int bottom = h - 46;
        frame(x - 87, bottom, 174, 22, ink);
        center(laser(), x - 42, bottom + 7, p.range() < 0 ? AMBER : WHITE);
        box(x - 3, bottom + 5, 1, 12, LINE);
        center(String.format(Locale.ROOT, "LEAD %+.1f MIL", p.lead()), x + 40, bottom + 7, WHITE);
        center(commander ? TankKeys.DESIGNATE.label() + " 主炮转向观察点" :
                TankKeys.CHANNEL.label() + " 通道   " + TankKeys.ZOOM.label() + " 倍率   " + TankKeys.LASE.label() + " 测距", x, h - 18, ink);
    }

    private String laser() {
        return "LRF " + (TankSeatClient.laseTime > 0 ? "...." : p.range() > 0
                ? String.format(Locale.ROOT, "%04d", Math.round(p.range())) : "----") + " M";
    }

    private boolean loaded() { return p.chamber() != 0 && p.progress() >= .999f; }
    private String loadState() {
        if (p.damaged()) return "OFF";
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
