package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.CoordinateDesignatorBlockEntity;
import com.yourname.radaraddon.block.entity.DesignatorTarget;
import com.yourname.radaraddon.client.DesignatorSatMapPainter;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.menu.CoordinateDesignatorMenu;
import com.yourname.radaraddon.network.DesignatorManualTargetPacket;
import com.yourname.radaraddon.network.DesignatorSelectPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import com.yourname.radaraddon.network.SensorHandoffPacket;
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

/**
 * 垂发目标指示器：GPS 世界图装定（舰船 / 地面坐标），不再进 3D RTS 相机。
 */
public class CoordinateDesignatorScreen extends AbstractContainerScreen<CoordinateDesignatorMenu> {
    public List<DesignatorTarget> targets = new ArrayList<>();
    public long designatedShipId = 0L;
    public Vec3 designatedPos = Vec3.ZERO;
    public Vec3 lastReceivedRadarWorldPos = Vec3.ZERO;
    public boolean isManualTarget = false;

    private int selectedIndex = -1;
    private int scrollOffset = 0;
    private double currentHeightOffset = 0.0;

    private final WorldMapView mapView = new WorldMapView();
    private boolean mapCentered;
    private boolean followOwn = true;
    private boolean mapDragging;
    private int mapDragPx;

    private java.util.List<com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest> handoffDests = new ArrayList<>();
    private int handoffDestIndex = 0;
    private Button toHandoffBtn;
    private String handoffFlash = "";
    private long handoffFlashUntilMs = 0L;

    private static final int C_ACCENT = RadarGuiTheme.C_ACCENT;
    private static final int C_TEXT = RadarGuiTheme.C_TEXT;
    private static final int C_WARN = RadarGuiTheme.C_WARN;
    private static final int C_GREEN = RadarGuiTheme.C_GREEN;
    private static final int C_MUTED = RadarGuiTheme.C_MUTED;
    private static final int C_AMBER = RadarGuiTheme.C_AMBER;

    public CoordinateDesignatorScreen(CoordinateDesignatorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 540;
        this.imageHeight = 340;
    }

    public CoordinateDesignatorMenu getDesignatorMenu() { return this.menu; }

    private int mapSize() {
        int side = 130;
        int byH = this.imageHeight - 78;
        int byW = this.imageWidth - side - 24;
        return Math.max(180, Math.min(byH, byW));
    }

    private int mapX() { return this.leftPos + 10; }
    private int mapY() { return this.topPos + 26; }
    private int sideX() { return mapX() + mapSize() + 10; }
    private int sideW() { return this.leftPos + this.imageWidth - 10 - sideX(); }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.96f, 520, 310);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        WorldMapEngine.INSTANCE.mapOpen = true;

        int by = this.topPos + imageHeight - 48;
        int hy = this.topPos + imageHeight - 24;

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 10, by, 40, 18,
                Component.literal("关闭"),
                btn -> {
                    boolean turningOn = btn.getMessage().getString().equals("关闭");
                    btn.setMessage(Component.literal(turningOn ? "开启" : "关闭"));
                    RadarAddonNetwork.INSTANCE.sendToServer(new TogglePowerPacket(menu.getBlockPos(), turningOn));
                }));

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 54, by, 40, 18,
                Component.literal("清除"),
                btn -> RadarAddonNetwork.INSTANCE.sendToServer(new DesignatorSelectPacket(menu.getBlockPos(), 0L))));

        this.addRenderableWidget(new RadarGuiTheme.PrimaryButton(this.leftPos + 98, by, 72, 18,
                Component.literal("GPS地图"),
                btn -> WorldMapApi.openDesignator(this, menu.getBlockPos())));

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(
                this.leftPos + this.imageWidth - 114, by, 16, 18,
                Component.literal("<"),
                btn -> cycleHandoff(-1)));
        toHandoffBtn = this.addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                this.leftPos + this.imageWidth - 96, by, 56, 18,
                Component.literal("TO FC"),
                btn -> sendHandoff()));
        this.addRenderableWidget(new RadarGuiTheme.StyledButton(
                this.leftPos + this.imageWidth - 38, by, 16, 18,
                Component.literal(">"),
                btn -> cycleHandoff(1)));

        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 10, hy, 34, 16,
                Component.literal("-25"), btn -> adjustHeight(-25.0)));
        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 48, hy, 30, 16,
                Component.literal("-5"), btn -> adjustHeight(-5.0)));
        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 82, hy, 30, 16,
                Component.literal("+5"), btn -> adjustHeight(5.0)));
        this.addRenderableWidget(new RadarGuiTheme.StyledButton(this.leftPos + 116, hy, 34, 16,
                Component.literal("+25"), btn -> adjustHeight(25.0)));

        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    }

    public void onHandoffAck(boolean ok, String message) {
        handoffFlash = (ok ? "§a" : "§c") + (message != null ? message : "");
        handoffFlashUntilMs = System.currentTimeMillis() + 3500;
    }

    public void applyHandoffDests(java.util.List<com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest> dests) {
        this.handoffDests = dests != null ? dests : new java.util.ArrayList<>();
        if (handoffDestIndex >= this.handoffDests.size()) handoffDestIndex = 0;
        refreshToLabel();
    }

    private void cycleHandoff(int dir) {
        if (handoffDests.isEmpty()) return;
        handoffDestIndex = Math.floorMod(handoffDestIndex + dir, handoffDests.size());
        refreshToLabel();
    }

    private void refreshToLabel() {
        if (toHandoffBtn == null) return;
        if (handoffDests.isEmpty()) {
            toHandoffBtn.setMessage(Component.literal("TO 计算机"));
            return;
        }
        var d = handoffDests.get(Math.min(handoffDestIndex, handoffDests.size() - 1));
        String lab;
        if (d.kind() == com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest.COMP) {
            lab = (d.label() != null && !d.label().isEmpty()) ? "TO " + d.label() : "TO 计算机";
        } else {
            lab = "TO FC";
        }
        if (handoffDests.size() > 1) lab = lab + " " + (handoffDestIndex + 1) + "/" + handoffDests.size();
        toHandoffBtn.setMessage(Component.literal(lab));
    }

    private void sendHandoff() {
        boolean hasShip = designatedShipId != 0L;
        boolean hasGps = designatedPos != null && designatedPos.lengthSqr() > 1;
        if (!hasShip && !hasGps && !isManualTarget) return;
        byte kind = com.yourname.radaraddon.navalfc.NavalFcSlewBridge.HandoffDest.COMP;
        net.minecraft.core.BlockPos dest = net.minecraft.core.BlockPos.ZERO;
        if (!handoffDests.isEmpty()) {
            var d = handoffDests.get(Math.min(handoffDestIndex, handoffDests.size() - 1));
            kind = d.kind();
            dest = d.pos();
        }
        RadarAddonNetwork.INSTANCE.sendToServer(new SensorHandoffPacket(
                menu.getBlockPos(), designatedShipId, kind, dest));
    }

    @Override
    public void removed() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

    private void adjustHeight(double delta) {
        this.currentHeightOffset = Math.max(-200.0, Math.min(500.0, this.currentHeightOffset + delta));
        if (isManualTarget && designatedPos != null && designatedPos.lengthSqr() > 0) {
            RadarAddonNetwork.INSTANCE.sendToServer(new DesignatorManualTargetPacket(
                    menu.getBlockPos(), designatedPos.x, designatedPos.z, currentHeightOffset));
        }
    }

    private Vec3 radarOrigin() {
        return lastReceivedRadarWorldPos.lengthSqr() > 0
                ? lastReceivedRadarWorldPos : Vec3.atCenterOf(menu.getBlockPos());
    }

    private void ensureMapCentered() {
        Vec3 o = radarOrigin();
        if (!mapCentered || followOwn) {
            mapView.center(o.x, o.z);
            int ms = mapSize();
            mapView.pxPerBlock = Math.max(0.08, ms / 900.0);
            mapCentered = true;
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        RadarGuiTheme.drawWindow(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        boolean hasLock = designatedShipId != 0 || isManualTarget;
        RadarGuiTheme.drawLamp(g, this.leftPos + 8, this.topPos + 5, 6, C_GREEN, hasLock);
        RadarGuiTheme.drawTitle(g, this.font, "垂发目标指示器", this.leftPos, this.topPos, this.imageWidth);
        if (System.currentTimeMillis() < handoffFlashUntilMs && !handoffFlash.isEmpty()) {
            g.drawCenteredString(this.font, handoffFlash,
                    this.leftPos + this.imageWidth / 2, this.topPos + 16, C_AMBER);
        }

        String modeChip = isManualTarget ? "MANUAL" : (designatedShipId != 0 ? "TRACK" : "STANDBY");
        int modeColor = isManualTarget ? C_ACCENT : (designatedShipId != 0 ? C_GREEN : C_MUTED);
        RadarGuiTheme.drawChip(g, this.font, modeChip,
                this.leftPos + this.imageWidth - 12 - this.font.width(modeChip) - 8,
                this.topPos + 4, modeColor);

        if (!VS2ReflectionHelper.isVS2Present()) {
            g.drawCenteredString(this.font, "未检测到 VS2", this.leftPos + imageWidth / 2, this.topPos + 22, C_WARN);
        }

        ensureMapCentered();
        WorldMapEngine.INSTANCE.mapOpen = true;
        int mx = mapX(), my = mapY(), ms = mapSize();
        g.enableScissor(mx, my, mx + ms, my + ms);
        WorldMapApi.paint(g, mx, my, ms, ms, mapView, mouseX, mouseY);
        drawLockMark(g, mapView, mx, my, ms, ms);
        g.disableScissor();
        RadarGuiTheme.drawBorder(g, mx, my, ms, ms, 0x662A6078);
        g.drawString(this.font, "GPS  滚轮缩放  拖动平移  点击装定", mx + 4, my + ms - 12, C_MUTED, false);

        drawSidePanel(g);
        g.drawString(this.font, String.format("表层%+dm", (int) currentHeightOffset),
                this.leftPos + 158, this.topPos + imageHeight - 20, C_TEXT, false);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawLockMark(GuiGraphics g, WorldMapView view, int x, int y, int w, int h) {
        if (designatedPos == null || designatedPos.lengthSqr() < 1) return;
        int[] s = view.worldToScreen(designatedPos.x, designatedPos.z, x, y, w, h);
        int px = s[0], py = s[1];
        if (px < x || py < y || px > x + w || py > y + h) return;
        int col = isManualTarget ? C_AMBER : C_GREEN;
        g.fill(px - 5, py - 1, px + 6, py + 2, col);
        g.fill(px - 1, py - 5, px + 2, py + 6, col);
    }

    private void drawSidePanel(GuiGraphics g) {
        int x = sideX();
        int w = sideW();
        int y = mapY();
        Vec3 origin = radarOrigin();
        boolean locked = designatedShipId != 0 || isManualTarget;

        RadarGuiTheme.drawSectionLabel(g, this.font, "DESIGNATE", x, y - 14, w);
        int desH = 58;
        g.fillGradient(x, y, x + w, y + desH, 0xE0081828, 0xE0040C14);
        RadarGuiTheme.drawBorder(g, x, y, w, desH, 0x662A6078);
        g.fill(x, y, x + 3, y + desH, C_ACCENT);

        int tx = x + 7;
        int ty = y + 6;
        if (isManualTarget && designatedPos != null && designatedPos.lengthSqr() > 0) {
            RadarGuiTheme.drawChip(g, this.font, "手动", tx, ty, C_ACCENT);
            ty += 15;
            g.drawString(this.font, String.format("X %.0f", designatedPos.x), tx, ty, C_GREEN, false);
            ty += 11;
            g.drawString(this.font, String.format("Z %.0f", designatedPos.z), tx, ty, C_GREEN, false);
            ty += 11;
            g.drawString(this.font, String.format("高 %+.0f", designatedPos.y - origin.y), tx, ty, C_TEXT, false);
        } else if (designatedShipId != 0) {
            RadarGuiTheme.drawChip(g, this.font, "跟踪", tx, ty, C_GREEN);
            ty += 15;
            g.drawString(this.font, "#" + designatedShipId, tx, ty, 0xFFFFFFFF, false);
            ty += 11;
            if (designatedPos != null && designatedPos.lengthSqr() > 0) {
                g.drawString(this.font, String.format("%.0fm", designatedPos.distanceTo(origin)), tx, ty, C_MUTED, false);
            }
        } else {
            RadarGuiTheme.drawChip(g, this.font, "待机", tx, ty, C_MUTED);
            ty += 15;
            g.drawString(this.font, String.format("X %.0f", origin.x), tx, ty, C_TEXT, false);
            ty += 11;
            g.drawString(this.font, String.format("Z %.0f", origin.z), tx, ty, C_TEXT, false);
            ty += 11;
            g.drawString(this.font, "点击地图装定", tx, ty, C_AMBER, false);
        }

        int listY = y + desH + 16;
        int listBottom = this.topPos + this.imageHeight - 54;
        int listH = Math.max(40, listBottom - listY);

        if (locked && designatedPos != null && designatedPos.lengthSqr() > 0) {
            RadarGuiTheme.drawSectionLabel(g, this.font, "SAT FEED", x, listY - 14, w);
            DesignatorSatMapPainter.drawTargetPreview(g, this.font, x, listY, w, listH,
                    designatedPos, origin, targets, designatedShipId, isManualTarget, designatedPos);
            return;
        }

        RadarGuiTheme.drawSectionLabel(g, this.font, "CONTACTS " + targets.size(), x, listY - 14, w);
        RadarGuiTheme.drawInsetPanel(g, x, listY, w, listH);

        if (targets.isEmpty()) {
            g.drawCenteredString(this.font, "无接触", x + w / 2, listY + listH / 2 - 4, C_MUTED);
            return;
        }
        int lineH = 12;
        int maxLines = Math.max(2, (listH - 4) / lineH);
        for (int i = 0; i < maxLines; i++) {
            int idx = i + scrollOffset;
            if (idx >= targets.size()) break;
            var t = targets.get(idx);
            boolean lock = t.shipId() == designatedShipId;
            int rowY = listY + 2 + i * lineH;
            if (lock || idx == selectedIndex) {
                g.fill(x + 2, rowY - 1, x + w - 2, rowY + lineH - 1, RadarGuiTheme.C_ROW_SEL);
            }
            RadarGuiTheme.drawRowAccent(g, x + 2, rowY - 1, lineH, lock ? C_GREEN : C_ACCENT);
            g.drawString(this.font, String.format("#%d %.0fm", t.shipId(), t.distance()),
                    x + 7, rowY + 1, lock ? C_GREEN : C_TEXT, false);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 || button == 1) {
            int mx = mapX(), my = mapY(), ms = mapSize();
            if (mouseX >= mx && mouseX <= mx + ms && mouseY >= my && mouseY <= my + ms) {
                mapDragging = true;
                mapDragPx = 0;
                followOwn = false;
                return true;
            }

            int x = sideX();
            int w = sideW();
            int desH = 70;
            int listY = mapY() + desH + 16;
            int listBottom = this.topPos + this.imageHeight - 54;
            int listH = Math.max(40, listBottom - listY);
            int lineH = 12;
            int maxLines = Math.max(2, (listH - 4) / lineH);
            if (mouseX >= x && mouseX <= x + w && mouseY >= listY && mouseY <= listY + maxLines * lineH) {
                int row = (int) ((mouseY - listY - 2) / lineH);
                int idx = row + scrollOffset;
                if (idx >= 0 && idx < targets.size()) {
                    selectedIndex = idx;
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            new DesignatorSelectPacket(menu.getBlockPos(), targets.get(idx).shipId()));
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
            int mx = mapX(), my = mapY(), ms = mapSize();
            long shipId = WorldMapShips.pick(mapView, mx, my, ms, ms, mouseX, mouseY);
            if (shipId != 0L) {
                RadarAddonNetwork.INSTANCE.sendToServer(new DesignatorSelectPacket(menu.getBlockPos(), shipId));
                return true;
            }
            Vec3 hit = mapView.screenToWorld(mouseX, mouseY, mx, my, ms, ms);
            if (hit != null) {
                designateManual(hit.x, hit.z, hit.y);
                return true;
            }
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    private void designateManual(double x, double z, double y) {
        this.designatedPos = new Vec3(x, y, z);
        this.isManualTarget = true;
        this.designatedShipId = 0L;
        RadarAddonNetwork.INSTANCE.sendToServer(new DesignatorManualTargetPacket(
                menu.getBlockPos(), x, z, currentHeightOffset));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        int mx = mapX(), my = mapY(), ms = mapSize();
        if (mouseX >= mx && mouseX <= mx + ms && mouseY >= my && mouseY <= my + ms) {
            followOwn = false;
            mapView.zoomAt(mouseX, mouseY, mx, my, ms, ms, delta > 0 ? 1.25 : 0.8);
            return true;
        }
        if (targets.size() > 4) {
            scrollOffset = (int) Math.max(0, Math.min(targets.size() - 4, scrollOffset - delta));
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}
    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}
}
