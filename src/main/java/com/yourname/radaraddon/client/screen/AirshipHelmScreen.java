package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.arena.AiSchematicMesh;
import com.yourname.radaraddon.menu.AirshipHelmMenu;
import com.yourname.radaraddon.network.AirshipHelmAdjustPacket;
import com.yourname.radaraddon.network.AirshipHelmPreviewPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.ship.AirshipForceBus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 飞艇驾驶台：舰影居中主导 + 右侧竖排仪表 + 左高度带。
 */
public class AirshipHelmScreen extends AbstractContainerScreen<AirshipHelmMenu> {

    private static final float MIN_Y = (float) AirshipForceBus.ALT_MIN;
    private static final float MAX_Y = (float) AirshipForceBus.ALT_MAX;

    private boolean advanced;
    private boolean dragThrust;
    private boolean dragPivot;
    private boolean dragCol;
    private boolean dragAlt;
    private boolean dragGyro;
    private boolean dragHeading;
    private boolean profileHovered;
    private Float pendingTgt;
    private long pendingUntil;
    private float smoothCur = 80f;
    private float smoothTgt = 80f;
    private float smoothCol = 0f;
    private long lastMs;

    private float viewYaw = 160f;
    private float viewPitch = 55f;
    private float viewZoom = 1f;
    private boolean dragCam;
    private double dragCamLastX, dragCamLastY;
    private AiSchematicMesh previewMesh = AiSchematicMesh.empty();
    private boolean previewRequested;

    public AirshipHelmScreen(AirshipHelmMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 560;
        imageHeight = 340;
    }

    public void acceptPreviewMesh(AiSchematicMesh mesh) {
        this.previewMesh = mesh == null ? AiSchematicMesh.empty() : mesh;
        SchematicGui3dRenderer.invalidateCache();
    }

    @Override
    protected void init() {
        imageWidth = Mth.clamp((int) (this.width * 0.82f), 520, 680);
        imageHeight = Mth.clamp((int) (this.height * 0.86f), 330, 420);
        super.init();
        rebuildControls();
        if (lastMs == 0) {
            smoothCur = (float) menu.getCurrentAltitude();
            smoothTgt = (float) menu.getTargetAltitude();
            lastMs = System.currentTimeMillis();
        }
        if (!previewRequested && menu.isConnected()) {
            previewRequested = true;
            RadarAddonNetwork.sendToServer(AirshipHelmPreviewPacket.request(menu.getBlockPos()));
        }
    }

    private void rebuildControls() {
        clearWidgets();

        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                leftPos + imageWidth - 52, topPos + 4, 42, 14, Component.literal("高级"),
                b -> {
                    advanced = !advanced;
                    rebuildControls();
                },
                () -> advanced));

        int y = topPos + imageHeight - 24;
        int h = 16;
        int x0 = leftPos + 8;
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                x0, y, 36, h, Component.literal("停"),
                b -> {
                    send(AirshipHelmAdjustPacket.MODE_THRUST, 0);
                    send(AirshipHelmAdjustPacket.MODE_PIVOT, 0);
                    send(AirshipHelmAdjustPacket.MODE_COLLECTIVE, -1);
                    send(AirshipHelmAdjustPacket.MODE_ATTITUDE, packAttitude(0, 0));
                    send(AirshipHelmAdjustPacket.MODE_HEADING_ABS, -1);
                }));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                x0 + 40, y, 40, h, Component.literal("前进"),
                b -> send(AirshipHelmAdjustPacket.MODE_THRUST, 1000)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                x0 + 84, y, 40, h, Component.literal("后退"),
                b -> send(AirshipHelmAdjustPacket.MODE_THRUST, -1000)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                x0 + 128, y, 40, h, Component.literal("正舵"),
                b -> send(AirshipHelmAdjustPacket.MODE_PIVOT, 0)));
        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                x0 + 172, y, 40, h, Component.literal("定高"),
                b -> send(AirshipHelmAdjustPacket.MODE_ALT_HOLD, 0)));
        addRenderableWidget(new RadarGuiTheme.SelectableButton(
                x0 + 216, y, 66, h, Component.literal("高度AUTO"),
                b -> send(AirshipHelmAdjustPacket.MODE_ALT_AUTO, 0),
                () -> menu.isAltitudeAuto()));

        if (advanced) {
            int ay = topPos + imageHeight - 88;
            int ah = 14;
            int ax = camL();
            addRenderableWidget(new RadarGuiTheme.StyledButton(
                    ax, ay, 40, ah, Component.literal("清桨距"),
                    b -> send(AirshipHelmAdjustPacket.MODE_COLLECTIVE, -1)));
            addRenderableWidget(new RadarGuiTheme.StyledButton(
                    ax + 44, ay, 52, ah, Component.literal("全桨自动"),
                    b -> send(AirshipHelmAdjustPacket.MODE_ALL_ROTORS_AUTO, 0)));
            addRenderableWidget(new RadarGuiTheme.SelectableButton(
                    ax + 100, ay, 36, ah, Component.literal("扶正"),
                    b -> send(AirshipHelmAdjustPacket.MODE_STABILIZE, 0),
                    () -> menu.isStabilize()));
            addRenderableWidget(new RadarGuiTheme.SelectableButton(
                    ax + 140, ay, 36, ah, Component.literal("加力"),
                    b -> send(AirshipHelmAdjustPacket.MODE_BOOST, 0),
                    () -> menu.isBoost()));
            addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                    ax, ay + 16, 56, ah, Component.literal("爬升交战"),
                    b -> send(AirshipHelmAdjustPacket.MODE_ENGAGE_ALT, 0)));
            addRenderableWidget(new RadarGuiTheme.StyledButton(
                    ax + 60, ay + 16, 48, ah, Component.literal("编队"),
                    b -> {
                        int ch = menu.getFormationChannel();
                        // 1..15 → 0（退出）→ 1…
                        int next = ch >= 15 ? 0 : ch + 1;
                        send(AirshipHelmAdjustPacket.MODE_FORMATION_CH, next);
                    }));
        }
    }

    private static int packAttitude(int pitchMilli, int rollMilli) {
        pitchMilli = Mth.clamp(pitchMilli, -1000, 1000);
        rollMilli = Mth.clamp(rollMilli, -1000, 1000);
        return ((pitchMilli + 1000) << 16) | (rollMilli + 1000);
    }

    private void send(int mode, int milli) {
        RadarAddonNetwork.INSTANCE.sendToServer(
                new AirshipHelmAdjustPacket(menu.getBlockPos(), mode, milli));
    }

    private void sendAbsY(double y) {
        y = Mth.clamp(y, MIN_Y, MAX_Y);
        int tenths = (int) Math.round(y * 10.0);
        pendingTgt = (float) (tenths / 10.0);
        pendingUntil = System.currentTimeMillis() + 400;
        smoothTgt = pendingTgt;
        send(AirshipHelmAdjustPacket.MODE_ALT_ABS, tenths);
    }

    private void sendAttitude(float pitchStick, float rollStick) {
        send(AirshipHelmAdjustPacket.MODE_ATTITUDE,
                packAttitude(Math.round(pitchStick * 1000f), Math.round(rollStick * 1000f)));
    }

    private void sendHeadingTarget(double mx, double my) {
        float offset = (float) Math.toDegrees(Math.atan2(mx - hdgCx(), hdgCy() - my));
        float cur = menu.getAttHeadingDeg();
        float target = cur + offset;
        while (target < 0) target += 360f;
        while (target >= 360f) target -= 360f;
        send(AirshipHelmAdjustPacket.MODE_HEADING_ABS, Math.round(target * 10f));
    }

    // 三栏：左高度 | 中舰影（主导） | 右竖排陀螺→航向；油门/舵在主区下方通栏
    private int leftColW() { return 68; }
    private int rightColW() { return 124; }
    private int mainTop() { return topPos + 46; }
    private int bottomReserve() { return advanced ? 148 : 112; }

    private int profL() { return leftPos + 10; }
    private int profW() { return leftColW(); }
    private int profT() { return mainTop(); }
    private int profH() {
        return Math.max(160, imageHeight - (mainTop() - topPos) - bottomReserve());
    }

    private int camL() { return profL() + leftColW() + 8; }
    private int camT() { return mainTop(); }
    private int camW() {
        return Math.max(200, imageWidth - leftColW() - rightColW() - 28);
    }
    private int camH() {
        return profH();
    }

    private int instCx() { return leftPos + imageWidth - rightColW() / 2 - 6; }
    private int instR() { return Mth.clamp(camH() / 5, 38, 48); }
    private int gyroCx() { return instCx(); }
    private int gyroCy() { return camT() + camH() * 26 / 100; }
    private int hdgCx() { return instCx(); }
    private int hdgCy() { return camT() + camH() * 74 / 100; }

    private int barL() { return camL(); }
    private int barW() { return Math.max(220, camW() + rightColW() + 4); }
    private int barH() { return 15; }
    private int thrustBarT() { return camT() + camH() + 16; }
    private int pivotBarT() { return thrustBarT() + 26; }
    private int colBarT() { return pivotBarT() + 26; }

    private boolean over(double mx, double my, int l, int t, int w, int h) {
        return mx >= l && mx < l + w && my >= t && my < t + h;
    }

    private int mouseToMilli(double mx, int l) {
        double t = (mx - l) / (double) barW();
        return (int) Math.round(Mth.clamp(t * 2.0 - 1.0, -1.0, 1.0) * 1000.0);
    }

    private double mouseToAlt(double my) {
        int py = profT();
        int h = profH();
        double t = 1.0 - (my - py) / (double) Math.max(1, h);
        return Mth.clamp(MIN_Y + t * (MAX_Y - MIN_Y), MIN_Y, MAX_Y);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            if (AirshipHelmInstruments.hit(mx, my, hdgCx(), hdgCy(), instR())) {
                dragHeading = true;
                sendHeadingTarget(mx, my);
                return true;
            }
            if (AirshipHelmInstruments.hit(mx, my, gyroCx(), gyroCy(), instR())) {
                dragGyro = true;
                float[] s = AirshipHelmInstruments.stickFromClick(mx, my, gyroCx(), gyroCy(), instR());
                sendAttitude(s[1], s[0]);
                return true;
            }
            if (over(mx, my, camL(), camT(), camW(), camH())) {
                dragCam = true;
                dragCamLastX = mx;
                dragCamLastY = my;
                return true;
            }
            if (over(mx, my, barL(), thrustBarT(), barW(), barH())) {
                dragThrust = true;
                send(AirshipHelmAdjustPacket.MODE_THRUST, mouseToMilli(mx, barL()));
                return true;
            }
            if (over(mx, my, barL(), pivotBarT(), barW(), barH())) {
                dragPivot = true;
                send(AirshipHelmAdjustPacket.MODE_PIVOT, mouseToMilli(mx, barL()));
                return true;
            }
            if (advanced && over(mx, my, barL(), colBarT(), barW(), barH())) {
                dragCol = true;
                float t = Mth.clamp((float) ((mx - barL()) / (double) barW()), 0f, 1f);
                send(AirshipHelmAdjustPacket.MODE_COLLECTIVE, Math.round(t * 1000f));
                return true;
            }
            if (over(mx, my, profL(), profT(), profW(), profH())) {
                dragAlt = true;
                sendAbsY(mouseToAlt(my));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragCam && button == 0) {
            viewYaw += (float) (mx - dragCamLastX) * 0.55f;
            viewPitch = Mth.clamp(viewPitch + (float) (my - dragCamLastY) * 0.45f, 5f, 89f);
            dragCamLastX = mx;
            dragCamLastY = my;
            return true;
        }
        if (dragGyro && button == 0) {
            float[] s = AirshipHelmInstruments.stickFromClick(mx, my, gyroCx(), gyroCy(), instR());
            sendAttitude(s[1], s[0]);
            return true;
        }
        if (dragHeading && button == 0) {
            sendHeadingTarget(mx, my);
            return true;
        }
        if (dragThrust && button == 0) {
            send(AirshipHelmAdjustPacket.MODE_THRUST, mouseToMilli(mx, barL()));
            return true;
        }
        if (dragPivot && button == 0) {
            send(AirshipHelmAdjustPacket.MODE_PIVOT, mouseToMilli(mx, barL()));
            return true;
        }
        if (dragCol && advanced && button == 0) {
            float t = Mth.clamp((float) ((mx - barL()) / (double) barW()), 0f, 1f);
            send(AirshipHelmAdjustPacket.MODE_COLLECTIVE, Math.round(t * 1000f));
            return true;
        }
        if (dragAlt && button == 0) {
            sendAbsY(mouseToAlt(my));
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragThrust = dragPivot = dragCol = dragAlt = dragGyro = dragHeading = dragCam = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (over(mx, my, camL(), camT(), camW(), camH())) {
            viewZoom = Mth.clamp(viewZoom + (float) delta * 0.12f, 0.25f, 4f);
            return true;
        }
        if (profileHovered || over(mx, my, profL(), profT(), profW(), profH())) {
            int step = 1;
            if (hasShiftDown()) step = 5;
            if (hasControlDown()) step = 10;
            int dir = delta > 0 ? step : -step;
            double base = pendingTgt != null && System.currentTimeMillis() < pendingUntil
                    ? pendingTgt : menu.getTargetAltitude();
            sendAbsY(base + dir);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    private void tickSmooth() {
        long now = System.currentTimeMillis();
        float dt = lastMs == 0 ? 0.05f : Math.min(0.1f, (now - lastMs) / 1000f);
        lastMs = now;
        float serverTgt = (float) menu.getTargetAltitude();
        if (pendingTgt != null && (now > pendingUntil || Math.abs(serverTgt - pendingTgt) < 0.2f)) {
            pendingTgt = null;
        }
        float tgt = pendingTgt != null ? pendingTgt : serverTgt;
        float a = 1f - (float) Math.exp(-dt * 8.0);
        smoothCur = Mth.lerp(a, smoothCur, (float) menu.getCurrentAltitude());
        smoothTgt = pendingTgt != null ? tgt : Mth.lerp(a, smoothTgt, tgt);
        float wantCol = menu.isCollectiveDriving() || menu.isManualCollective()
                ? menu.getCollective() : 0f;
        smoothCol = Mth.lerp(a, smoothCol, wantCol);
        if (!previewRequested && menu.isConnected()) {
            previewRequested = true;
            RadarAddonNetwork.sendToServer(AirshipHelmPreviewPacket.request(menu.getBlockPos()));
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        profileHovered = over(mx, my, profL(), profT(), profW(), profH());
        tickSmooth();
        renderBackground(g);
        AirshipHelmTheme.drawBridgeWindow(g, font, "飞艇驾驶台", leftPos, topPos, imageWidth, imageHeight);

        renderStatusStrip(g);
        renderAltitudeProfile(g);
        renderCamera(g);
        renderInstruments(g, mx, my);
        renderFlightBars(g);
        if (advanced) {
            renderCollectiveBar(g);
            g.drawString(font, "高级 · 桨距 / 编队 / 扶正", leftPos + 80, topPos + imageHeight - 100,
                    AirshipHelmTheme.IVORY_DIM, false);
            renderLinkStrip(g);
        }
        renderMetrics(g);

        super.render(g, mx, my, pt);
        renderTooltip(g, mx, my);
        if (profileHovered && menu.isConnected()) {
            g.renderTooltip(font,
                    Component.literal(String.format("设定高度 %.0f（滚轮也可）", mouseToAlt(my))), mx, my);
        }
        if (AirshipHelmInstruments.hit(mx, my, gyroCx(), gyroCy(), instR())) {
            g.renderTooltip(font, Component.literal("点姿态：缓慢对齐到目标俯仰/滚转"), mx, my);
        }
        if (AirshipHelmInstruments.hit(mx, my, hdgCx(), hdgCy(), instR())) {
            g.renderTooltip(font, Component.literal(
                    menu.hasHeadingHold()
                            ? String.format("航向保持 → %03.0f°（点新方向可改）", menu.getHeadingHoldTargetDeg())
                            : "点方向：缓转向该航向"), mx, my);
        }
        if (over(mx, my, camL(), camT(), camW(), camH())) {
            g.renderTooltip(font, Component.literal("左键拖视角 · 滚轮缩放"), mx, my);
        }
        if (advanced && over(mx, my, barL(), colBarT(), barW(), barH())) {
            g.renderTooltip(font, Component.literal("桨距：手动管桨转速，优先于自动"), mx, my);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        String link = menu.isConnected() ? "§a● 已连舰" : "§c○ 未连舰";
        g.drawString(font, Component.literal(link), 12, 8, 0xFFFFFFFF, false);
    }

    private void renderStatusStrip(GuiGraphics g) {
        int x = camL();
        int y = topPos + 30;
        int cx = x;
        if (menu.isAltitudeAuto()) {
            cx += AirshipHelmTheme.drawLampChip(g, font, "定高AUTO", cx, y,
                    AirshipHelmTheme.EMERALD, true) + 5;
        }
        if (menu.hasHeadingHold()) {
            cx += AirshipHelmTheme.drawLampChip(g, font,
                    String.format("航向%03.0f", menu.getHeadingHoldTargetDeg()),
                    cx, y, AirshipHelmTheme.AMBER, true) + 5;
        }
        if (menu.isGyroActive()) {
            cx += AirshipHelmTheme.drawLampChip(g, font, "陀螺", cx, y,
                    AirshipHelmTheme.SEA_BRIGHT, true) + 5;
        }
        if (menu.isStabilize()) {
            cx += AirshipHelmTheme.drawLampChip(g, font, "扶正", cx, y,
                    AirshipHelmTheme.EMERALD, true) + 5;
        }
        if (menu.isBoost()) {
            cx += AirshipHelmTheme.drawLampChip(g, font, "加力", cx, y,
                    AirshipHelmTheme.CRIMSON, true) + 5;
        }
        if (menu.getFormationChannel() > 0) {
            AirshipHelmTheme.drawLampChip(g, font, "编队#" + menu.getFormationChannel(),
                    cx, y, AirshipHelmTheme.BRASS_HOT, true);
        }
    }

    private void renderCamera(GuiGraphics g) {
        int x = camL(), y = camT(), w = camW(), h = camH();
        AirshipHelmTheme.drawSectionPlate(g, font, "舰影", x, y - 12, 56);
        AirshipHelmTheme.drawWell(g, x, y, w, h, dragCam);
        int drawX = x + 6, drawY = y + 6, drawW = w - 12, drawH = h - 12;
        g.fill(drawX, drawY, drawX + drawW, drawY + drawH, 0xFF06080C);
        if (!previewMesh.isEmpty()) {
            g.enableScissor(drawX, drawY, drawX + drawW, drawY + drawH);
            SchematicGui3dRenderer.render(g, previewMesh, drawX, drawY, drawW, drawH,
                    viewYaw, viewPitch, viewZoom);
            g.disableScissor();
        } else {
            String msg = menu.isConnected() ? "捕获舰影…" : "未连舰";
            g.drawCenteredString(font, msg, x + w / 2, y + h / 2 - 4, AirshipHelmTheme.IVORY_DIM);
        }
        g.fill(x + 6, y + 6, x + 54, y + 18, 0xAA0A0C10);
        AirshipHelmTheme.drawBorder(g, x + 6, y + 6, 48, 12, AirshipHelmTheme.BRASS_DIM);
        g.drawString(font, String.format("×%.2f", viewZoom),
                x + 10, y + 8, AirshipHelmTheme.BRASS_HOT, false);
    }

    private void renderInstruments(GuiGraphics g, int mx, int my) {
        int wellX = leftPos + imageWidth - rightColW() - 4;
        int wellY = camT() - 2;
        int wellW = rightColW() + 2;
        int wellH = camH() + 4;
        AirshipHelmTheme.drawWell(g, wellX, wellY, wellW, wellH, false);
        AirshipHelmTheme.drawSectionPlate(g, font, "仪表", wellX, wellY - 12, 48);

        boolean gyroHot = AirshipHelmInstruments.hit(mx, my, gyroCx(), gyroCy(), instR()) || dragGyro;
        boolean hdgHot = AirshipHelmInstruments.hit(mx, my, hdgCx(), hdgCy(), instR()) || dragHeading;
        AirshipHelmInstruments.drawGyro(g, font, gyroCx(), gyroCy(), instR(),
                menu.getAttPitchDeg(), menu.getAttRollDeg(),
                menu.getPitchCmd(), menu.getRollCmd(), gyroHot, menu.isGyroActive());
        AirshipHelmInstruments.drawHeading(g, font, hdgCx(), hdgCy(), instR(),
                menu.getAttHeadingDeg(), menu.getPivot(),
                menu.getHeadingHoldTargetDeg(), hdgHot);
    }

    private void renderAltitudeProfile(GuiGraphics g) {
        int x = profL();
        int py = profT();
        int w = profW();
        int h = profH();
        AirshipHelmTheme.drawSectionPlate(g, font, "高度", x, py - 12, w);
        AirshipHelmTheme.drawAltitudeTape(g, font, x, py, w, h,
                smoothCur, smoothTgt, MIN_Y, MAX_Y,
                menu.isConnected(), profileHovered || dragAlt);
        g.drawCenteredString(font, String.format("%.0f", smoothCur),
                x + w / 2, py + h + 2,
                menu.isConnected() ? AirshipHelmTheme.EMERALD : AirshipHelmTheme.IVORY_DIM);
    }

    private void renderFlightBars(GuiGraphics g) {
        int lx = barL();
        g.drawString(font, "油门 / 舵  ·  与车钟舵机同步", lx, thrustBarT() - 14,
                AirshipHelmTheme.IVORY_DIM, false);
        AirshipHelmTheme.drawBipolarHelmBar(g, font, lx, thrustBarT(), barW(), barH(),
                menu.getThrust(), AirshipHelmTheme.EMERALD, "前进");
        AirshipHelmTheme.drawBipolarHelmBar(g, font, lx, pivotBarT(), barW(), barH(),
                menu.getPivot(), AirshipHelmTheme.SEA_BRIGHT, "转向");
    }

    private void renderCollectiveBar(GuiGraphics g) {
        int lx = barL();
        int cy = colBarT();
        g.drawString(font, "桨距", lx, cy - 10, AirshipHelmTheme.IVORY_DIM, false);
        String colTxt = menu.isManualCollective()
                ? String.format("手动 %.0f%%", smoothCol * 100f)
                : (menu.isCollectiveDriving()
                ? String.format("自动 %.0f%%", smoothCol * 100f)
                : "本地");
        g.drawString(font, colTxt, lx + barW() - font.width(colTxt), cy - 10,
                menu.isManualCollective() || menu.isCollectiveDriving()
                        ? AirshipHelmTheme.AMBER : AirshipHelmTheme.IVORY_DIM, false);
        AirshipHelmTheme.drawWell(g, lx, cy, barW(), barH(), false);
        float prog = menu.isCollectiveDriving() || menu.isManualCollective() ? smoothCol : 0.08f;
        int fill = (int) (prog * (barW() - 8));
        int accent = menu.isManualCollective() ? AirshipHelmTheme.BRASS_HOT : AirshipHelmTheme.AMBER;
        if (fill > 0) {
            g.fill(lx + 4, cy + 3, lx + 4 + fill, cy + barH() - 3, accent);
            g.fill(lx + 4, cy + 3, lx + 4 + fill, cy + 4, 0x66FFFFFF);
        }
    }

    private void renderMetrics(GuiGraphics g) {
        int x = camL();
        int y = topPos + imageHeight - 52;
        AirshipHelmTheme.drawMetricPlate(g, font, x, y, 120, 26,
                "高度", String.format("%.0f → %.0f", smoothCur, smoothTgt), AirshipHelmTheme.AMBER);
        boolean warn = menu.isPowerWarn();
        int pColor = warn ? AirshipHelmTheme.CRIMSON : AirshipHelmTheme.EMERALD;
        String pLabel = warn ? (menu.isOverstressed() ? "应力告警" : "动力不足") : "动力";
        AirshipHelmTheme.drawMetricPlate(g, font, x + 126, y, 120, 26,
                pLabel, String.format("%.0f%%", menu.getPower() * 100f), pColor);
        if (advanced) {
            String diag = String.format("余量%+.0f%%  偏心%.1f  应力%.0f  桨健康%.0f%%",
                    menu.getLiftMargin() * 100f, menu.getEccentricity(),
                    (float) menu.getStressSU(), menu.getIntegrityAvg() * 100f);
            g.drawString(font, diag, leftPos + 12, topPos + imageHeight - 102,
                    AirshipHelmTheme.IVORY_DIM, false);
        }
    }

    private void renderLinkStrip(GuiGraphics g) {
        int x = leftPos + imageWidth - rightColW() - 4;
        int y = topPos + imageHeight - 86;
        int cx = x;
        cx += AirshipHelmTheme.drawLampChip(g, font,
                String.format("桨%d", menu.getRotors()), cx, y,
                AirshipHelmTheme.BRASS_HOT, menu.getRotors() > 0) + 4;
        cx += AirshipHelmTheme.drawLampChip(g, font,
                String.format("AUTO%d", menu.getAutoRotors()), cx, y,
                AirshipHelmTheme.EMERALD, menu.getAutoRotors() > 0) + 4;
        if (menu.isManualCollective()) {
            cx += AirshipHelmTheme.drawLampChip(g, font, "桨距手", cx, y,
                    AirshipHelmTheme.AMBER, true) + 4;
        }
        if (menu.getFormationChannel() > 0) {
            AirshipHelmTheme.drawLampChip(g, font, "#" + menu.getFormationChannel(),
                    cx, y, AirshipHelmTheme.BRASS_HOT, true);
        }
    }
}
