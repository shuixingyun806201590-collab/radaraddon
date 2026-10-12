package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.sonar.SonarPpiMap;
import com.yourname.radaraddon.client.sonar.SonarPpiHulls;
import com.yourname.radaraddon.menu.SonarMenu;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SonarActionPacket;
import com.yourname.radaraddon.network.SonarDataPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 声纳 GUI（PPI + 侧栏）。锁定点选几何在 {@link SonarPpiMap}，下一轮把绘制迁出本类。
 * 与墙屏共用 {@link SensorFeedCache}。
 */
public class SonarScreen extends AbstractContainerScreen<SonarMenu> {

    private int winW = 360;
    private int winH = 280;
    private int scopeSize = 220;
    private int sideX = 240;

    private static final int C_BG0 = 0xFF020C0A;
    private static final int C_BG1 = 0xFF061A16;
    private static final int C_WATER = 0xFF0A2E28;
    private static final int C_PHOS = 0xFF3DFF9A;
    private static final int C_PHOS_DIM = 0xFF1A6B48;
    private static final int C_RING = 0x3320FFAA;
    private static final int C_PULSE = 0xCC66FFCC;
    private static final int C_TEXT = 0xFFB8F0D0;
    private static final int C_MUTED = 0xFF4A8870;
    private static final int C_ACCENT = 0xFF2AFFAA;
    private static final int C_WARN = 0xFFFF6A4A;
    private static final int C_TRACK = 0xFFFFE066;
    private static final int C_HYDRO = 0xFFFF4050;
    private static final int C_HYDRO_IDLE = 0xFF2A6050;
    private static final int C_TERRAIN = 0xFF7CFFB0;

    private boolean powered = false;
    private SonarBlockEntity.Mode mode = SonarBlockEntity.Mode.PASSIVE;
    private float hydroYaw = 0f;
    private float range = 750f;
    private int seaLevel = 63;
    private final List<SonarContact> contacts = new ArrayList<>();
    private long lockedShipId = 0L;
    private long ownShipId = 0L;
    private double originX = 0, originY = 0, originZ = 0;

    private final float[] terrainDx = new float[SonarBlockEntity.TERRAIN_RAYS];
    private final float[] terrainDz = new float[SonarBlockEntity.TERRAIN_RAYS];
    private final float[] phosphor = new float[SonarBlockEntity.TERRAIN_RAYS];
    private final float[] ghostWx = new float[SonarBlockEntity.TERRAIN_RAYS];
    private final float[] ghostWz = new float[SonarBlockEntity.TERRAIN_RAYS];
    private float terrainPingR = SonarBlockEntity.TERRAIN_PING_START;
    private float terrainSliceY = Float.NaN;

    private float animPhase = 0f;
    private long lastMs = 0L;
    private float sweepAngle = 0f;

    private Button powerButton;
    private Button modeButton;
    private Button hudButton;
    /** ?????????? S2C ???????? OFF */
    private long powerGraceUntilMs = 0L;
    private boolean powerGraceValue = false;

    public SonarScreen(SonarMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = winW;
        imageHeight = winH;
        Arrays.fill(terrainDx, 0f);
        Arrays.fill(terrainDz, 0f);
        Arrays.fill(ghostWx, Float.NaN);
        Arrays.fill(ghostWz, Float.NaN);
    }

    private void applyAdaptiveLayout() {
        // ???????????????
        int[] wh = RadarGuiTheme.fitWindow(width, height, 0.82f, 320, 240);
        winW = wh[0];
        winH = wh[1];
        imageWidth = winW;
        imageHeight = winH;
        int chromeTop = 22;
        int chromeBot = 16;
        int innerH = winH - chromeTop - chromeBot;
        int sideW = Math.max(96, Math.min(110, winW / 4));
        scopeSize = Mth.clamp(Math.min(winW - sideW - 24, innerH), 160, 240);
        sideX = 8 + scopeSize + 10;
    }

    @Override
    protected void init() {
        applyAdaptiveLayout();
        super.init();
        // ??????????????? OFFLINE / PASSIVE
        pullFromCache();

        int x = leftPos + sideX;
        int y = topPos + 24;

        modeButton = Button.builder(Component.literal(modeLabel()), b -> toggleMode())
                .bounds(x, y + 12, 52, 16)
                .build();
        this.addRenderableWidget(modeButton);

        hudButton = Button.builder(Component.literal(hudLabel()), b -> toggleHud())
                .bounds(x + 54, y + 12, 34, 16)
                .build();
        this.addRenderableWidget(hudButton);

        powerButton = Button.builder(Component.literal(powerLabel()), b -> setPower(!powered))
                .bounds(x, y + 186, 88, 20)
                .build();
        this.addRenderableWidget(powerButton);

        RadarAddonNetwork.sendToServer(SonarActionPacket.sync(menu.getBlockPos()));
        RadarAddonNetwork.sendToServer(new com.yourname.radaraddon.network.RequestSyncPacket(menu.getBlockPos()));
        lastMs = System.currentTimeMillis();
    }

    private String modeLabel() {
        return mode == SonarBlockEntity.Mode.ACTIVE ? "ACTIVE" : "PASSIVE";
    }

    private String powerLabel() {
        return powered ? "ON / CLICK" : "OFF / CLICK";
    }

    private String hudLabel() {
        return com.yourname.radaraddon.client.sonar.SonarHudController.isActive(menu.getBlockPos()) ? "HUD*" : "HUD";
    }

    private void toggleHud() {
        com.yourname.radaraddon.client.sonar.SonarHudController.toggle(menu.getBlockPos());
        if (hudButton != null) hudButton.setMessage(Component.literal(hudLabel()));
    }

    private void toggleMode() {
        SonarBlockEntity.Mode next = mode == SonarBlockEntity.Mode.ACTIVE
                ? SonarBlockEntity.Mode.PASSIVE : SonarBlockEntity.Mode.ACTIVE;
        SensorFeedCache.setSonarMode(menu.getBlockPos(), next);
        mode = next;
        RadarAddonNetwork.sendToServer(SonarActionPacket.mode(menu.getBlockPos(), next));
        if (modeButton != null) modeButton.setMessage(Component.literal(modeLabel()));
    }

    private void setPower(boolean on) {
        SensorFeedCache.setSonarPowered(menu.getBlockPos(), on);
        powered = on;
        powerGraceValue = on;
        powerGraceUntilMs = System.currentTimeMillis() + 2000L;
        RadarAddonNetwork.sendToServer(SonarActionPacket.power(menu.getBlockPos(), on));
        if (powerButton != null) powerButton.setMessage(Component.literal(powerLabel()));
    }

    public void applyPacket(SonarDataPacket p) {
        pullFromCache();
    }

    private void pullFromCache() {
        SensorFeedCache.SonarFeed f = SensorFeedCache.getSonar(menu.getBlockPos());
        if (f == null) return;
        boolean inGrace = System.currentTimeMillis() < powerGraceUntilMs;
        powered = inGrace ? powerGraceValue : f.powered;
        mode = f.mode;
        hydroYaw = f.hydroYaw;
        range = f.range;
        seaLevel = f.seaLevel;
        lockedShipId = f.lockedShipId;
        ownShipId = f.ownShipId;
        originX = f.originX;
        originY = f.originY;
        originZ = f.originZ;
        contacts.clear();
        for (SonarContact c : f.contacts) {
            if (ownShipId > 0 && c.shipId() == ownShipId) continue;
            contacts.add(c);
        }
        if (f.terrainDx != null && f.terrainDz != null) {
            int n = Math.min(terrainDx.length, Math.min(f.terrainDx.length, f.terrainDz.length));
            System.arraycopy(f.terrainDx, 0, terrainDx, 0, n);
            System.arraycopy(f.terrainDz, 0, terrainDz, 0, n);
            if (n < terrainDx.length) {
                Arrays.fill(terrainDx, n, terrainDx.length, 0f);
                Arrays.fill(terrainDz, n, terrainDz.length, 0f);
            }
        }
        terrainPingR = f.terrainPingR;
        terrainSliceY = f.terrainSliceY;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        if (com.yourname.radaraddon.client.ClientDisconnectGuard.closeIfSessionGone()) return;
        pullFromCache();
        long now = System.currentTimeMillis();
        float dt = lastMs == 0 ? 0.05f : Math.min(0.1f, (now - lastMs) / 1000f);
        lastMs = now;
        float speed = mode == SonarBlockEntity.Mode.ACTIVE ? 1.35f : 0.55f;
        animPhase += dt * speed;
        sweepAngle = (sweepAngle + dt * (mode == SonarBlockEntity.Mode.ACTIVE ? 90f : 35f)) % 360f;
        updatePhosphor(dt);

        renderBackground(g);
        drawFrame(g);
        drawScope(g, mx, my);
        drawSidebar(g);
        drawHints(g);
        if (powerButton != null) {
            powerButton.setMessage(Component.literal(powerLabel()));
        }
        if (modeButton != null) {
            modeButton.setMessage(Component.literal(modeLabel()));
        }
        if (hudButton != null) {
            hudButton.setMessage(Component.literal(hudLabel()));
        }
        super.render(g, mx, my, pt);
    }

    private void updatePhosphor(float dt) {
        float liveDecay = (float) Math.pow(0.55, dt);
        float ghostDecay = (float) Math.pow(0.78, dt);
        if (mode != SonarBlockEntity.Mode.ACTIVE || !powered) {
            for (int i = 0; i < phosphor.length; i++) {
                phosphor[i] *= ghostDecay * 0.9f;
                if (phosphor[i] < 0.04f) {
                    phosphor[i] = 0f;
                    ghostWx[i] = Float.NaN;
                    ghostWz[i] = Float.NaN;
                }
            }
            return;
        }
        float pulseM = Math.max(SonarBlockEntity.TERRAIN_PING_START, terrainPingR);
        float band = Math.max(8f, (float) SonarBlockEntity.TERRAIN_RANGE * 0.045f);
        for (int i = 0; i < terrainDx.length; i++) {
            float dx = terrainDx[i];
            float dz = terrainDz[i];
            if (SensorFeedCache.SonarFeed.hasTerrainHit(dx, dz)) {
                ghostWx[i] = (float) (originX + dx);
                ghostWz[i] = (float) (originZ + dz);
                float td = (float) Math.sqrt(dx * dx + dz * dz);
                if (Math.abs(pulseM - td) < band) {
                    float peak = 1f - Math.abs(pulseM - td) / band;
                    phosphor[i] = Math.max(phosphor[i], 0.45f + peak * 0.55f);
                } else {
                    phosphor[i] = Math.max(phosphor[i], 0.55f);
                }
                phosphor[i] = Math.max(phosphor[i] * liveDecay, 0.35f);
            } else {
                phosphor[i] *= ghostDecay;
                if (phosphor[i] < 0.04f) {
                    phosphor[i] = 0f;
                    ghostWx[i] = Float.NaN;
                    ghostWz[i] = Float.NaN;
                }
            }
        }
    }

    private void drawFrame(GuiGraphics g) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + winW, y + winH, C_BG0);
        g.fill(x + 1, y + 1, x + winW - 1, y + 18, C_BG1);
        g.fill(x + 1, y + 17, x + winW - 1, y + 18, C_ACCENT);
        g.drawCenteredString(font, "SONAR  /  ACOUSTIC", x + winW / 2, y + 5, C_ACCENT);
        g.fill(x, y, x + winW, y + 1, 0x6600FFAA);
        g.fill(x, y + winH - 1, x + winW, y + winH, 0x6600FFAA);
        g.fill(x, y, x + 1, y + winH, 0x6600FFAA);
        g.fill(x + winW - 1, y, x + winW, y + winH, 0x6600FFAA);
    }

    private void drawScope(GuiGraphics g, int mx, int my) {
        int sx = leftPos + 8;
        int sy = topPos + 24;
        int cx = sx + scopeSize / 2;
        int cy = sy + scopeSize / 2;
        int r = scopeSize / 2 - 2;

        // ?????2~3 ????????????????????????
        fillCircle(g, cx, cy, r, C_WATER);
        fillCircle(g, cx, cy, (r * 2) / 3, 0xFF082820);
        fillCircle(g, cx, cy, r / 3, C_BG0);

        if (powered && mode == SonarBlockEntity.Mode.ACTIVE) {
            drawTerrainShadows(g, cx, cy, r);
        }

        // ????
        long seed = System.currentTimeMillis() / 50;
        for (int i = 0; i < 36; i++) {
            int n = (int) ((seed * 31 + i * 17) & 0x7fffffff);
            int px = sx + 3 + (n % (scopeSize - 6));
            int py = sy + 3 + ((n / (scopeSize - 6)) % (scopeSize - 6));
            int dx = px - cx, dy = py - cy;
            if (dx * dx + dy * dy > (r - 2) * (r - 2)) continue;
            int a = 0x10 + (n >> 8) % 0x18;
            g.fill(px, py, px + 1, py + 1, (a << 24) | 0x40FFAA);
        }

        for (int ring = 1; ring <= 4; ring++) {
            int rr = r * ring / 4;
            drawCircleOutline(g, cx, cy, rr, C_RING);
            if (powered) {
                float rm = range * ring / 4f;
                g.drawString(font, String.format("%.0f", rm), cx + 3, cy - rr + 2, C_MUTED, false);
            }
        }

        drawLine(g, cx - r + 4, cy, cx + r - 4, cy, 0x28FFFFFF);
        drawLine(g, cx, cy - r + 4, cx, cy + r - 4, 0x28FFFFFF);
        g.drawCenteredString(font, "N", cx, cy - r + 6, C_MUTED);
        g.drawString(font, "E", cx + r - 10, cy - 3, C_MUTED, false);
        g.drawString(font, "W", cx - r + 4, cy - 3, C_MUTED, false);

        if (powered && mode == SonarBlockEntity.Mode.ACTIVE) {
            float terrainMax = (float) SonarBlockEntity.TERRAIN_RANGE;
            float pulse = Math.max(0f, Math.min(1f, terrainPingR / terrainMax));
            int pr = (int) (r * pulse);
            int pa = (int) (0xA0 * (1f - pulse * 0.85f));
            drawCircleOutline(g, cx, cy, pr, (pa << 24) | (C_PULSE & 0x00FFFFFF));
            drawSweepWedge(g, cx, cy, r - 1, sweepAngle, 14f);
        }

        if (powered && mode == SonarBlockEntity.Mode.ACTIVE) {
            drawTerrainEchoes(g, cx, cy, r);
        }

        if (powered && mode == SonarBlockEntity.Mode.PASSIVE) {
            boolean hit = false;
            for (SonarContact c : contacts) {
                if (c.inHydroBeam()) { hit = true; break; }
            }
            int sectorCol = hit ? C_HYDRO : C_HYDRO_IDLE;
            drawSector(g, cx, cy, r - 1, hydroYaw, (float) SonarBlockEntity.HYDROPHONE_HALF_ANGLE, sectorCol);
            double rad = Math.toRadians(hydroYaw);
            int hx = cx + (int) (Math.cos(rad) * (r - 6));
            int hy = cy + (int) (Math.sin(rad) * (r - 6));
            g.fill(hx - 2, hy - 2, hx + 3, hy + 3, hit ? C_HYDRO : C_ACCENT);
        }

        if (!powered) {
            drawOwnShipMark(g, cx, cy);
            g.fill(sx, sy, sx + scopeSize, sy + scopeSize, 0xBB020808);
            g.drawCenteredString(font, "OFFLINE", cx, cy - 4, C_MUTED);
            return;
        }

        SonarPpiHulls.beginGuiFrame();
        g.enableScissor(sx, sy, sx + scopeSize, sy + scopeSize);
        drawOwnShip(g, cx, cy, r);
        for (SonarContact c : contacts) {
            if (ownShipId > 0 && c.shipId() == ownShipId) continue;
            var p = SonarPpiMap.worldToScope(c.x(), c.z(), originX, originZ, range, cx, cy, r - 8);
            if (p == null) continue;
            int px = p.x();
            int py = p.y();

            boolean isLocked = c.shipId() == lockedShipId;
            float snr = isLocked ? Math.max(c.snr(), 0.75f) : c.snr();
            if (!isLocked && snr < 0.06f) continue;

            int alpha = isLocked ? 0xF0 : (int) (0x28 + snr * 0xD0);
            int base = isLocked ? C_TRACK : lerpColor(C_PHOS_DIM, C_PHOS, snr);
            if (!isLocked && snr > 0.55f) {
                base = lerpColor(base, 0xFFE8FFF0, (snr - 0.55f) / 0.45f);
            }
            int col = (alpha << 24) | (base & 0x00FFFFFF);
            int fill = ((Math.max(0x40, alpha * 2 / 3)) << 24) | (base & 0x00FFFFFF);
            int edge = (Math.min(0xFF, alpha + 0x40) << 24) | (base & 0x00FFFFFF);

            var hull = SonarPpiHulls.drawGui(g, c.shipId(), originX, originZ, range, cx, cy, r - 8, fill, edge);
            if (hull.drawn() && hull.span() >= 5) {
                if (isLocked) {
                    drawCircleOutline(g, hull.cx(), hull.cy(), Math.max(6, hull.span() / 2 + 3), C_TRACK);
                    g.drawString(font, String.format("L %.0f", c.dist()), hull.maxX() + 4, hull.minY() - 2, C_TRACK, false);
                }
                continue;
            }

            int jx = 0, jy = 0;
            if (!isLocked && snr < 0.40f) {
                float jitter = 1f - snr;
                int j = (int) ((System.currentTimeMillis() / 50 + c.shipId()) % 5) - 2;
                jx = (int) (jitter * j);
                jy = (int) (jitter * ((j * 3) % 5 - 2));
            }

            float sizeF = isLocked ? 5.5f : (2.0f + snr * 3.5f);
            int size = Math.max(2, Math.round(sizeF));
            int qx = px + jx, qy = py + jy;
            g.fill(qx - size / 2, qy - size / 2, qx + size / 2 + 1, qy + size / 2 + 1, col);
            if (isLocked) {
                drawCircleOutline(g, qx, qy, size + 3, C_TRACK);
                g.drawString(font, String.format("L %.0f", c.dist()), qx + 6, qy - 4, C_TRACK, false);
            }
        }

        int scanY = sy + (int) ((animPhase * 40) % scopeSize);
        g.fill(sx + 2, scanY, sx + scopeSize - 2, scanY + 1, 0x1800FFAA);
        g.disableScissor();
    }

    private void drawOwnShip(GuiGraphics g, int cx, int cy, int r) {
        if (ownShipId > 0) {
            int fill = 0xAA1A6B48;
            int edge = C_ACCENT;
            var hull = SonarPpiHulls.drawGui(g, ownShipId, originX, originZ, range, cx, cy, r - 8, fill, edge);
            if (hull.drawn() && hull.span() >= 4) {
                g.fill(cx - 1, cy - 1, cx + 2, cy + 2, C_PHOS);
                return;
            }
        }
        drawOwnShipMark(g, cx, cy);
    }

    private void drawOwnShipMark(GuiGraphics g, int cx, int cy) {
        int[] xs = {cx, cx + 4, cx, cx - 4};
        int[] ys = {cy - 5, cy, cy + 5, cy};
        for (int i = 0; i < 4; i++) {
            drawLine(g, xs[i], ys[i], xs[(i + 1) % 4], ys[(i + 1) % 4], C_ACCENT);
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, C_PHOS);
    }

    private void drawTerrainEchoes(GuiGraphics g, int cx, int cy, int r) {
        float displayRange = (float) SonarBlockEntity.TERRAIN_RANGE;
        int n = phosphor.length;
        int[] order = new int[n];
        int count = 0;
        float[] ang = new float[n];
        int[] px = new int[n];
        int[] py = new int[n];
        float[] phs = new float[n];
        float[] tds = new float[n];
        for (int i = 0; i < n; i++) {
            float ph = phosphor[i];
            if (ph < 0.05f || Float.isNaN(ghostWx[i])) continue;
            float dx = (float) (ghostWx[i] - originX);
            float dz = (float) (ghostWz[i] - originZ);
            float td = (float) Math.sqrt(dx * dx + dz * dz);
            if (td < 0.5f || td > displayRange * 1.35f) continue;
            double a = Math.atan2(dz, dx);
            double nd = Math.min(1.0, td / displayRange);
            order[count] = count;
            ang[count] = (float) a;
            px[count] = cx + (int) (Math.cos(a) * nd * (r - 6));
            py[count] = cy + (int) (Math.sin(a) * nd * (r - 6));
            phs[count] = ph;
            tds[count] = td;
            count++;
        }
        for (int i = 1; i < count; i++) {
            int key = order[i];
            int j = i - 1;
            while (j >= 0 && ang[order[j]] > ang[key]) {
                order[j + 1] = order[j];
                j--;
            }
            order[j + 1] = key;
        }
        for (int k = 0; k < count; k++) {
            int i = order[k];
            float ph = phs[i];
            int alpha = (int) (0x28 + ph * 0xC0);
            int col = (alpha << 24) | (lerpColor(C_PHOS_DIM, C_TERRAIN, ph) & 0x00FFFFFF);
            int sz = ph > 0.7f ? 3 : (ph > 0.35f ? 2 : 1);
            g.fill(px[i] - sz / 2, py[i] - sz / 2, px[i] + sz / 2 + 1, py[i] + sz / 2 + 1, col);
            if (k > 0) {
                int p = order[k - 1];
                float dAng = ang[i] - ang[p];
                if (dAng < 0.55f && Math.abs(tds[i] - tds[p]) < displayRange * 0.18f) {
                    float linePh = Math.min(ph, phs[p]);
                    int lineA = (int) (0x40 + Math.min(linePh, 1f) * 0x90);
                    drawLine(g, px[p], py[p], px[i], py[i], (lineA << 24) | (C_TERRAIN & 0x00FFFFFF));
                }
            }
        }
        if (count >= 2) {
            int first = order[0];
            int last = order[count - 1];
            float wrap = (float) (ang[first] + Math.PI * 2 - ang[last]);
            if (wrap < 0.55f && Math.abs(tds[first] - tds[last]) < displayRange * 0.18f) {
                float edgePh = Math.min(phs[first], phs[last]);
                int lineA = (int) (0x40 + edgePh * 0x70);
                drawLine(g, px[last], py[last], px[first], py[first],
                        (lineA << 24) | (C_TERRAIN & 0x00FFFFFF));
            }
        }
    }

    private void drawTerrainShadows(GuiGraphics g, int cx, int cy, int r) {
        float displayRange = (float) SonarBlockEntity.TERRAIN_RANGE;
        for (int i = 0; i < phosphor.length; i += 4) {
            float ph = phosphor[i];
            if (ph < 0.08f || Float.isNaN(ghostWx[i])) continue;
            float dx = (float) (ghostWx[i] - originX);
            float dz = (float) (ghostWz[i] - originZ);
            float td = (float) Math.sqrt(dx * dx + dz * dz);
            if (td < 0.5f) continue;
            double a = Math.atan2(dz, dx);
            double nd = Math.min(1.0, td / displayRange);
            int x0 = cx + (int) (Math.cos(a) * nd * (r - 6));
            int y0 = cy + (int) (Math.sin(a) * nd * (r - 6));
            int x1 = cx + (int) (Math.cos(a) * (r - 2));
            int y1 = cy + (int) (Math.sin(a) * (r - 2));
            int alpha = (int) (0x18 + ph * 0x38);
            drawLine(g, x0, y0, x1, y1, (alpha << 24) | 0x041410);
        }
    }

    private void drawSweepWedge(GuiGraphics g, int cx, int cy, int radius, float yawDeg, float halfDeg) {
        int steps = 10;
        for (int i = -steps; i <= steps; i++) {
            float t = 1f - Math.abs(i) / (float) steps;
            int a = (int) (0x28 * t);
            double ang = Math.toRadians(yawDeg + halfDeg * i / steps);
            drawLine(g, cx, cy,
                    cx + (int) (Math.cos(ang) * radius),
                    cy + (int) (Math.sin(ang) * radius),
                    (a << 24) | 0x00AAFFCC);
        }
    }

    private void drawSidebar(GuiGraphics g) {
        int x = leftPos + sideX;
        int y = topPos + 24;

        g.drawString(font, "MODE", x, y, C_MUTED, false);
        int modeCol = mode == SonarBlockEntity.Mode.ACTIVE ? C_WARN : C_ACCENT;
        g.fill(x, y + 12, x + 3, y + 28, modeCol);

        g.drawString(font, "RANGE", x, y + 36, C_MUTED, false);
        g.drawString(font, String.format("%.0f m", range), x, y + 46, C_TEXT, false);

        g.drawString(font, "TERRAIN", x, y + 62, C_MUTED, false);
        if (mode == SonarBlockEntity.Mode.ACTIVE) {
            int hits = 0;
            for (int i = 0; i < terrainDx.length; i++) {
                if (SensorFeedCache.SonarFeed.hasTerrainHit(terrainDx[i], terrainDz[i])) hits++;
            }
            g.drawString(font, hits + " echo", x, y + 72, C_PHOS, false);
            g.drawString(font, String.format("<=%.0fm", SonarBlockEntity.TERRAIN_RANGE), x, y + 82, C_MUTED, false);
            float slice = Float.isNaN(terrainSliceY) ? (float) originY : terrainSliceY;
            int dep = Math.max(0, Math.round(seaLevel - slice));
            g.drawString(font, String.format("SLICE Y%.0f", slice), x, y + 92, C_ACCENT, false);
            g.drawString(font, "DEP " + dep + "m", x, y + 102, C_MUTED, false);
        } else {
            g.drawString(font, "need ACTIVE", x, y + 72, C_MUTED, false);
        }

        g.drawString(font, "SEA Y", x, y + 116, C_MUTED, false);
        g.drawString(font, Integer.toString(seaLevel), x, y + 126, C_TEXT, false);

        g.drawString(font, "LOCK", x, y + 142, C_MUTED, false);
        if (lockedShipId != 0) {
            g.fill(x, y + 152, x + 88, y + 168, 0xFF302010);
            g.drawCenteredString(font, "#" + lockedShipId, x + 44, y + 156, C_TRACK);
        } else {
            g.drawString(font, "NONE", x, y + 156, C_MUTED, false);
        }

        g.fill(x, y + 172, x + 88, y + 188, lockedShipId != 0 ? 0xFF401818 : 0xFF0A2018);
        g.drawCenteredString(font, lockedShipId != 0 ? "UNLOCK" : "-", x + 44, y + 176,
                lockedShipId != 0 ? C_WARN : C_MUTED);

        g.drawString(font, "PWR", x, y + 194, C_MUTED, false);

        g.drawString(font, "CNT " + contacts.size(), x, y + 220, contacts.isEmpty() ? C_MUTED : C_PHOS, false);

        if (mode == SonarBlockEntity.Mode.PASSIVE) {
            g.drawString(font, "HYDRO", x, y + 232, C_MUTED, false);
            g.drawString(font, String.format("%.0f", hydroYaw), x + 40, y + 232, C_HYDRO, false);
        }
    }

    private void drawHints(GuiGraphics g) {
        String tip = mode == SonarBlockEntity.Mode.ACTIVE
                ? "主动：滚轮升降地形切片 · 点击锁定 · HUD 关界面后看船体滤镜"
                : "被动：滚轮转水听器 · 点击回波锁定 · HUD 关界面后看船体滤镜";
        g.drawString(font, tip, leftPos + 8, topPos + winH - 12, C_MUTED, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int x = leftPos + sideX;
        int y = topPos + 24;
        if (lockedShipId != 0 && mx >= x && mx < x + 88 && my >= y + 172 && my < y + 188) {
            RadarAddonNetwork.sendToServer(SonarActionPacket.untrack(menu.getBlockPos(), lockedShipId));
            lockedShipId = 0;
            return true;
        }
        int sx = leftPos + 8;
        int sy = topPos + 24;
        if (!powered && button == 0
                && mx >= sx && mx < sx + scopeSize && my >= sy && my < sy + scopeSize) {
            setPower(true);
            return true;
        }
        if (button == 0 && powered) {
            Long hit = hitContact(mx, my);
            if (hit != null) {
                RadarAddonNetwork.sendToServer(SonarActionPacket.track(menu.getBlockPos(), hit));
                lockedShipId = (lockedShipId == hit) ? 0 : hit;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (powered && mode == SonarBlockEntity.Mode.PASSIVE) {
            hydroYaw = normalize(hydroYaw + (float) (delta > 0 ? -8 : 8));
            SensorFeedCache.setSonarHydroYaw(menu.getBlockPos(), hydroYaw);
            RadarAddonNetwork.sendToServer(SonarActionPacket.hydro(menu.getBlockPos(), hydroYaw));
            return true;
        }
        if (powered && mode == SonarBlockEntity.Mode.ACTIVE) {
            float cur = Float.isNaN(terrainSliceY) ? (float) originY : terrainSliceY;
            int step = SonarBlockEntity.TERRAIN_SCROLL_STEP;
            float next = cur + (float) (delta > 0 ? step : -step);
            next = Math.max(seaLevel - SonarBlockEntity.TERRAIN_MAX_DEPTH, Math.min(seaLevel, next));
            if (Math.abs(next - cur) >= 0.05f) {
                terrainSliceY = next;
                SensorFeedCache.setSonarTerrainSliceY(menu.getBlockPos(), next);
                RadarAddonNetwork.sendToServer(SonarActionPacket.terrainSlice(menu.getBlockPos(), next));
            }
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        // ?? P?MC ??????? P?? GUI / ????????
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_M) {
            toggleMode();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private Long hitContact(double mx, double my) {
        int sx = leftPos + 8;
        int sy = topPos + 24;
        int cx = sx + scopeSize / 2;
        int cy = sy + scopeSize / 2;
        int r = scopeSize / 2 - 2;
        return SonarPpiMap.hitContact(contacts, ownShipId, lockedShipId, originX, originZ, range,
                cx, cy, r - 8, mx, my);
    }

    private static float normalize(float a) {
        while (a > 180) a -= 360;
        while (a < -180) a += 360;
        return a;
    }

    private static void fillCircle(GuiGraphics g, int cx, int cy, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int half = (int) Math.sqrt(radius * radius - dy * dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
        }
    }

    private static void drawCircleOutline(GuiGraphics g, int cx, int cy, int radius, int color) {
        if (radius <= 0) return;
        int steps = Math.max(24, radius * 2);
        int px = cx + radius, py = cy;
        for (int i = 1; i <= steps; i++) {
            double a = i * Math.PI * 2 / steps;
            int x = cx + (int) Math.round(Math.cos(a) * radius);
            int y = cy + (int) Math.round(Math.sin(a) * radius);
            g.fill(Math.min(px, x), Math.min(py, y), Math.max(px, x) + 1, Math.max(py, y) + 1, color);
            px = x;
            py = y;
        }
    }

    private static void drawSector(GuiGraphics g, int cx, int cy, int radius, float yawDeg, float halfDeg, int color) {
        int steps = Math.max(8, (int) halfDeg);
        int aCol = (0x44 << 24) | (color & 0x00FFFFFF);
        for (int i = -steps; i <= steps; i++) {
            double a = Math.toRadians(yawDeg + halfDeg * i / steps);
            drawLine(g, cx, cy, cx + (int) (Math.cos(a) * radius), cy + (int) (Math.sin(a) * radius), aCol);
        }
        int edge = (0xAA << 24) | (color & 0x00FFFFFF);
        double a0 = Math.toRadians(yawDeg - halfDeg);
        double a1 = Math.toRadians(yawDeg + halfDeg);
        drawLine(g, cx, cy, cx + (int) (Math.cos(a0) * radius), cy + (int) (Math.sin(a0) * radius), edge);
        drawLine(g, cx, cy, cx + (int) (Math.cos(a1) * radius), cy + (int) (Math.sin(a1) * radius), edge);
    }

    private static void drawLine(GuiGraphics g, int x0, int y0, int x1, int y1, int color) {
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            g.fill(x0, y0, x0 + 1, y0 + 1, color);
            if (x0 == x1 && y0 == y1) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    private static int lerpColor(int a, int b, float t) {
        t = Mth.clamp(t, 0f, 1f);
        int ar = (a >> 16) & 0xFF, ag = (a >> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >> 16) & 0xFF, bg = (b >> 8) & 0xFF, bb = b & 0xFF;
        int r = (int) (ar + (br - ar) * t);
        int gc = (int) (ag + (bg - ag) * t);
        int bl = (int) (ab + (bb - ab) * t);
        return 0xFF000000 | (r << 16) | (gc << 8) | bl;
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {}

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {}
}
