package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.compat.BeyondOxygenCompat;
import com.yourname.radaraddon.menu.SubmersibleControllerMenu;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SubmarineAdjustPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

/**
 * 潜艇深度控制器 GUI。
 * 剖面 Y=-64..海平面+5；左键点击/拖动设定目标，滚轮微调（Shift±5）。
 */
public class SubmersibleControllerScreen extends AbstractContainerScreen<SubmersibleControllerMenu> {

    private static final int W = 248;
    private static final int H = 186;
    private static final float MIN_Y = -64f;
    private static final float SEA_Y = 63f;
    /** 潜水器上限：海平面 +5，禁止飞到 Y100 */
    private static final float MAX_Y = SEA_Y + 5f;

    private static final int PROF_X = 8;
    private static final int PROF_Y = 24;
    private static final int PROF_W = 54;
    private static final int PROF_H = 128;

    private static final int C_SKY = 0xFF152838;
    private static final int C_SKY2 = 0xFF1E3A52;
    private static final int C_WATER = 0xFF16364F;
    private static final int C_WATER_DEEP = 0xFF0C2236;
    private static final int C_DN = 0xFF3A9AD0;

    private Button bAuto;
    private float smoothCur = 60f;
    private float smoothTgt = 60f;
    private float smoothForce = 0f;
    private float wavePhase = 0f;
    private long lastMs = 0L;
    private boolean draggingProfile = false;
    private boolean profileHovered = false;
    /** 本地乐观目标（点击/滚轮立刻反馈，服务端同步后再对齐） */
    private Float pendingTgt = null;
    private long pendingUntilMs = 0L;
    private long lastAbsSendMs = 0L;
    private int lastAbsTenths = Integer.MIN_VALUE;

    public SubmersibleControllerScreen(SubmersibleControllerMenu m, Inventory inv, Component t) {
        super(m, inv, t);
        imageWidth = W;
        imageHeight = H;
    }

    @Override
    protected void init() {
        super.init();
        int row = topPos + 160;
        int bh = 16;

        addRenderableWidget(new RadarGuiTheme.PrimaryButton(
                leftPos + 70, row, 48, bh,
                Component.literal("水面"), b -> sendMode(SubmarineAdjustPacket.MODE_SURFACE, 0)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 122, row, 40, bh,
                Component.literal("潜20"), b -> sendMode(SubmarineAdjustPacket.MODE_DIVE, 20)));
        addRenderableWidget(new RadarGuiTheme.StyledButton(
                leftPos + 166, row, 40, bh,
                Component.literal("潜40"), b -> sendMode(SubmarineAdjustPacket.MODE_DIVE, 40)));

        bAuto = new RadarGuiTheme.SelectableButton(
                leftPos + 210, row, 30, bh,
                Component.literal("AUTO"),
                b -> sendDelta(0),
                () -> menu.isAutoControlEnabled());
        addRenderableWidget(bAuto);

        smoothCur = (float) menu.getCurrentAltitude();
        smoothTgt = (float) menu.getTargetAltitude();
        lastMs = System.currentTimeMillis();
    }

    private void sendDelta(int d) {
        RadarAddonNetwork.INSTANCE.sendToServer(new SubmarineAdjustPacket(menu.getBlockPos(), d));
    }

    private void sendMode(int mode, int delta) {
        RadarAddonNetwork.INSTANCE.sendToServer(new SubmarineAdjustPacket(menu.getBlockPos(), delta, mode));
    }

    private void sendAbsY(double y) {
        sendAbsY(y, false);
    }

    private void sendAbsY(double y, boolean force) {
        y = Mth.clamp(y, MIN_Y, MAX_Y);
        // 以 0.1 精度发送（协议里 MODE_SET_ABS 用 Y×10）
        int tenths = (int) Math.round(y * 10.0);
        pendingTgt = (float) (tenths / 10.0);
        pendingUntilMs = System.currentTimeMillis() + 400;
        smoothTgt = pendingTgt;
        long now = System.currentTimeMillis();
        if (!force && tenths == lastAbsTenths) return;
        if (!force && now - lastAbsSendMs < 50) return;
        lastAbsSendMs = now;
        lastAbsTenths = tenths;
        RadarAddonNetwork.INSTANCE.sendToServer(new SubmarineAdjustPacket(
                menu.getBlockPos(), tenths, SubmarineAdjustPacket.MODE_SET_ABS));
    }

    private int profileLeft() { return leftPos + PROF_X; }
    private int profileTop() { return topPos + PROF_Y + 12; } // 标题下 inset
    private int profileW() { return PROF_W; }
    private int profileH() { return PROF_H; }

    private boolean isOverProfile(double mx, double my) {
        int x = profileLeft();
        int y = profileTop();
        return mx >= x && mx < x + profileW() && my >= y && my < y + profileH();
    }

    private double mouseToAltitude(double my) {
        int py = profileTop();
        int h = profileH();
        int rel = Mth.clamp((int) Math.round(my - py), 0, h - 1);
        return pxToY(rel, h);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && menu.isConnected() && isOverProfile(mx, my)) {
            draggingProfile = true;
            sendAbsY(mouseToAltitude(my), true);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingProfile && button == 0 && menu.isConnected()) {
            double y = mouseToAltitude(Mth.clamp(my, profileTop(), profileTop() + profileH() - 1));
            sendAbsY(y, false);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) draggingProfile = false;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (menu.isConnected() && isOverProfile(mx, my)) {
            // 滚轮上 = 升高（上浮），下 = 降低（下潜）
            boolean shift = hasShiftDown();
            boolean ctrl = hasControlDown();
            int step = ctrl ? 10 : (shift ? 5 : 1);
            int dir = delta > 0 ? step : -step;
            double base = pendingTgt != null ? pendingTgt : menu.getTargetAltitude();
            sendAbsY(base + dir, true);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {}

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        profileHovered = isOverProfile(mx, my);
        tickSmooth();
        renderBackground(g);
        RadarGuiTheme.drawWindow(g, leftPos, topPos, imageWidth, imageHeight);
        RadarGuiTheme.drawTitle(g, font, "DEPTH CONTROL", leftPos, topPos, imageWidth);

        renderDepthColumn(g);
        renderMetrics(g);
        renderThrustGauge(g);
        renderStatusStrip(g);
        renderHint(g);

        updateButtons();
        super.render(g, mx, my, pt);
        renderHoverTips(g, mx, my);
        renderTooltip(g, mx, my);
    }

    private void tickSmooth() {
        long now = System.currentTimeMillis();
        float dt = lastMs == 0 ? 0.05f : Math.min(0.1f, (now - lastMs) / 1000f);
        lastMs = now;
        wavePhase += dt * 2.2f;

        float serverTgt = (float) menu.getTargetAltitude();
        if (pendingTgt != null) {
            if (now > pendingUntilMs || Math.abs(serverTgt - pendingTgt) < 0.15f) {
                pendingTgt = null;
            }
        }
        float tgt = pendingTgt != null ? pendingTgt : serverTgt;

        float a = 1f - (float) Math.exp(-dt * 8.0);
        smoothCur = Mth.lerp(a, smoothCur, (float) menu.getCurrentAltitude());
        smoothTgt = pendingTgt != null ? tgt : Mth.lerp(a, smoothTgt, tgt);
        smoothForce = Mth.lerp(a, smoothForce, (float) menu.getForceKN());
    }

    private void renderDepthColumn(GuiGraphics g) {
        int x = profileLeft();
        int labelY = topPos + PROF_Y;
        int w = profileW();
        int h = profileH();
        int py = profileTop();

        RadarGuiTheme.drawSectionLabel(g, font, "PROFILE", x, labelY - 2, w);
        // 悬停高亮边框
        if (profileHovered || draggingProfile) {
            RadarGuiTheme.drawBorder(g, x - 1, py - 1, w + 2, h + 2, RadarGuiTheme.C_ACCENT);
        }
        RadarGuiTheme.drawInsetPanel(g, x, py, w, h);

        int seaPx = Mth.clamp(py + yToPx(SEA_Y, h), py + 2, py + h - 3);

        for (int row = py + 1; row < seaPx; row++) {
            float t = (row - py) / (float) Math.max(1, seaPx - py);
            g.fill(x + 2, row, x + w - 2, row + 1, lerpColor(C_SKY2, C_SKY, t));
        }
        for (int row = seaPx; row < py + h - 1; row++) {
            float t = (row - seaPx) / (float) Math.max(1, py + h - seaPx);
            int col = lerpColor(C_WATER, C_WATER_DEEP, t);
            int a = 0x55 + (int) (0x50 * t);
            g.fill(x + 2, row, x + w - 2, row + 1, (a << 24) | (col & 0x00FFFFFF));
        }

        int waveAmp = 1 + (int) (1.4f * Math.sin(wavePhase));
        for (int i = 0; i < w - 4; i++) {
            int wy = seaPx + (int) (Math.sin(wavePhase * 1.8 + i * 0.4) * waveAmp);
            wy = Mth.clamp(wy, py + 1, py + h - 2);
            g.fill(x + 2 + i, wy, x + 3 + i, wy + 1, 0xBB6AB8E8);
        }
        g.fill(x + 2, seaPx, x + w - 2, seaPx + 1, 0xDD7EC8F0);
        g.fill(x + 2, seaPx - 1, x + w - 2, seaPx, 0x3300E5FF);

        drawDepthTicks(g, x, py, w, h);

        if (smoothCur < SEA_Y - 1) {
            drawBubbles(g, x + 5, seaPx, w - 10, py + h - seaPx - 2);
        }

        // 悬停预览线
        if (profileHovered && !draggingProfile) {
            // 用当前鼠标 — render 里没有存 mx，在 renderHover 画；这里用 smooth 即可
        }

        int tgtPx = Mth.clamp(py + yToPx(smoothTgt, h), py + 2, py + h - 3);
        int curPx = Mth.clamp(py + yToPx(smoothCur, h), py + 4, py + h - 5);

        int y0 = Math.min(curPx, tgtPx);
        int y1 = Math.max(curPx, tgtPx);
        if (y1 - y0 > 2) {
            g.fill(x + w / 2 - 1, y0, x + w / 2 + 2, y1, 0x3300E5FF);
        }

        g.fill(x + 2, tgtPx - 1, x + 8, tgtPx + 2, RadarGuiTheme.C_AMBER);
        g.fill(x + w - 8, tgtPx - 1, x + w - 2, tgtPx + 2, RadarGuiTheme.C_AMBER);
        RadarGuiTheme.drawLine(g, x + 8, tgtPx, x + w - 8, tgtPx, 0x88FFAA33);

        drawSubIcon(g, x + w / 2, curPx, menu.isConnected());

        double err = smoothTgt - smoothCur;
        if (Math.abs(err) > 1.2) {
            int ax = x + w / 2;
            int ay1 = Mth.clamp(curPx + (err > 0 ? -13 : 13), py + 2, py + h - 2);
            int col = err > 0 ? RadarGuiTheme.C_GREEN : C_DN;
            RadarGuiTheme.drawLine(g, ax, curPx, ax, ay1, col);
            g.fill(ax - 2, ay1, ax + 3, ay1 + 1, col);
        }
    }

    private void drawDepthTicks(GuiGraphics g, int x, int py, int w, int h) {
        float[] marks = {MAX_Y, SEA_Y, 0, -64};
        String[] labels = {"+5", "SEA", "0", "-64"};
        for (int i = 0; i < marks.length; i++) {
            int yy = Mth.clamp(py + yToPx(marks[i], h), py + 1, py + h - 9);
            boolean sea = Math.abs(marks[i] - SEA_Y) < 0.01f;
            g.fill(x + 2, yy, x + (sea ? 8 : 5), yy + 1, sea ? 0xCC5AB0E8 : 0x6600E5FF);
            g.drawString(font, labels[i], x + 6, yy - 3,
                    sea ? 0xFF7EC8F0 : RadarGuiTheme.C_MUTED, false);
        }
    }

    private void drawBubbles(GuiGraphics g, int x, int top, int w, int h) {
        if (h < 4) return;
        long t = System.currentTimeMillis();
        for (int i = 0; i < 5; i++) {
            float phase = ((t / 28f) + i * 41) % Math.max(8, h);
            int bx = x + (i * 11 + (int) (2 * Math.sin(t / 220.0 + i))) % Math.max(1, w);
            int by = top + h - 2 - (int) phase;
            if (by < top + 1) continue;
            int s = 1 + (i % 2);
            g.fill(bx, by, bx + s, by + s, 0x55B0E0FF);
        }
    }

    private void drawSubIcon(GuiGraphics g, int cx, int cy, boolean linked) {
        int c = linked ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_WARN;
        g.fill(cx - 7, cy + 3, cx + 6, cy + 5, 0x66000000);
        g.fill(cx - 8, cy - 2, cx + 8, cy + 3, c);
        g.fill(cx - 10, cy - 1, cx - 8, cy + 2, c);
        g.fill(cx + 6, cy - 3, cx + 10, cy - 1, c);
        g.fill(cx - 6, cy - 1, cx + 5, cy + 1, 0x44FFFFFF);
        float pulse = (float) (0.35 + 0.4 * Math.sin(System.currentTimeMillis() / 300.0));
        int a = ((int) (0x18 + 0x48 * pulse)) << 24;
        RadarGuiTheme.drawCircle(g, cx, cy, 10, a | (c & 0x00FFFFFF));
    }

    private void renderMetrics(GuiGraphics g) {
        int x = leftPos + 70;
        int y = topPos + 24;
        RadarGuiTheme.drawSectionLabel(g, font, "TELEMETRY", x, y - 2, 118);

        double cur = menu.getCurrentAltitude();
        double tgt = pendingTgt != null ? pendingTgt : menu.getTargetAltitude();
        double err = tgt - cur;
        int errColor = Math.abs(err) < 1.5 ? RadarGuiTheme.C_GREEN
                : Math.abs(err) < 8 ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_WARN;

        RadarGuiTheme.drawMetricTile(g, font, x, y + 12, 56, 28,
                "ALT", String.format("%.1f", cur),
                menu.isConnected() ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN);
        RadarGuiTheme.drawMetricTile(g, font, x + 60, y + 12, 56, 28,
                "TGT", String.format("%.1f", tgt), RadarGuiTheme.C_AMBER);
        RadarGuiTheme.drawMetricTile(g, font, x, y + 44, 56, 28,
                "ERR", String.format("%+.1f", err), errColor);
        RadarGuiTheme.drawMetricTile(g, font, x + 60, y + 44, 56, 28,
                "FORCE", formatForce(menu.getForceKN()),
                Math.abs(menu.getForceKN()) > 5 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED);

        double depth = SEA_Y - cur;
        RadarGuiTheme.drawInsetPanel(g, x, y + 76, 116, 22);
        String depthLabel = depth > 0.4 ? String.format("DEPTH  %.0fm", depth)
                : (depth < -0.4 ? String.format("ABOVE  +%.0fm", -depth) : "AT SURFACE");
        int depthColor = depth > 0.4 ? 0xFF6AB8E8 : RadarGuiTheme.C_GREEN;
        g.drawString(font, depthLabel, x + 6, y + 80, depthColor, false);
        float dProg = (float) Mth.clamp(depth / 70.0, 0.0, 1.0);
        RadarGuiTheme.drawProgressBar(g, x + 6, y + 91, 104, 4,
                depth > 0.4 ? 0xFF3A8AB8 : RadarGuiTheme.C_GREEN,
                depth > 0.4 ? dProg : 0.05f);
    }

    private static String formatForce(int kn) {
        int a = Math.abs(kn);
        if (a >= 10000) return String.format("%+.1f MN", kn / 1000.0);
        return String.format("%+d kN", kn);
    }

    private static String phaseName(int phase) {
        return switch (phase) {
            case 1 -> "RAMP";
            case 2 -> "CRUISE";
            case 3 -> "BRAKE";
            case 4 -> "HOLD";
            default -> "IDLE";
        };
    }

    private void renderThrustGauge(GuiGraphics g) {
        int x = leftPos + 196;
        int y = topPos + 24;
        int w = 44;
        int h = 110;
        RadarGuiTheme.drawSectionLabel(g, font, "THRUST", x, y - 2, w);
        int gy = y + 12;
        RadarGuiTheme.drawInsetPanel(g, x, gy, w, h);

        int mid = gy + h / 2;
        g.fill(x + 5, mid, x + w - 5, mid + 1, 0x4400E5FF);
        for (int i = 1; i <= 3; i++) {
            int uy = mid - (h / 2 - 10) * i / 3;
            int dy = mid + (h / 2 - 10) * i / 3;
            g.fill(x + 6, uy, x + 9, uy + 1, 0x3300E5FF);
            g.fill(x + 6, dy, x + 9, dy + 1, 0x3300E5FF);
        }

        float maxAbs = Math.max(2500f, Math.abs(smoothForce) * 1.2f + 300f);
        float n = Mth.clamp(smoothForce / maxAbs, -1f, 1f);
        int barH = (int) (Math.abs(n) * (h / 2 - 11));
        int fill = n >= 0 ? RadarGuiTheme.C_GREEN : C_DN;
        if (barH > 0) {
            if (n >= 0) {
                g.fill(x + 15, mid - barH, x + w - 15, mid, fill);
                g.fill(x + 15, mid - barH, x + w - 15, mid - barH + 2, 0x55FFFFFF);
            } else {
                g.fill(x + 15, mid + 1, x + w - 15, mid + 1 + barH, fill);
            }
        }
        if (Math.abs(n) > 0.04f) {
            int tipY = Mth.clamp(n >= 0 ? mid - barH - 3 : mid + barH + 3, gy + 11, gy + h - 13);
            g.fill(x + w / 2 - 3, tipY, x + w / 2 + 4, tipY + 1, fill);
        }

        g.drawCenteredString(font, "UP", x + w / 2, gy + 3, RadarGuiTheme.C_GREEN);
        g.drawCenteredString(font, "DN", x + w / 2, gy + h - 11, C_DN);
        String fv = Math.abs(smoothForce) >= 10000
                ? String.format("%.1fM", smoothForce / 1000f)
                : String.format("%.0f", smoothForce);
        g.drawCenteredString(font, fv, x + w / 2, mid - 4, RadarGuiTheme.C_TEXT);
    }

    private void renderStatusStrip(GuiGraphics g) {
        int x = leftPos + 70;
        int y = topPos + 128;
        int w = 170;
        RadarGuiTheme.drawStatusBar(g, x, y, w, 16);

        boolean ok = menu.isConnected();
        boolean auto = menu.isAutoControlEnabled();
        boolean ready = menu.isForceReady();
        boolean boMod = BeyondOxygenCompat.isLoaded();
        boolean breath = boMod && menu.isBoHint();

        int phase = menu.getPhase();
        int phaseColor = switch (phase) {
            case 1 -> RadarGuiTheme.C_AMBER;
            case 2 -> RadarGuiTheme.C_ACCENT;
            case 3 -> C_DN;
            case 4 -> RadarGuiTheme.C_GREEN;
            default -> RadarGuiTheme.C_MUTED;
        };
        RadarGuiTheme.drawChip(g, font, phaseName(phase), x + 3, y + 2, phaseColor);

        int lx = x + 48;
        RadarGuiTheme.drawLamp(g, lx, y + 4, 7, RadarGuiTheme.C_GREEN, ok);
        g.drawString(font, "LINK", lx + 10, y + 4, ok ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_MUTED, false);

        lx = x + 88;
        RadarGuiTheme.drawLamp(g, lx, y + 4, 7, RadarGuiTheme.C_ACCENT, auto && ready);
        g.drawString(font, "AUTO", lx + 10, y + 4, auto ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);

        lx = x + 128;
        RadarGuiTheme.drawLamp(g, lx, y + 4, 7, 0xFF4A9AD8, breath);
        String air = !boMod ? "NO BO" : (breath ? "AIR" : "VENT");
        g.drawString(font, air, lx + 10, y + 4,
                breath ? RadarGuiTheme.C_GREEN : RadarGuiTheme.C_WARN, false);
    }

    private void renderHint(GuiGraphics g) {
        g.fill(leftPos + 8, topPos + 148, leftPos + W - 8, topPos + 149, 0x3300E5FF);
        String tip = profileHovered
                ? "点击设定目标 · 滚轮±1 · Shift±5 · Ctrl±10"
                : "在左侧 PROFILE 点击/滚轮调节深度";
        g.drawString(font, tip, leftPos + 10, topPos + 151, RadarGuiTheme.C_MUTED, false);
    }

    private void renderHoverTips(GuiGraphics g, int mx, int my) {
        if (!isOverProfile(mx, my)) return;
        float yy = (float) mouseToAltitude(my);
        double depth = SEA_Y - yy;
        // 预览横线
        int x = profileLeft();
        int py = profileTop();
        int h = profileH();
        int w = profileW();
        int previewPx = Mth.clamp(py + yToPx(yy, h), py + 1, py + h - 2);
        g.fill(x + 2, previewPx, x + w - 2, previewPx + 1, 0x88FFFFFF);

        String tip = depth > 0
                ? String.format("设定 Y %.1f  (深 %.0fm)", yy, depth)
                : String.format("设定 Y %.1f", yy);
        g.renderTooltip(font, Component.literal(tip), mx, my);
    }

    private void updateButtons() {
        boolean ok = menu.isConnected();
        for (var w : this.children()) {
            if (w instanceof Button btn) btn.active = ok;
        }
        if (bAuto != null) {
            bAuto.setMessage(Component.literal(menu.isAutoControlEnabled() ? "ON" : "OFF"));
        }
    }

    private static int yToPx(float y, int h) {
        float t = clamp((y - MIN_Y) / (MAX_Y - MIN_Y), 0f, 1f);
        return (int) ((1f - t) * (h - 1));
    }

    private static float pxToY(int px, int h) {
        float t = 1f - clamp(px / (float) Math.max(1, h - 1), 0f, 1f);
        return MIN_Y + t * (MAX_Y - MIN_Y);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    private static int lerpColor(int a, int b, float t) {
        t = clamp(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int g = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}
}
