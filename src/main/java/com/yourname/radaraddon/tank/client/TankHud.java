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

import com.mojang.blaze3d.systems.RenderSystem;
import java.util.List;
import java.util.Locale;

import static com.yourname.radaraddon.tank.client.TankSeatClient.AIM;

/** The projected bore comes from the server, never the mouse vector. All sizes below are scaled GUI pixels. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class TankHud {
    private static final int PANEL = 0xcc10161b, LINE = 0xa379908c, GREEN = 0xff3ce87a, AMBER = 0xfff5a623;
    private static final int RED = 0xffe84545, WHITE = 0xfff4fbf9, MUTED = 0xffa8bcb9, GOLD = 0xffffcf6a;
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
        if (TankSeatClient.impact != null) impact(TankSeatClient.impact);
        else if (blend < 0.55) reticles();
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
        int[] ring = project(mc.gameRenderer.getMainCamera().getPosition().add(desired.scale(1200)));
        int rx = ring[0], ry = ring[1];
        if (!AIM.scoped() || AIM.independent()) {
            if (ring[2] == 0) {
                center("○", rx, ry - 4, 0xccffffff);
            } else {
                circle(rx, ry, 12, 0xedffffff);
                box(rx, ry, 1, 1, 0xe0ffffff);
            }
        }
        if (hasAnyMainWeapon() && p.bore().lengthSqr() > .9) {
            Vec3 muzzle = p.muzzle().add(TankSeatClient.renderOffset(mc.getFrameTime()));
            int[] point = project(muzzle.add(p.bore().scale(p.range() > 0 ? p.range() : 1200)));
            int bx = Math.max(7,Math.min(w-7,point[0])), by=Math.max(7,Math.min(h-7,point[1]));
            int ink = p.damaged() ? RED : point[2]!=0 && Math.hypot(rx-bx,ry-by)<=6 ? GREEN : AMBER;
            if (point[2] != 0) {
                circle(bx, by, 5, 0x88040c0a);
                circle(bx, by, 4, ink);
                box(bx, by, 1, 1, ink);
            } else if (!AIM.panoramic()) {
                circle(bx,by,4,ink);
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

    private static final int[] SEGMENTS = {63,6,91,79,102,109,125,7,127,111};
    private static final net.minecraft.resources.ResourceLocation MASK =
            new net.minecraft.resources.ResourceLocation("radaraddon","textures/gui/tank_optic_mask.png");
    private static final net.minecraft.resources.ResourceLocation SIGHT =
            new net.minecraft.resources.ResourceLocation("radaraddon","textures/gui/tank_reticle.png");

    private void scope(float alpha) {
        com.yourname.radaraddon.client.eo.FlightPhotoRecognition.draw(g,mc,w,h,alpha,mc.gameRenderer.getMainCamera().getPosition());
        Vec3 track = TankSeatClient.trackPoint();
        if (track != null) {
            int[] pt = project(track);
            if (pt[2] != 0) {
                g.renderOutline(pt[0]-17,pt[1]-17,34,34,fade(0xcc4dff7a,alpha));
                text("PT",pt[0]+18,pt[1]-17,fade(GREEN,alpha));
            }
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShaderColor(1,1,1,alpha);
        int diameter = Math.max(w, h);
        g.blit(MASK,x-diameter/2,y-diameter/2,diameter,diameter,0,0,512,512,512,512);
        int halfWidth=Math.round(Math.min(w*.18f,h*.325f));
        int halfHeight=Math.round(halfWidth*7f/22f);
        g.blit(SIGHT,x-halfWidth,y-halfHeight,2*halfWidth,2*halfHeight,0,0,880,280,880,280);
        RenderSystem.setShaderColor(1,1,1,1);
        RenderSystem.disableBlend();
        int readout = Math.min(h-38, h*80/100);
        int distance = Math.min(9999, Math.round((float)p.range()));
        int green = fade(0xff4dff7a,alpha);
        for (int i=0; i<4; ++i) {
            digit(x+17-i*15,readout,p.range()>0 ? SEGMENTS[distance%10] : 64,green,alpha);
            distance /= 10;
        }
        if (p.range()>0) g.renderOutline(x-46,readout-12,9,9,green);
        center((AIM.panoramic()?"CITV ":"GPS ")+MODES[AIM.channel()]+"   "+AIM.zoomLabel()+"×   "+loadedShellText()+"   "+loadState(),
                x,readout+23,fade(SILVER_BRIGHT,alpha));
        drawRightWeaponPanels(alpha);
    }

    private void digit(int a,int b,int bits,int color,float alpha) {
        for(int i=0;i<7;i++) {
            if((bits & (1<<i))==0)continue;
            boolean bar=i==0||i==3||i==6;
            int left=a+(i==1||i==2?10:0);
            int top=b+(i==3?16:i==2||i==4||i==6?8:0);
            int width=bar?11:1, height=bar?1:9;
            box(left-1,top-1,width+2,height+2,fade(0x304dff7a,alpha));
            box(left,top,width,height,color);
        }
    }

    private void impact(Vec3 hit) {
        int[] pt=project(hit);
        int color=TankSeatClient.beyond?AMBER:GREEN;
        if(pt[2]!=0) {
            box(pt[0]-4,pt[1],9,1,color);
            box(pt[0],pt[1]-4,1,9,color);
        }
        if(TankSeatClient.beyond) badge("超出射程",x,y+28,AMBER);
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

        int hintColor = fade(alt ? SILVER_BRIGHT : SILVER_GLOW, alpha);
        center(alt ? "滚轮浏览 · 点击勾选" : "ALT 选择编组", rx + WPN_W / 2, botY + WPN_H + 5, hintColor);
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
        boolean lower="RMB".equals(keyTag);
        if (TankSeatClient.selected(lower,idx)) text("✓",sx+23,sy+3,glow);
        if (active.count() > 1) {
            right("×" + active.count(), sx + WPN_W - 4, sy + 3, glow);
        }
        if (list.size() > 1) {
            int cur = Math.floorMod(idx, list.size());
            int dotStart = sx + WPN_W / 2 - (list.size() * 4) / 2;
            for (int i = 0; i < list.size(); i++) {
                box(dotStart + i * 4, sy + 5, 3, i==cur?4:2, fade(TankSeatClient.selected(lower,i) ? SILVER_BRIGHT : 0x99567b91, alpha));
            }
        }

        // 2D Cool Silver-Gray Fluorescent Side-Profile Weapon Silhouette
        com.yourname.radaraddon.client.screen.TankWeaponBlueprintCache.draw(g,active.key(),sx+6,sy+12,WPN_W-12,19);

        // Weapon label at bottom of slot
        center(active.label(), sx + WPN_W / 2, sy + WPN_H - 11, glow);
    }

    private String loadedShellText() {
        if (p.loadedShell() != null && !p.loadedShell().isEmpty()) {
            return p.loadedShell();
        }
        if (!p.primaryWeapons().isEmpty()) return "";
        int idx = p.chamber();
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
        if (p.coolingPercent()>0) return "过热冷却 "+(100-p.coolingPercent())+"%";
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
