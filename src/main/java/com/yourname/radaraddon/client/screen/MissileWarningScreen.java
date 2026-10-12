package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aps.ApsMode;
import com.yourname.radaraddon.block.entity.MissileWarningBlockEntity;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.menu.MissileWarningMenu;
import com.yourname.radaraddon.network.MissileWarningApsModePacket;
import com.yourname.radaraddon.network.MissileWarningEngagePacket;
import com.yourname.radaraddon.network.MissileWarningRadiusPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.TogglePowerPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.yourname.radaraddon.block.entity.MissileWarningTrack;

/**
 * ECS 反导交战站：GPS 态势图 + 点选拦截（第一次选中，第二次发射）。
 */
public class MissileWarningScreen extends AbstractContainerScreen<MissileWarningMenu> {

    public List<MissileWarningTrack> lastReceivedTracks = new ArrayList<>();
    public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
    public int lastReceivedRadius = 1000;
    public int lastApsMode = ApsMode.AUTO.ordinal();
    public boolean lastVsEngage;
    public int lastReadyRounds = 0;
    public int lastReadyCells = 0;
    public boolean lastPowered = true;

    private int selectedIndex = -1;
    private UUID selectedId;
    private int scrollOffset = 0;
    private Button modeBtn;
    private Button vsBtn;

    private final WorldMapView mapView = new WorldMapView();
    private boolean mapCentered;
    private boolean followOwn = true;
    private boolean mapDragging;
    private int mapDragPx;

    public MissileWarningScreen(MissileWarningMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 560;
        this.imageHeight = 320;
    }

    public MissileWarningMenu getMenu() { return this.menu; }

    private int mapW() {
        return Math.max(220, this.imageWidth - 210);
    }

    private int mapH() {
        return Math.max(160, this.imageHeight - 92);
    }

    private int mapX() { return this.leftPos + 8; }
    private int mapY() { return this.topPos + 36; }
    private int sideX() { return mapX() + mapW() + 10; }
    private int sideW() { return this.leftPos + this.imageWidth - 8 - sideX(); }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.94f, 560, 320);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        WorldMapEngine.INSTANCE.mapOpen = true;

        int by = this.topPos + imageHeight - 26;
        int x = this.leftPos + 8;

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(x, by, 44, 18,
                Component.literal("PWR"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(
                        new TogglePowerPacket(menu.getBlockPos(), !lastPowered))));

        this.addRenderableWidget(new RadarGuiTheme.SelectableButton(x + 48, by, 42, 18,
                Component.literal("500"),
                btn -> {
                    lastReceivedRadius = 500;
                    RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningRadiusPacket(menu.getBlockPos(), 500));
                }, () -> lastReceivedRadius == 500));

        this.addRenderableWidget(new RadarGuiTheme.SelectableButton(x + 94, by, 48, 18,
                Component.literal("1000"),
                btn -> {
                    lastReceivedRadius = 1000;
                    RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningRadiusPacket(menu.getBlockPos(), 1000));
                }, () -> lastReceivedRadius == 1000));

        this.addRenderableWidget(new RadarGuiTheme.SelectableButton(x + 146, by, 48, 18,
                Component.literal("3000"),
                btn -> {
                    lastReceivedRadius = 3000;
                    RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningRadiusPacket(menu.getBlockPos(), 3000));
                }, () -> lastReceivedRadius == 3000));

        modeBtn = this.addRenderableWidget(new RadarGuiTheme.StyledButton(x + 204, by, 56, 18,
                Component.literal(ApsMode.fromOrdinal(lastApsMode).label()),
                btn -> {
                    ApsMode next = ApsMode.fromOrdinal(lastApsMode).next();
                    lastApsMode = next.ordinal();
                    btn.setMessage(Component.literal(next.label()));
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new MissileWarningApsModePacket(menu.getBlockPos(), next.ordinal()));
                }));

        vsBtn = this.addRenderableWidget(new RadarGuiTheme.SelectableButton(x + 266, by, 78, 18,
                vsLabel(),
                btn -> {
                    lastVsEngage = !lastVsEngage;
                    btn.setMessage(vsLabel());
                    RadarAddonNetwork.INSTANCE.sendToServer(new MissileWarningApsModePacket(
                            menu.getBlockPos(),
                            lastVsEngage ? MissileWarningApsModePacket.CIWS_VS_ON
                                    : MissileWarningApsModePacket.CIWS_VS_OFF));
                }, () -> lastVsEngage));

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(x + 350, by, 64, 18,
                Component.literal("ENGAGE"),
                btn -> fireSelected()));

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    }

    private Component vsLabel() {
        return Component.literal(lastVsEngage ? "CIWS VS ON" : "CIWS VS OFF");
    }

    @Override
    public void removed() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

    private void fireSelected() {
        if (selectedIndex < 0 || selectedIndex >= lastReceivedTracks.size()) return;
        var t = lastReceivedTracks.get(selectedIndex);
        if (ownIcpt(t)) return;
        RadarAddonNetwork.INSTANCE.sendToServer(
                new MissileWarningEngagePacket(menu.getBlockPos(), t.id()));
    }

    private Vec3 radarPos() {
        return lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
    }

    private void ensureMapCentered() {
        Vec3 o = radarPos();
        int w = mapW();
        if (!mapCentered || followOwn) {
            mapView.center(o.x, o.z);
            mapView.pxPerBlock = Math.max(0.04, w / (double) Math.max(400, lastReceivedRadius * 2));
            mapCentered = true;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        RadarWorkstationUi.drawMilFrame(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);

        boolean alert = hasHostileTracks();
        long blink = System.currentTimeMillis() / 280;
        int titleCol = alert && (blink % 2 == 0) ? RadarWorkstationUi.MIL_WARN : RadarWorkstationUi.MIL_PHOS;
        g.drawString(this.font, "ECS  PAC-3/MSE  ENGAGEMENT CONTROL",
                this.leftPos + 10, this.topPos + 5, titleCol, false);

        RadarGuiTheme.drawLamp(g, this.leftPos + imageWidth - 36, this.topPos + 5, 5,
                lastPowered ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, lastPowered);
        RadarGuiTheme.drawLamp(g, this.leftPos + imageWidth - 22, this.topPos + 5, 5,
                RadarWorkstationUi.MIL_WARN, alert);

        if (!VS2ReflectionHelper.isVS2Present()) {
            g.drawCenteredString(this.font, "NO VS2", this.leftPos + imageWidth / 2, this.topPos + 20,
                    RadarWorkstationUi.MIL_WARN);
        }

        if (modeBtn != null) {
            modeBtn.setMessage(Component.literal(ApsMode.fromOrdinal(lastApsMode).label()));
        }
        if (vsBtn != null) {
            vsBtn.setMessage(vsLabel());
        }

        drawStatusStrip(g);
        drawGpsMap(g, mouseX, mouseY);
        drawTrackTable(g);
        drawLauncherPanel(g);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawStatusStrip(GuiGraphics g) {
        int x = this.leftPos + 8;
        int y = this.topPos + 18;
        int w = this.imageWidth - 16;
        g.fill(x, y, x + w, y + 14, 0xFF061208);
        String mode = ApsMode.fromOrdinal(lastApsMode).label();
        int threats = 0;
        int icpt = 0;
        for (var t : lastReceivedTracks) {
            if (ownIcpt(t)) {
                icpt++;
            } else {
                threats++;
            }
        }
        String line = String.format("MODE %s   CIWS AIR 125m  VS %s   LS %d / %d RDY   TK %d   APS %d   RNG %dm   CLICK=SEL  2nd=FIRE",
                mode, lastVsEngage ? "ON" : "OFF", lastReadyCells, lastReadyRounds, threats, icpt, lastReceivedRadius);
        g.drawString(this.font, line, x + 4, y + 3, RadarWorkstationUi.MIL_TEXT, false);
    }

    private void drawGpsMap(GuiGraphics g, int mouseX, int mouseY) {
        int rx = mapX();
        int ry = mapY();
        int mw = mapW();
        int mh = mapH() - 58;
        RadarWorkstationUi.drawGroupBox(g, this.font, rx - 2, ry - 12, mw + 4, mh + 16, "SA / GPS");
        ensureMapCentered();
        WorldMapEngine.INSTANCE.mapOpen = true;
        g.enableScissor(rx, ry, rx + mw, ry + mh);
        WorldMapApi.paint(g, rx, ry, mw, mh, mapView, mouseX, mouseY);
        drawOwn(g, rx, ry, mw, mh);
        drawOwnInterceptors(g, rx, ry, mw, mh);
        drawTracksOnMap(g, rx, ry, mw, mh);
        g.disableScissor();
        g.drawString(this.font, "滚轮缩放  拖动平移  点一次选中  再点发射",
                rx + 4, ry + mh - 11, RadarWorkstationUi.MIL_MUTED, false);
    }

    private void drawOwn(GuiGraphics g, int x, int y, int w, int h) {
        Vec3 o = radarPos();
        int[] s = mapView.worldToScreen(o.x, o.z, x, y, w, h);
        int cx = s[0], cy = s[1];
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, RadarWorkstationUi.MIL_PHOS);
        g.drawString(this.font, "OWN", cx + 4, cy - 10, RadarWorkstationUi.MIL_MUTED, false);
        int rPx = (int) Math.round(lastReceivedRadius * mapView.pxPerBlock);
        if (rPx > 8 && rPx < Math.max(w, h)) {
            RadarGuiTheme.drawCircle(g, cx, cy, rPx, 0x443CFF6A);
        }
    }

    private void drawOwnInterceptors(GuiGraphics g, int x, int y, int w, int h) {
        for (var t : lastReceivedTracks) {
            if (!ownIcpt(t)) {
                continue;
            }
            int[] s = mapView.worldToScreen(t.pos().x, t.pos().z, x, y, w, h);
            int px = s[0], py = s[1];
            if (px < x - 20 || py < y - 20 || px > x + w + 20 || py > y + h + 20) {
                continue;
            }
            int col = RadarWorkstationUi.MIL_PHOS;
            g.fill(px - 1, py - 4, px + 2, py + 5, col);
            g.fill(px - 4, py - 1, px + 5, py + 2, col);
            Vec3 vel = t.vel();
            double sp = vel.horizontalDistance();
            if (sp > 0.01) {
                double leadM = Math.min(140.0, Math.max(18.0, sp * 20.0 * 1.8));
                int[] e = mapView.worldToScreen(t.pos().x + vel.x / sp * leadM,
                        t.pos().z + vel.z / sp * leadM, x, y, w, h);
                drawLine(g, px, py, e[0], e[1], col);
            }
            int spd = (int) Math.round(t.vel().length() * 20.0);
            String tti = t.ttiSec() < 0 ? "--" : String.format("%.0fs", t.ttiSec());
            g.drawString(this.font, String.format("APS %dm/s %s", spd, tti),
                    px + 6, py - 12, col, false);
        }
    }

    private void drawTracksOnMap(GuiGraphics g, int x, int y, int w, int h) {
        for (int i = 0; i < lastReceivedTracks.size(); i++) {
            var t = lastReceivedTracks.get(i);
            if (ownIcpt(t)) {
                continue;
            }
            int[] s = mapView.worldToScreen(t.pos().x, t.pos().z, x, y, w, h);
            int px = s[0], py = s[1];
            if (px < x - 20 || py < y - 20 || px > x + w + 20 || py > y + h + 20) continue;
            int col = trackColor(t);
            boolean sel = i == selectedIndex || (selectedId != null && selectedId.equals(t.id()));
            if (sel) {
                g.fill(px - 7, py - 7, px + 8, py - 6, 0xFFFFEE66);
                g.fill(px - 7, py + 6, px + 8, py + 7, 0xFFFFEE66);
                g.fill(px - 7, py - 7, px - 6, py + 7, 0xFFFFEE66);
                g.fill(px + 6, py - 7, px + 7, py + 7, 0xFFFFEE66);
            }
            g.fill(px - 2, py - 3, px + 3, py + 3, col);
            g.fill(px - 3, py + 1, px + 4, py + 3, col);

            Vec3 vel = t.vel();
            double sp = vel.horizontalDistance();
            if (sp > 0.01) {
                double leadM = Math.min(180.0, Math.max(24.0, sp * 20.0 * 2.5));
                double nx = vel.x / sp;
                double nz = vel.z / sp;
                int[] e = mapView.worldToScreen(t.pos().x + nx * leadM, t.pos().z + nz * leadM, x, y, w, h);
                drawLine(g, px, py, e[0], e[1], col);
            }
            int spd = (int) Math.round(t.vel().length() * 20.0);
            String tti = t.ttiSec() < 0 ? "--" : String.format("%.0fs", t.ttiSec());
            String lab = String.format("%s  %dm/s  %s", truncate(t.type(), 7), spd, tti);
            g.drawString(this.font, lab, px + 6, py - 12, col, false);
        }
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        int x = x0, y = y0;
        int n = 0;
        while (n++ < 256) {
            g.fill(x, y, x + 1, y + 1, col);
            if (x == x1 && y == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x += sx;
            }
            if (e2 < dx) {
                err += dx;
                y += sy;
            }
        }
    }

    private void drawTrackTable(GuiGraphics g) {
        int listX = sideX();
        int listY = this.topPos + 38;
        int listW = sideW();
        int listH = mapH() - 72;
        RadarWorkstationUi.drawGroupBox(g, this.font, listX - 2, listY - 12, listW + 4, listH + 16, "TRACK FILE");
        g.fill(listX, listY, listX + listW, listY + listH, 0xFF040A06);

        g.drawString(this.font, "TYPE  RNG  TTI  SPD  ENG", listX + 4, listY + 3,
                RadarWorkstationUi.MIL_MUTED, false);
        g.fill(listX + 2, listY + 12, listX + listW - 2, listY + 13, 0x443CFF6A);

        if (lastReceivedTracks.isEmpty()) {
            g.drawCenteredString(this.font, "NO HOSTILE", listX + listW / 2, listY + listH / 2,
                    RadarWorkstationUi.MIL_MUTED);
            return;
        }

        int lineH = 12;
        int maxLines = Math.max(4, (listH - 18) / lineH);
        for (int i = 0; i < maxLines; i++) {
            int idx = i + scrollOffset;
            if (idx >= lastReceivedTracks.size()) break;
            var t = lastReceivedTracks.get(idx);
            int rowY = listY + 16 + i * lineH;
            if (idx == selectedIndex) {
                g.fill(listX + 1, rowY - 1, listX + listW - 1, rowY + lineH - 1, 0x443CFF6A);
            }
            String eng = engLabel(t.engStatus());
            String tti = t.ttiSec() < 0 ? "--" : String.format("%.0fs", t.ttiSec());
            int spd = (int) Math.round(t.vel().length() * 20.0);
            String line = String.format("%-5s %4.0f %4s %3d %s",
                    truncate(t.type(), 5), t.distance(), tti, spd, eng);
            g.drawString(this.font, line, listX + 4, rowY, trackColor(t), false);
        }
    }

    private void drawLauncherPanel(GuiGraphics g) {
        int x = sideX();
        int y = this.topPos + imageHeight - 78;
        int w = sideW();
        RadarWorkstationUi.drawGroupBox(g, this.font, x - 2, y - 12, w + 4, 58, "LS / INTERCEPTOR");

        ApsMode mode = ApsMode.fromOrdinal(lastApsMode);
        String advice = switch (mode) {
            case OFF -> "交战关闭 — 仅告警";
            case SEMI -> "半自动 — 地图点一次选中，再点同一目标发射";
            case AUTO -> "全自动 — 敌方来袭本舰即分配；友军/本舰弹不拦";
        };
        g.drawString(this.font, advice, x + 4, y + 2, RadarWorkstationUi.MIL_TEXT, false);
        g.drawString(this.font, lastVsEngage
                        ? "近防炮：飞机 125m + 非本队 TAOV AI 舰体"
                        : "近防炮：只拦飞机 125m（CIWS VS 可开舰体）",
                x + 4, y + 14, RadarWorkstationUi.MIL_MUTED, false);
        int icpt = 0;
        for (var t : lastReceivedTracks) {
            if (ownIcpt(t)) {
                icpt++;
            }
        }
        g.drawString(this.font, String.format("VLS %d   MSE %d   IN FLT %d   FUSE 8m",
                lastReadyCells, lastReadyRounds, icpt), x + 4, y + 26, RadarWorkstationUi.MIL_MUTED, false);

        int barX = x + 4;
        int barY = y + 40;
        int barW = Math.max(40, w - 12);
        g.fill(barX, barY, barX + barW, barY + 10, 0xFF0A120E);
        int fill = lastReadyRounds <= 0 ? 0 : Math.min(barW, 6 + lastReadyRounds * 8);
        int fillCol = lastReadyRounds > 0 ? 0xAA3CFF6A : 0x88FF5533;
        g.fill(barX, barY, barX + fill, barY + 10, fillCol);
        g.drawString(this.font, "MAG", barX + 2, barY + 1, 0xFF041008, false);
    }

    private int pickTrackAt(double mx, double my) {
        int rx = mapX(), ry = mapY(), mw = mapW(), mh = mapH() - 58;
        int best = -1;
        double bestD = 14 * 14;
        for (int i = 0; i < lastReceivedTracks.size(); i++) {
            var t = lastReceivedTracks.get(i);
            int[] s = mapView.worldToScreen(t.pos().x, t.pos().z, rx, ry, mw, mh);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = i;
            }
        }
        return best;
    }

    private static String engLabel(byte s) {
        return switch (s) {
            case 1 -> "ASN";
            case 2 -> "LCH";
            case 3 -> "KIL";
            case 4 -> "LST";
            default -> "TK";
        };
    }

    private static boolean ownIcpt(MissileWarningTrack t) {
        return t != null && "ICPT".equals(t.type());
    }

    private boolean hasHostileTracks() {
        for (var t : lastReceivedTracks) {
            if (!ownIcpt(t)) {
                return true;
            }
        }
        return false;
    }

    private static int trackColor(MissileWarningTrack t) {
        if (ownIcpt(t)) return RadarWorkstationUi.MIL_PHOS;
        if (t.engStatus() == 2) return RadarWorkstationUi.MIL_AMBER;
        if (t.engStatus() == 3) return RadarWorkstationUi.MIL_PHOS;
        if (t.type().contains("NUKE") || t.type().contains("TBM")) return RadarWorkstationUi.MIL_WARN;
        if (t.closing() && t.ttiSec() >= 0 && t.ttiSec() < 12) return 0xFFFF8844;
        return 0xFFFFCC88;
    }

    private static String truncate(String s, int n) {
        if (s == null) return "";
        return s.length() <= n ? s : s.substring(0, n);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int rx = mapX(), ry = mapY(), mw = mapW(), mh = mapH() - 58;
            if (mouseX >= rx && mouseX <= rx + mw && mouseY >= ry && mouseY <= ry + mh) {
                mapDragging = true;
                mapDragPx = 0;
                followOwn = false;
                return true;
            }
            int listX = sideX();
            int listY = this.topPos + 38 + 16;
            int listW = sideW();
            int listH = mapH() - 72;
            int lineH = 12;
            int maxLines = Math.max(4, (listH - 18) / lineH);
            if (mouseX >= listX && mouseX <= listX + listW
                    && mouseY >= listY && mouseY <= listY + maxLines * lineH) {
                int row = (int) ((mouseY - listY) / lineH);
                int idx = row + scrollOffset;
                if (idx >= 0 && idx < lastReceivedTracks.size()) {
                    onSelectOrFire(idx);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void onSelectOrFire(int idx) {
        var t = lastReceivedTracks.get(idx);
        boolean same = selectedIndex == idx || (selectedId != null && selectedId.equals(t.id()));
        selectedIndex = idx;
        selectedId = t.id();
        ApsMode mode = ApsMode.fromOrdinal(lastApsMode);
        if (same && mode != ApsMode.OFF && !ownIcpt(t)) {
            fireSelected();
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (mapDragging) {
            mapView.panPixels(dx, dy);
            mapDragPx += (int) Math.abs(dx) + (int) Math.abs(dy);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        boolean was = mapDragging;
        mapDragging = false;
        if (was && mapDragPx < 5) {
            int hit = pickTrackAt(mouseX, mouseY);
            if (hit >= 0) {
                onSelectOrFire(hit);
                return true;
            }
            selectedIndex = -1;
            selectedId = null;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int rx = mapX(), ry = mapY(), mw = mapW(), mh = mapH() - 58;
        if (mouseX >= rx && mouseX <= rx + mw && mouseY >= ry && mouseY <= ry + mh) {
            followOwn = false;
            mapView.zoomAt(mouseX, mouseY, rx, ry, mw, mh, delta > 0 ? 1.25 : 0.8);
            return true;
        }
        if (lastReceivedTracks.size() > 8) {
            scrollOffset = (int) Math.max(0, Math.min(lastReceivedTracks.size() - 8, scrollOffset - delta));
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}
}
