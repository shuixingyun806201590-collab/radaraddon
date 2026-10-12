package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.menu.AIESMMenu;
import com.yourname.radaraddon.network.AiEsmConfigPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.RequestSyncPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * AI ESM：与玩家 ESM 同视觉语言，只读自动对抗状态。
 */
public class AIESMScreen extends AbstractContainerScreen<AIESMMenu> {
    private boolean powered = true;
    private int threatDirection = -1;
    private boolean isLocked = false;
    private int threatLevel = 0;
    private int chaffCooldown = 0;
    private int jammingCooldown = 0;
    private int jammingRemaining = 0;
    private int missileDir = -1;
    private boolean missileActive = false;
    private int interceptCd = 80;
    private int interceptSalvo = 2;
    private int interceptCdLeft = 0;
    private int interceptBurstLeft = 0;
    private EditBox interceptCdEdit;
    private EditBox interceptSalvoEdit;
    private int savedFlash = 0;

    private static final String[] DIRECTION_LABELS = {"东", "东南", "南", "西南", "西", "西北", "北", "东北"};
    private static final int C_ACCENT = RadarGuiTheme.C_ACCENT;
    private static final int C_TEXT = RadarGuiTheme.C_TEXT;
    private static final int C_WARN = RadarGuiTheme.C_WARN;
    private static final int C_GREEN = RadarGuiTheme.C_GREEN;
    private static final int C_AMBER = RadarGuiTheme.C_AMBER;
    private static final int C_MUTED = RadarGuiTheme.C_MUTED;

    public AIESMScreen(AIESMMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = 280;
        this.imageHeight = 340;
    }

    @Override
    protected void init() {
        int[] wh = RadarGuiTheme.fitWindow(this.width, this.height, 0.88f, 280, 330);
        this.imageWidth = wh[0];
        this.imageHeight = wh[1];
        super.init();
        int ix = this.leftPos + 12;
        int iy = this.topPos + this.imageHeight - 78;
        interceptCdEdit = new EditBox(this.font, ix + 88, iy, 40, 16, Component.literal(""));
        interceptCdEdit.setValue(String.valueOf(Math.max(1, interceptCd / 20)));
        interceptCdEdit.setMaxLength(4);
        interceptCdEdit.setFilter(s -> s.matches("[0-9]*") || s.isEmpty());
        this.addRenderableWidget(interceptCdEdit);
        interceptSalvoEdit = new EditBox(this.font, ix + 88, iy + 18, 40, 16, Component.literal(""));
        interceptSalvoEdit.setValue(String.valueOf(interceptSalvo));
        interceptSalvoEdit.setMaxLength(2);
        interceptSalvoEdit.setFilter(s -> s.matches("[0-9]*") || s.isEmpty());
        this.addRenderableWidget(interceptSalvoEdit);
        this.addRenderableWidget(Button.builder(Component.literal("保存拦截"), b -> sendIntercept()).bounds(ix + 134, iy, 70, 34).build());
        RadarAddonNetwork.INSTANCE.sendToServer(new RequestSyncPacket(menu.getBlockPos()));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g);
        RadarGuiTheme.drawWindow(g, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
        RadarGuiTheme.drawLamp(g, this.leftPos + 8, this.topPos + 5, 6, powered ? C_GREEN : C_WARN, powered);
        RadarGuiTheme.drawTitle(g, this.font, "AI ESM 自动对抗", this.leftPos, this.topPos, this.imageWidth);

        String chip = missileActive ? "MISSILE" : (threatLevel == 2 ? "FC LOCK" : (threatLevel == 1 ? "SEARCH" : "AUTO"));
        int chipColor = missileActive || threatLevel == 2 ? C_WARN : (threatLevel == 1 ? C_GREEN : C_ACCENT);
        RadarGuiTheme.drawChip(g, this.font, chip,
                this.leftPos + this.imageWidth - 10 - this.font.width(chip) - 8,
                this.topPos + 4, chipColor);

        int cx = this.leftPos + this.imageWidth / 2;
        int cy = this.topPos + 100;
        int r = Math.min(68, (this.imageWidth - 56) / 2);
        long t = System.currentTimeMillis();

        RadarGuiTheme.drawSectionLabel(g, this.font, "THREAT DISK", this.leftPos + 12, this.topPos + 22, 110);
        RadarGuiTheme.drawScopeWellClean(g, cx - r, cy - r, r * 2);
        RadarGuiTheme.drawRwrSectorBase(g, cx, cy, r - 2);
        g.fill(cx - 2, cy - 2, cx + 3, cy + 3, C_ACCENT);

        if (missileActive) {
            float pulse = (float) (0.35 + 0.35 * Math.sin(t / 90.0));
            int a = (int) (0x14 + 0x28 * pulse) << 24;
            g.fill(cx - r + 3, cy - r + 3, cx + r - 3, cy + r - 3, a | 0xFF3300);
            RadarGuiTheme.drawPulseRings(g, cx, cy, r / 2, 0xFF3300, t);
        }

        int activeDir = missileActive ? missileDir : threatDirection;
        for (int i = 0; i < 8; i++) {
            boolean isMissileDir = missileActive && missileDir == i;
            boolean isThreatDir = threatDirection == i && threatLevel > 0;
            if (isMissileDir || isThreatDir) {
                double start = i * 45.0;
                int fill = isMissileDir || threatLevel == 2
                        ? ((0x40 << 24) | 0xFF3300)
                        : ((0x28 << 24) | 0x00FF66);
                RadarGuiTheme.fillWedge(g, cx, cy, r - 2, start, start + 45, 3, fill);
                RadarGuiTheme.drawArc(g, cx, cy, r - 2, start, start + 45,
                        isMissileDir || threatLevel == 2 ? C_WARN : C_GREEN);
            }
            double labelAngle = Math.toRadians(i * 45.0 + 22.5);
            int lx = (int) (cx + (r + 12) * Math.cos(labelAngle));
            int ly = (int) (cy + (r + 12) * Math.sin(labelAngle));
            ly = Math.max(this.topPos + 34, Math.min(this.topPos + 175, ly));
            String label = DIRECTION_LABELS[i];
            int tw = this.font.width(label);
            int labelColor = isMissileDir || (isThreatDir && threatLevel == 2) ? C_WARN
                    : (isThreatDir ? C_GREEN : C_MUTED);
            g.drawString(this.font, label, lx - tw / 2, ly - 4, labelColor, false);
        }

        double sweep = (activeDir >= 0 && (missileActive || threatLevel > 0))
                ? activeDir * 45.0 + 22.5
                : (t % 4000L) / 4000.0 * 360.0;
        RadarGuiTheme.drawCleanSweep(g, cx, cy, r - 4, sweep);

        if (activeDir >= 0 && activeDir < 8 && (missileActive || threatLevel > 0)) {
            double mid = Math.toRadians(activeDir * 45.0 + 22.5);
            int tipX = (int) (cx + (r - 10) * Math.cos(mid));
            int tipY = (int) (cy + (r - 10) * Math.sin(mid));
            int tipColor = missileActive || threatLevel == 2 ? C_WARN : C_GREEN;
            RadarGuiTheme.drawDiamond(g, tipX, tipY, 3, tipColor);
        }

        int statusY = this.topPos + 178;
        int statusX = this.leftPos + 12;
        int statusW = this.imageWidth - 24;
        RadarGuiTheme.drawSectionLabel(g, this.font, "AUTO STATUS", statusX, statusY - 14, statusW);
        RadarGuiTheme.drawInsetPanel(g, statusX, statusY, statusW, 58);
        int y = statusY + 6;

        if (missileActive) {
            String dir = (missileDir >= 0 && missileDir < 8) ? DIRECTION_LABELS[missileDir] : "?";
            g.drawString(this.font, "导弹来袭 · " + dir, statusX + 6, y, C_WARN, false);
        } else if (threatLevel == 2) {
            String dir = (threatDirection >= 0 && threatDirection < 8) ? DIRECTION_LABELS[threatDirection] : "?";
            g.drawString(this.font, "火控锁定 · " + dir, statusX + 6, y, C_WARN, false);
        } else if (threatLevel == 1) {
            String dir = (threatDirection >= 0 && threatDirection < 8) ? DIRECTION_LABELS[threatDirection] : "?";
            g.drawString(this.font, "搜索照射 · " + dir, statusX + 6, y, C_GREEN, false);
        } else {
            g.drawString(this.font, "电磁环境安全", statusX + 6, y, C_GREEN, false);
        }
        y += 14;

        if (chaffCooldown > 0) {
            RadarGuiTheme.drawLabeledBar(g, this.font, "诱饵", statusX + 6, y, 80,
                    1f - Math.min(1f, chaffCooldown / 1200f), C_AMBER, "CD " + (chaffCooldown / 20) + "s", C_TEXT);
        } else {
            RadarGuiTheme.drawLabeledBar(g, this.font, "诱饵", statusX + 6, y, 80, 1f, C_GREEN, "就绪", C_TEXT);
        }
        y += 12;

        if (jammingRemaining > 0) {
            RadarGuiTheme.drawLabeledBar(g, this.font, "干扰·需舱", statusX + 6, y, 80,
                    Math.min(1f, jammingRemaining / 600f), C_WARN, (jammingRemaining / 20) + "s", C_TEXT);
        } else if (jammingCooldown > 0) {
            RadarGuiTheme.drawLabeledBar(g, this.font, "干扰·需舱", statusX + 6, y, 80,
                    1f - Math.min(1f, jammingCooldown / 3600f), C_AMBER, "CD " + (jammingCooldown / 20) + "s", C_TEXT);
        } else {
            RadarGuiTheme.drawLabeledBar(g, this.font, "干扰·需舱", statusX + 6, y, 80, 1f, C_GREEN, "就绪", C_TEXT);
        }
        y += 12;
        g.drawString(this.font, "模式: 全自动 · 拦截弹 portableantimissile", statusX + 6, y, C_MUTED, false);

        int ix = statusX;
        int iy = this.topPos + this.imageHeight - 78;
        RadarGuiTheme.drawSectionLabel(g, this.font, "APS INTERCEPT", ix, iy - 14, statusW);
        g.drawString(this.font, "冷却(s)", ix + 6, iy + 4, C_TEXT, false);
        g.drawString(this.font, "齐射", ix + 6, iy + 22, C_TEXT, false);
        String aps = interceptBurstLeft > 0
                ? ("发射中 x" + interceptBurstLeft)
                : (interceptCdLeft > 0 ? ("CD " + (interceptCdLeft / 20) + "s") : "就绪");
        int apsColor = interceptBurstLeft > 0 ? C_WARN : (interceptCdLeft > 0 ? C_AMBER : C_GREEN);
        g.drawString(this.font, aps, ix + 210, iy + 12, apsColor, false);
        if (savedFlash > 0) {
            savedFlash--;
            g.drawString(this.font, "§a已保存", ix + 210, iy + 26, C_GREEN, false);
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {}
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    public void updateState(int threatDir, boolean locked, int tLevel, int chaffCd, int jamCd, int jamRem, boolean pwr,
                            boolean deceptionAct, int deceptionCd, int deceptionRem,
                            int missileDir, boolean missileActive) {
        this.threatDirection = threatDir;
        this.isLocked = locked;
        this.threatLevel = tLevel;
        this.chaffCooldown = chaffCd;
        this.jammingCooldown = jamCd;
        this.jammingRemaining = jamRem;
        this.powered = pwr;
        this.missileDir = missileDir;
        this.missileActive = missileActive;
    }

    public void applyIntercept(int cdTicks, int salvo, int cdLeft, int burstLeft) {
        this.interceptCd = cdTicks;
        this.interceptSalvo = salvo;
        this.interceptCdLeft = cdLeft;
        this.interceptBurstLeft = burstLeft;
        if (interceptCdEdit != null && !interceptCdEdit.isFocused()) {
            interceptCdEdit.setValue(String.valueOf(Math.max(1, interceptCd / 20)));
        }
        if (interceptSalvoEdit != null && !interceptSalvoEdit.isFocused()) {
            interceptSalvoEdit.setValue(String.valueOf(interceptSalvo));
        }
    }

    private void sendIntercept() {
        try {
            int cdSec = Integer.parseInt(interceptCdEdit.getValue());
            int sal = Integer.parseInt(interceptSalvoEdit.getValue());
            interceptCd = Math.max(20, cdSec * 20);
            interceptSalvo = Math.max(1, sal);
            RadarAddonNetwork.INSTANCE.sendToServer(new AiEsmConfigPacket(menu.getBlockPos(), interceptCd, interceptSalvo));
            savedFlash = 40;
        } catch (Exception ignored) {}
    }
}
