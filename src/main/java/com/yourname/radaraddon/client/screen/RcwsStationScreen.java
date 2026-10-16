package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.network.RcwsActionPacket;
import com.yourname.radaraddon.network.RcwsNetwork;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import com.yourname.radaraddon.rcws.RcwsMountPose;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class RcwsStationScreen extends AbstractContainerScreen<RcwsStationMenu> {

    private static final int SIDE = 168;

    private float yaw;
    private float pitch = 8.0F;
    private float sens = 0.4F;
    private float zoom = 1.5F;
    private boolean thermal;
    private boolean stab;
    private Vec3 stabPoint;
    private float leadYaw;
    private float leadPitch;
    private boolean wasLocked;
    private boolean wasSlewing;
    private int seenNetSeq = Integer.MIN_VALUE;
    private long quietUntil;
    private int rangeM = -1;
    private boolean heavy;
    private boolean pod;
    private boolean seeded;
    private int feedX;
    private int feedY;
    private int feedW;
    private int feedH;

    private RadarGuiTheme.StyledButton fireBtn;
    private RadarGuiTheme.SelectableButton lockBtn;
    private RadarGuiTheme.SelectableButton laserBtn;
    private RadarGuiTheme.StyledButton heatBtn;
    private IffXpdrPanel iffPanel;

    public RcwsStationScreen(RcwsStationMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = 380;
        this.imageHeight = 214;
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
    }

    @Override
    protected void init() {
        com.yourname.radaraddon.client.LaserPodClientController.cancelArmedEnter();
        int[] fit = RadarGuiTheme.fitWindow(this.width, this.height, 0.96F, 360, 220);
        this.imageWidth = fit[0];
        this.imageHeight = fit[1];
        super.init();
        this.inventoryLabelY = 10000;
        this.titleLabelY = 10000;
        if (minecraft == null || minecraft.player == null) return;
        var hand = minecraft.player.getMainHandItem();
        if (!ModernCannonScopeBind.isRcws(hand)) hand = minecraft.player.getOffhandItem();
        sens = ModernCannonScopeBind.sensitivity(hand);
        seedFromStation();
        layoutFeed();
        int sideX = leftPos + 8 + feedW + 8;
        int sideW = leftPos + imageWidth - 8 - sideX;
        int bh = 16;
        int by = topPos + imageHeight - 12 - bh * 3 - 8;
        fireBtn = new RadarGuiTheme.StyledButton(sideX, by, sideW, bh, Component.literal("射击"), b -> send(1, 0, 0));
        lockBtn = new RadarGuiTheme.SelectableButton(sideX, by + bh + 3, (sideW - 4) / 2, bh,
                Component.literal("锁定"), b -> send(2, 0, 0), () -> {
                    RcwsStationBlockEntity station = station();
                    return station != null && station.lockShip() > 0L;
                });
        laserBtn = new RadarGuiTheme.SelectableButton(sideX + (sideW - 4) / 2 + 4, by + bh + 3,
                sideW - (sideW - 4) / 2 - 4, bh, Component.literal("激光"), b -> send(3, 0, 0), () -> {
                    RcwsStationBlockEntity station = station();
                    return station != null && station.lasing();
                });
        heatBtn = new RadarGuiTheme.StyledButton(sideX, by + (bh + 3) * 2, sideW, bh,
                Component.literal("HEAT"), b -> send(4, 0, 0));
        addRenderableWidget(fireBtn);
        addRenderableWidget(lockBtn);
        addRenderableWidget(laserBtn);
        addRenderableWidget(heatBtn);
        iffPanel = new IffXpdrPanel().create(font, () -> send(7, parseIff(), 0));
        addRenderableWidget(iffPanel.box);
        addRenderableWidget(iffPanel.setBtn);
        addRenderableWidget(iffPanel.clrBtn);
        boolean showHeavy = heavy;
        lockBtn.visible = showHeavy;
        laserBtn.visible = showHeavy;
        heatBtn.visible = showHeavy && !pod;
        boolean showIff = heavy;
        iffPanel.box.visible = showIff;
        iffPanel.setBtn.visible = showIff;
        iffPanel.clrBtn.visible = showIff;
        if (showIff) iffPanel.layout(leftPos + 8, topPos + imageHeight - 24);
    }

    private float pitchLo() {
        if (pod) return RcwsStationBlockEntity.POD_PITCH_MIN;
        if (heavy) return RcwsStationBlockEntity.HEAVY_PITCH_MIN;
        return RcwsStationBlockEntity.PITCH_MIN;
    }

    private float pitchHi() {
        if (pod) return RcwsStationBlockEntity.POD_PITCH_MAX;
        if (heavy) return RcwsStationBlockEntity.HEAVY_PITCH_MAX;
        return RcwsStationBlockEntity.PITCH_MAX;
    }

    private int parseIff() {
        if (iffPanel == null || iffPanel.box == null) return 0;
        String text = iffPanel.box.getValue().trim();
        if (text.isEmpty()) return 0;
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private void layoutFeed() {
        int title = 12;
        int keys = 26;
        int rail = heavy ? Math.max(150, Math.round(imageWidth * 0.28F))
                : Math.max(92, Math.round(imageWidth * 0.28F) - 6);
        feedX = leftPos + 4;
        feedY = topPos + title;
        feedW = Math.max(120, imageWidth - 8 - rail);
        feedH = Math.max(72, imageHeight - title - keys);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (minecraft == null || minecraft.player == null) return;
        if (!seeded) seedFromStation();
        if (lockBtn != null) {
            lockBtn.visible = heavy;
            laserBtn.visible = heavy;
            heatBtn.visible = heavy && !pod;
            if (iffPanel != null) {
                iffPanel.box.visible = heavy;
                iffPanel.setBtn.visible = heavy;
                iffPanel.clrBtn.visible = heavy;
                if (heavy) iffPanel.layout(leftPos + 8, topPos + imageHeight - 24);
                RcwsStationBlockEntity shown = station();
                if (heavy && shown != null && !iffPanel.box.isFocused()) {
                    String want = shown.iffCode() <= 0 ? "" : String.format("%04d", shown.iffCode());
                    if (!want.equals(iffPanel.box.getValue())) iffPanel.box.setValue(want);
                }
            }
            RcwsStationBlockEntity station = station();
            heatBtn.active = station == null || station.heatLeft() <= 0;
        }
        long window = minecraft.getWindow().getWindow();
        float step = sens * 4.0F;
        float dYaw = 0.0F;
        float dPitch = 0.0F;
        boolean slewing = false;
        if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_A)) {
            dYaw -= step;
            slewing = true;
        }
        if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_D)) {
            dYaw += step;
            slewing = true;
        }
        if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_W)) {
            dPitch -= step;
            slewing = true;
        }
        if (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_S)) {
            dPitch += step;
            slewing = true;
        }
        RcwsStationBlockEntity lockedStation = station();
        boolean locked = heavy && lockedStation != null && lockedStation.lockShip() > 0L;
        if (locked && !wasLocked) {
            leadYaw = 0.0F;
            leadPitch = 0.0F;
        }
        if (!locked) {
            leadYaw = 0.0F;
            leadPitch = 0.0F;
        }
        wasLocked = locked;
        float nextYaw = Mth.wrapDegrees(yaw + dYaw);
        float nextPitch = Mth.clamp(pitch + dPitch, pitchLo(), pitchHi());
        // R2: the server owns stabiliser and lock tracking. Below is display prediction only; what goes to the
        // server is the world direction while slewing, the STB switch and the hand offset on a lock.
        long now = minecraft.level == null ? 0L : minecraft.level.getGameTime();
        float[] track = locked ? trackLock() : null;
        boolean tracking = track != null;
        if (locked) {
            if (tracking) {
                float sentYaw = leadYaw;
                float sentPitch = leadPitch;
                leadYaw = Mth.wrapDegrees(leadYaw + dYaw);
                float roomLo = pitchLo() - track[1];
                float roomHi = pitchHi() - track[1];
                leadPitch = Mth.clamp(leadPitch + dPitch, roomLo, roomHi);
                nextYaw = Mth.wrapDegrees(track[0] + leadYaw);
                nextPitch = Mth.clamp(track[1] + leadPitch, pitchLo(), pitchHi());
                if (leadYaw != sentYaw || leadPitch != sentPitch) send(RcwsActionPacket.LEAD, leadYaw, leadPitch);
            }
        } else if (stab && !slewing && stabPoint != null) {
            float[] held = holdStab();
            if (held != null) {
                nextYaw = held[0];
                nextPitch = held[1];
            }
        } else if (!stab && !slewing && lockedStation != null && now >= quietUntil
                && lockedStation.netSeq() != seenNetSeq) {
            // Riding the hull: the server's mount angles are final once our last slew report has landed.
            seenNetSeq = lockedStation.netSeq();
            nextYaw = lockedStation.netYaw();
            nextPitch = Mth.clamp(lockedStation.netPitch(), pitchLo(), pitchHi());
        }
        yaw = nextYaw;
        pitch = nextPitch;
        if (!tracking && slewing) {
            sendWorldAim(RcwsActionPacket.AIM_SLEW);
        } else if (!tracking && wasSlewing) {
            sendWorldAim(RcwsActionPacket.AIM_SETTLE);
            quietUntil = now + 10L;
        }
        wasSlewing = slewing && !tracking;
        preview();
        if (GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS && mouseOverFeed()) {
            send(1, 0, 0);
        }
        RcwsStationBlockEntity station = station();
        if (station != null && minecraft.level != null) {
            Vec3 eye = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                    RcwsMountPose.optic(menu.pos(), station.getBlockState(), yaw, pitch));
            Vec3 dir = RcwsMountPose.worldLook(minecraft.level, menu.pos(), yaw, pitch);
            if (stab && slewing) captureStab(eye, dir);
            else probeRange(eye, dir);
            float[] cam = RcwsMountPose.yawPitch(dir);
            RcwsFeedCapture.request(eye, cam[0], cam[1], zoom, thermal);
        }
    }

    /** F 锁定后镜头盯住落点，WASD 叠在上面做提前量。 */
    private float[] trackLock() {
        if (minecraft == null || minecraft.level == null) return null;
        RcwsStationBlockEntity station = station();
        if (station == null || station.lockShip() <= 0L) return null;
        Object ship = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipById(minecraft.level, station.lockShip());
        if (ship == null) return null;
        Vec3 aim = null;
        if (station.lockLocal()) {
            aim = com.yourname.radaraddon.vs2.VS2ReflectionHelper.shipyardPosToWorld(
                    ship, station.lockLx(), station.lockLy(), station.lockLz());
        }
        if (aim == null) aim = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipPos(ship);
        if (aim == null) return null;
        Vec3 eye = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                RcwsMountPose.optic(menu.pos(), station.getBlockState(), yaw, pitch));
        if (eye == null) return null;
        Vec3 to = aim.subtract(eye);
        if (to.lengthSqr() < 1.0E-4) return null;
        Vec3 local = RcwsMountPose.localDir(minecraft.level, menu.pos(), to.normalize());
        if (local == null) return null;
        float[] yp = RcwsMountPose.yawPitch(local);
        yp[1] = Mth.clamp(yp[1], pitchLo(), pitchHi());
        return yp;
    }

    /** 载具在动时，把炮口拧回世界落点。 */
    private float[] holdStab() {
        if (minecraft == null || minecraft.level == null || stabPoint == null) return null;
        RcwsStationBlockEntity station = station();
        if (station == null) return null;
        Vec3 eye = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                RcwsMountPose.optic(menu.pos(), station.getBlockState(), yaw, pitch));
        if (eye == null) return null;
        Vec3 to = stabPoint.subtract(eye);
        if (to.lengthSqr() < 1.0E-4) return null;
        Vec3 local = RcwsMountPose.localDir(minecraft.level, menu.pos(), to.normalize());
        if (local == null) return null;
        float[] yp = RcwsMountPose.yawPitch(local);
        yp[1] = Mth.clamp(yp[1], pitchLo(), pitchHi());
        return yp;
    }

    private void captureStab(Vec3 eye, Vec3 dir) {
        if (eye == null || dir == null || dir.lengthSqr() < 1.0E-8 || minecraft == null || minecraft.level == null) {
            return;
        }
        Vec3 aim = dir.normalize();
        long skip = RcwsMountPose.ownShip(minecraft.level, menu.pos());
        WorldShipRayHit hit = WorldShipRayClip.clip(minecraft.level, eye, eye.add(aim.scale(256.0)), skip);
        stabPoint = hit.miss() ? eye.add(aim.scale(256.0)) : hit.location();
        rangeM = hit.miss() ? -1 : (int) eye.distanceTo(hit.location());
    }

    private void probeRange(Vec3 eye, Vec3 dir) {
        if (eye == null || dir == null || dir.lengthSqr() < 1.0E-8 || minecraft == null || minecraft.level == null) {
            rangeM = -1;
            return;
        }
        long skip = RcwsMountPose.ownShip(minecraft.level, menu.pos());
        WorldShipRayHit hit = WorldShipRayClip.clip(minecraft.level, eye,
                eye.add(dir.normalize().scale(256.0)), skip);
        rangeM = hit.miss() ? -1 : (int) eye.distanceTo(hit.location());
    }

    private boolean mouseOverFeed() {
        if (minecraft == null) return false;
        double sw = minecraft.getWindow().getScreenWidth();
        double sh = minecraft.getWindow().getScreenHeight();
        if (sw <= 0 || sh <= 0) return false;
        double mx = minecraft.mouseHandler.xpos() * this.width / sw;
        double my = minecraft.mouseHandler.ypos() * this.height / sh;
        return mx >= feedX && mx < feedX + feedW && my >= feedY && my < feedY + feedH;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && heavy && iffPanel != null && iffPanel.clickDigits(this, mx, my)) return true;
        if (button == 0) {
            for (RcwsClickZone zone : clickZones) {
                if (zone.contains(mx, my)) {
                    zone.action().run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_F && heavy) {
            send(2, 0, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_L && heavy) {
            send(3, 0, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_R && heavy && !pod) {
            send(4, 0, 0);
            return true;
        }
        if (key == GLFW.GLFW_KEY_T) {
            stab = !stab;
            send(RcwsActionPacket.STAB, stab ? 1.0F : 0.0F, 0.0F);
            if (stab) {
                RcwsStationBlockEntity station = station();
                if (station != null && minecraft != null && minecraft.level != null) {
                    Vec3 eye = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                            RcwsMountPose.optic(menu.pos(), station.getBlockState(), yaw, pitch));
                    captureStab(eye, RcwsMountPose.worldLook(minecraft.level, menu.pos(), yaw, pitch));
                }
            } else {
                stabPoint = null;
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_N) {
            thermal = !thermal;
            return true;
        }
        if (key == GLFW.GLFW_KEY_G && heavy) {
            send(6, 0, 0);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (hasControlDown()) {
            sens = Mth.clamp(sens + (float) delta * 0.05F, 0.05F, 4.0F);
            send(5, sens, 0);
            return true;
        }
        float factor = delta > 0.0 ? 1.15F : (1.0F / 1.15F);
        zoom = Mth.clamp(zoom * factor, 1.5F, 10.0F);
        return true;
    }

    @Override
    public void onClose() {
        RcwsFeedCapture.clear();
        super.onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, this.width, this.height, 0xCC05080A);
        super.render(g, mx, my, partial);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        layoutFeed();
        hideLegacyButtons();
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0A0E10);
        RcwsHudPaint.box(g, x, y, x + imageWidth - 1, y + imageHeight - 1, RcwsHudPaint.RAIL_EDGE);
        drawTitleBar(g, x, y);
        g.fill(feedX, feedY, feedX + feedW, feedY + feedH, 0xFF000000);
        RcwsFeedCapture.draw(g, feedX, feedY, feedW, feedH);
        g.enableScissor(feedX, feedY, feedX + feedW, feedY + feedH);
        drawAzimuth(g, feedX, feedY, feedW);
        drawPitchLadder(g, feedX + feedW - 22, feedY + 16, feedH - 28);
        drawCross(g, feedX, feedY, feedW, feedH, thermal);
        drawLead(g);
        drawFeedReadout(g, feedX, feedY, feedW, feedH);
        g.disableScissor();
        int sx = feedX + feedW + 4;
        int sw = x + imageWidth - 4 - sx;
        drawRail(g, sx, feedY, sw, feedH);
        drawKeyRow(g, x + 4, y + imageHeight - 24, imageWidth - 8);
    }

    private void drawAzimuth(GuiGraphics g, int x, int y, int w) {
        int band = 14;
        g.fill(x, y, x + w, y + band, 0x88050A08);
        float px = w / 30.0F;
        int cx = x + w / 2;
        for (int d = -15; d <= 15; d++) {
            int deg = Math.floorMod(Math.round(yaw) + d, 360);
            int tx = cx + Math.round(d * px);
            if (tx < x + 4 || tx > x + w - 4) continue;
            int tick = deg % 10 == 0 ? 6 : 3;
            if (deg % 5 != 0 && deg % 10 != 0) continue;
            RcwsHudPaint.vLine(g, tx, y + band - tick, y + band - 1, RcwsHudPaint.SYM_DIM);
            if (deg % 10 == 0 && Math.abs(d) > 2) {
                String label = String.format("%03d", deg);
                RcwsHudPaint.centered(g, font, label, tx, y + 1, RcwsHudPaint.SYM_DIM);
            }
        }
        String now = String.format("%03d", Math.floorMod(Math.round(yaw), 360));
        int nw = font.width(now) + 6;
        RcwsHudPaint.box(g, cx - nw / 2, y + 1, cx + nw / 2, y + 11, RcwsHudPaint.SYM);
        RcwsHudPaint.centered(g, font, now, cx, y + 3, RcwsHudPaint.SYM);
        int tri = cx;
        RcwsHudPaint.hLine(g, tri - 3, tri + 3, y + band, RcwsHudPaint.SYM);
        RcwsHudPaint.vLine(g, tri, y + band - 3, y + band, RcwsHudPaint.SYM);
    }

    private void drawPitchLadder(GuiGraphics g, int x, int y, int h) {
        float lo = pitchLo();
        float hi = pitchHi();
        int cx = x + 8;
        RcwsHudPaint.vLine(g, cx, y, y + h, RcwsHudPaint.SYM_DIM);
        for (int mark = Math.round(lo / 10f) * 10; mark <= hi; mark += 10) {
            float t = (mark - lo) / (hi - lo);
            int ty = y + h - Math.round(t * h);
            if (ty < y + 2 || ty > y + h - 2) continue;
            RcwsHudPaint.hLine(g, cx - 5, cx, ty, RcwsHudPaint.SYM_DIM);
            RcwsHudPaint.text(g, font, Integer.toString(mark), cx + 3, ty - 4, RcwsHudPaint.SYM_DIM);
        }
        float cur = (pitch - lo) / (hi - lo);
        int py = y + h - Math.round(Mth.clamp(cur, 0f, 1f) * h);
        RcwsHudPaint.hLine(g, cx - 7, cx + 2, py, RcwsHudPaint.SYM);
        RcwsHudPaint.vLine(g, cx - 7, py - 2, py + 2, RcwsHudPaint.SYM);
    }

    private void drawFeedReadout(GuiGraphics g, int x, int y, int w, int h) {
        double fov = 70.0 / Math.max(1.5, zoom);
        String ch = thermal ? "WHOT" : "TV";
        RcwsHudPaint.text(g, font, ch + "  " + fovName() + String.format(" %.1f°", fov), x + 4, y + 16, RcwsHudPaint.SYM);
        int stbW = font.width("STB") + 6;
        int sx = x + w - 6 - stbW;
        RcwsHudPaint.box(g, sx, y + 15, sx + stbW, y + 25, stab ? RcwsHudPaint.SYM : RcwsHudPaint.SYM_DIM);
        RcwsHudPaint.text(g, font, "STB", sx + 3, y + 17, stab ? RcwsHudPaint.SYM : RcwsHudPaint.SYM_DIM);

        drawHullIcon(g, x + 5, y + h - 28);
        String rel = String.format("相对船头 %03.0f°", Math.floorMod(Math.round(yaw), 360) * 1.0);
        RcwsHudPaint.text(g, font, rel, x + 28, y + h - 26, RcwsHudPaint.SYM_DIM);
        RcwsHudPaint.text(g, font, String.format("俯仰 %+.1f°", pitch), x + 28, y + h - 16, RcwsHudPaint.SYM_DIM);

        String lrf = rangeM < 0 ? "LRF  ----" : String.format(java.util.Locale.ROOT, "LRF  %,d m", rangeM);
        int lx = x + w - 6 - font.width(lrf);
        RcwsHudPaint.text(g, font, lrf, lx, y + h - 26, RcwsHudPaint.SYM);
        RcwsStationBlockEntity station = station();
        int gun = station == null ? 0 : station.gunLeft();
        int ammo = station == null ? 0 : station.gunAmmo();
        if (ammo <= 0) {
            RcwsHudPaint.cautionBadge(g, font, "NO AMMO", x + w - 6 - font.width("NO AMMO"), y + h - 16);
        } else if (gun > 0) {
            String wait = String.format(java.util.Locale.ROOT, "%.1f s", gun / 20.0F);
            RcwsHudPaint.cautionBadge(g, font, wait, x + w - 6 - font.width(wait), y + h - 16);
        } else {
            RcwsHudPaint.invertText(g, font, "RDY", x + w - 6 - font.width("RDY"), y + h - 16);
        }
    }

    private void drawHullIcon(GuiGraphics g, int x, int y) {
        int w = 18, h = 12;
        RcwsHudPaint.box(g, x, y, x + w, y + h, RcwsHudPaint.SYM_DIM);
        g.fill(x + 2, y + 3, x + w - 2, y + h - 3, 0x66F2F2F2);
        double a = Math.toRadians(yaw);
        int cx = x + w / 2, cy = y + h / 2;
        int ex = cx + (int) Math.round(Math.sin(a) * 7);
        int ey = cy - (int) Math.round(Math.cos(a) * 5);
        RcwsHudPaint.hLine(g, cx, ex, cy, RcwsHudPaint.SYM);
        RcwsHudPaint.vLine(g, ex, cy, ey, RcwsHudPaint.SYM);
    }

    private void drawCross(GuiGraphics g, int x, int y, int w, int h, boolean hot) {
        int cx = x + w / 2;
        int cy = y + h / 2;
        int gap = 7;
        int arm = Math.max(18, Math.round(w * 0.16F));
        int up = Math.max(16, Math.round(h * 0.22F));
        int down = Math.max(10, Math.round(h * 0.12F));
        int c = RcwsHudPaint.SYM;
        RcwsHudPaint.hLine(g, cx - arm, cx - gap, cy, c);
        RcwsHudPaint.hLine(g, cx + gap, cx + arm, cy, c);
        RcwsHudPaint.vLine(g, cx, cy - up, cy - gap, c);
        RcwsHudPaint.vLine(g, cx, cy + gap, cy + down, c);
        int[] marks = {500, 1000, 1500};
        for (int i = 0; i < marks.length; i++) {
            int ty = cy + down + 6 + i * 10;
            if (ty > y + h - 8) break;
            RcwsHudPaint.hLine(g, cx - 4, cx + 4, ty, RcwsHudPaint.SYM_DIM);
            RcwsHudPaint.text(g, font, Integer.toString(marks[i]), cx + 6, ty - 4, RcwsHudPaint.SYM_DIM);
        }
    }

    /** 锁定后：目标框、提前量空心圆。十字仍是炮口，套到圆上再开火。 */
    private void drawLead(GuiGraphics g) {
        if (minecraft == null || minecraft.level == null) return;
        RcwsStationBlockEntity station = station();
        if (station == null || station.lockShip() <= 0L) return;
        Object ship = VS2ReflectionHelper.getShipById(minecraft.level, station.lockShip());
        if (ship == null) return;
        Vec3 target = null;
        if (station.lockLocal()) {
            target = VS2ReflectionHelper.shipyardPosToWorld(
                    ship, station.lockLx(), station.lockLy(), station.lockLz());
        }
        if (target == null) target = VS2ReflectionHelper.getShipPos(ship);
        if (target == null) return;
        Vec3 vel = station.lockVel();
        if (vel == null) vel = Vec3.ZERO;
        Vec3 muzzle = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                RcwsMountPose.muzzle(menu.pos(), station.getBlockState(), yaw, pitch));
        Vec3 eye = RcwsMountPose.worldPoint(minecraft.level, menu.pos(),
                RcwsMountPose.optic(menu.pos(), station.getBlockState(), yaw, pitch));
        Vec3 forward = RcwsMountPose.worldLook(minecraft.level, menu.pos(), yaw, pitch);
        if (muzzle == null || eye == null || forward == null || forward.lengthSqr() < 1.0E-8) return;
        forward = forward.normalize();
        int[] tgt = projectSight(eye, forward, target);
        if (tgt == null) return;
        int hw = 10, hh = 7;
        RcwsHudPaint.box(g, tgt[0] - hw, tgt[1] - hh, tgt[0] + hw, tgt[1] + hh, RcwsHudPaint.SYM);
        double kn = vel.length() * 1.943844;
        String slug = VS2ReflectionHelper.getShipSlug(ship);
        if (slug == null || slug.isEmpty()) slug = "船";
        RcwsHudPaint.centered(g, font, String.format(java.util.Locale.ROOT, "TRK %s · %.0f kn", slug, kn),
                tgt[0], tgt[1] - hh - 10, RcwsHudPaint.SYM);
        RcwsBallistics.Spec spec = heavy ? RcwsBallistics.CANNON : RcwsBallistics.MG;
        RcwsBallistics.Intercept lead = RcwsBallistics.lead(
                new RcwsBallistics.Vec3d(muzzle.x, muzzle.y, muzzle.z),
                new RcwsBallistics.Vec3d(target.x, target.y, target.z),
                new RcwsBallistics.Vec3d(vel.x, vel.y, vel.z),
                RcwsBallistics.Vec3d.ZERO, spec);
        if (lead == null || !lead.hit()) {
            String miss = lead != null && lead.reason() == RcwsBallistics.Reason.OUT_OF_RANGE ? "超射程" : "无解";
            RcwsHudPaint.text(g, font, miss, tgt[0] + hw + 4, tgt[1] - 4, RcwsHudPaint.CAUTION);
            return;
        }
        Vec3 pip = new Vec3(lead.aimPoint().x(), lead.aimPoint().y(), lead.aimPoint().z());
        int[] at = projectSight(eye, forward, pip);
        if (at != null) {
            ring(g, at[0], at[1], 6, RcwsHudPaint.SYM);
            RcwsHudPaint.text(g, font, String.format(java.util.Locale.ROOT, "LEAD  %.1fs", lead.timeSec()),
                    at[0] + 8, at[1] - 4, RcwsHudPaint.SYM_DIM);
        }
    }

    private int[] projectSight(Vec3 eye, Vec3 forward, Vec3 world) {
        Vec3 to = world.subtract(eye);
        double z = to.dot(forward);
        if (z < 0.35) return null;
        Vec3 right = forward.cross(new Vec3(0.0, 1.0, 0.0));
        if (right.lengthSqr() < 1.0E-6) right = new Vec3(1.0, 0.0, 0.0);
        else right = right.normalize();
        Vec3 up = right.cross(forward);
        if (up.lengthSqr() < 1.0E-6) return null;
        up = up.normalize();
        double x = to.dot(right);
        double y = to.dot(up);
        double vFov = Math.toRadians(70.0 / Math.max(1.5, RcwsFeedCapture.shownZoom()));
        double aspect = RcwsFeedCapture.FEED_W / (double) RcwsFeedCapture.FEED_H;
        double tanV = Math.tan(vFov * 0.5);
        double tanH = tanV * aspect;
        if (tanV < 1.0E-4 || tanH < 1.0E-4) return null;
        double ndcX = x / (z * tanH);
        double ndcY = y / (z * tanV);
        if (Math.abs(ndcX) > 1.6 || Math.abs(ndcY) > 1.6) return null;
        int sx = (int) (feedX + feedW * 0.5 + ndcX * feedW * 0.5);
        int sy = (int) (feedY + feedH * 0.5 - ndcY * feedH * 0.5);
        return new int[]{sx, sy};
    }

    private void drawBrackets(GuiGraphics g, int cx, int cy, int argb) {
        int s = 7;
        stroke(g, cx - s, cy - s, cx - 2, cy - s, argb);
        stroke(g, cx - s, cy - s, cx - s, cy - 2, argb);
        stroke(g, cx + 2, cy - s, cx + s, cy - s, argb);
        stroke(g, cx + s, cy - s, cx + s, cy - 2, argb);
        stroke(g, cx - s, cy + s, cx - 2, cy + s, argb);
        stroke(g, cx - s, cy + 2, cx - s, cy + s, argb);
        stroke(g, cx + 2, cy + s, cx + s, cy + s, argb);
        stroke(g, cx + s, cy + 2, cx + s, cy + s, argb);
    }

    private void ring(GuiGraphics g, int cx, int cy, int radius, int argb) {
        int n = 14;
        int prevX = cx + radius;
        int prevY = cy;
        for (int i = 1; i <= n; i++) {
            double a = Math.PI * 2.0 * i / n;
            int x = cx + (int) Math.round(Math.cos(a) * radius);
            int y = cy + (int) Math.round(Math.sin(a) * radius);
            stroke(g, prevX, prevY, x, y, argb);
            prevX = x;
            prevY = y;
        }
    }

    private void stroke(GuiGraphics g, int x0, int y0, int x1, int y1, int argb) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int n = Math.max(dx, dy);
        if (n > 220) n = 220;
        if (n < 1) {
            if (inFeed(x0, y0)) g.fill(x0, y0, x0 + 1, y0 + 1, argb);
            return;
        }
        for (int i = 0; i <= n; i++) {
            int x = x0 + (x1 - x0) * i / n;
            int y = y0 + (y1 - y0) * i / n;
            if (inFeed(x, y)) g.fill(x, y, x + 1, y + 1, argb);
        }
    }

    private boolean inFeed(int x, int y) {
        return x >= feedX + 2 && x < feedX + feedW - 2 && y >= feedY + 13 && y < feedY + feedH - 2;
    }

    private void hideLegacyButtons() {
        if (fireBtn != null) fireBtn.visible = false;
        if (lockBtn != null) lockBtn.visible = false;
        if (laserBtn != null) laserBtn.visible = false;
        if (heatBtn != null) heatBtn.visible = false;
    }

    private void drawTitleBar(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 12, 0xFF12161A);
        String type = pod ? "CT-30" : (heavy ? "HRCWS" : "MG");
        // R6：容器标题就是站的方块名（RcwsStationOpener.getDisplayName）；只有通用回退标题时才用旧字面量。
        String name = title == null ? "" : title.getString();
        if (name.isEmpty() || name.equals(Component.translatable("container.radaraddon.rcws").getString())) {
            name = pod ? "机炮吊舱" : (heavy ? "重型机炮遥控" : "机枪遥控");
        }
        String ship = "";
        if (minecraft != null && minecraft.level != null) {
            Object own = VS2ReflectionHelper.getShipManagingPos(minecraft.level, menu.pos());
            ship = VS2ReflectionHelper.getShipSlug(own);
        }
        String left = name + "  " + type + (ship == null || ship.isEmpty() ? "" : "  " + ship);
        RcwsHudPaint.text(g, font, left, x + 6, y + 3, RcwsHudPaint.SYM);
        String esc = "ESC 退出";
        int ex = x + imageWidth - 8 - font.width(esc);
        RcwsHudPaint.text(g, font, esc, ex, y + 3, RcwsHudPaint.SYM_DIM);
        RcwsHudPaint.box(g, ex - 18, y + 2, ex - 8, y + 10, RcwsHudPaint.CONN);
        g.fill(ex - 16, y + 4, ex - 10, y + 8, RcwsHudPaint.CONN);
        RcwsHudPaint.text(g, font, "连接", ex - 18 - font.width("连接") - 4, y + 3, RcwsHudPaint.CONN);
    }

    /** Rebuilt with the rail each frame, so hit boxes always match what is drawn (UI-002 hid the old buttons). */
    private final java.util.List<RcwsClickZone> clickZones = new java.util.ArrayList<>();

    private void drawRail(GuiGraphics g, int x, int y, int w, int h) {
        clickZones.clear();
        RcwsStationBlockEntity station = station();
        int gap = 4;
        int cy = y;
        int ammo = station == null ? 0 : station.gunAmmo();
        int cap = heavy ? RcwsStationBlockEntity.CANNON_BOX : RcwsStationBlockEntity.MG_BOX;
        int gunWait = station == null ? 0 : station.gunLeft();
        int block = Math.max(36, Math.min(48, (h - gap * 4) / (heavy ? (pod ? 4 : 5) : 2)));
        final int yAmmo = cy;
        cy += railBlock(g, x, yAmmo, w, block, () -> {
            String n = heavy ? "机炮" : "机枪";
            RcwsHudPaint.text(g, font, n + "  " + (heavy ? "120 rds/min" : "600 rds/min"), x + 4, yAmmo + 3, RcwsHudPaint.SYM_DIM);
            String big = Integer.toString(ammo);
            RcwsHudPaint.text(g, font, big, x + 4, yAmmo + 13, RcwsHudPaint.SYM);
            RcwsHudPaint.text(g, font, "/ " + cap, x + 4 + font.width(big) + 4, yAmmo + 16, RcwsHudPaint.SYM_DIM);
            String ready = gunWait > 0 ? String.format(java.util.Locale.ROOT, "%.1fs", gunWait / 20.0F) : "就绪";
            RcwsHudPaint.text(g, font, ready, x + w - 6 - font.width(ready), yAmmo + 14,
                    gunWait > 0 ? RcwsHudPaint.CAUTION : RcwsHudPaint.CONN);
            int barY = yAmmo + block - 8;
            g.fill(x + 4, barY, x + w - 4, barY + 3, 0xFF1A1E22);
            int fill = Math.round((w - 8) * (cap <= 0 ? 0 : ammo / (float) cap));
            g.fill(x + 4, barY, x + 4 + fill, barY + 3, RcwsHudPaint.SYM);
        });
        if (heavy && !pod) {
            int missiles = station == null ? 0 : station.heatAmmo();
            int heatWait = station == null ? 0 : station.heatLeft();
            final int yMsl = cy;
            clickZones.add(new RcwsClickZone(x, yMsl, x + w, yMsl + 28, () -> send(4, 0, 0)));
            cy += railBlock(g, x, yMsl, w, 28, () -> {
                RcwsHudPaint.text(g, font, "导弹", x + 4, yMsl + 3, RcwsHudPaint.SYM_DIM);
                int cell = Math.max(6, (w - 16) / 8);
                for (int i = 0; i < 8; i++) {
                    int cx0 = x + 4 + i * cell;
                    if (i < missiles) g.fill(cx0, yMsl + 12, cx0 + cell - 2, yMsl + 18, RcwsHudPaint.SYM);
                    else RcwsHudPaint.box(g, cx0, yMsl + 12, cx0 + cell - 2, yMsl + 18, RcwsHudPaint.SYM_DIM);
                }
                String cnt = missiles + " / 8";
                RcwsHudPaint.text(g, font, cnt, x + 4, yMsl + 20, RcwsHudPaint.SYM_DIM);
                if (heatWait > 0) {
                    String t = String.format(java.util.Locale.ROOT, "%.1fs", heatWait / 20.0F);
                    RcwsHudPaint.text(g, font, t, x + w - 6 - font.width(t), yMsl + 20, RcwsHudPaint.CAUTION);
                }
            });
        }
        if (heavy) {
            boolean locked = station != null && station.lockShip() > 0L;
            boolean lasing = station != null && station.lasing();
            boolean prox = station != null && station.prox();
            final int yMode = cy;
            int mcw = (w - 10) / 2, mch = 12;
            clickZones.add(new RcwsClickZone(x + 3, yMode + 3, x + 3 + mcw, yMode + 3 + mch, () -> send(2, 0, 0)));
            clickZones.add(new RcwsClickZone(x + 5 + mcw, yMode + 3, x + 5 + 2 * mcw, yMode + 3 + mch, () -> send(3, 0, 0)));
            clickZones.add(new RcwsClickZone(x + 3, yMode + 17, x + 3 + mcw, yMode + 17 + mch, () -> send(6, 0, 0)));
            clickZones.add(new RcwsClickZone(x + 5 + mcw, yMode + 17, x + 5 + 2 * mcw, yMode + 17 + mch, () -> thermal = !thermal));
            cy += railBlock(g, x, yMode, w, 32, () -> {
                int cw = (w - 10) / 2, ch = 12;
                RcwsHudPaint.modeCell(g, font, x + 3, yMode + 3, cw, ch, "F 锁定", locked ? 1 : 0);
                RcwsHudPaint.modeCell(g, font, x + 5 + cw, yMode + 3, cw, ch, "L 激光", lasing ? 2 : 0);
                RcwsHudPaint.modeCell(g, font, x + 3, yMode + 17, cw, ch, "G 近炸", prox ? 1 : 0);
                RcwsHudPaint.modeCell(g, font, x + 5 + cw, yMode + 17, cw, ch, "N 热像", thermal ? 1 : 0);
            });
            int code = station == null ? 0 : station.iffCode();
            final int yIff = cy;
            if (iffPanel != null) {
                iffPanel.layout(x + 2, yIff + 2);
                iffPanel.setVisible(true);
            }
            cy += railBlock(g, x, yIff, w, 20, () -> {
                if (iffPanel != null) iffPanel.draw(g, font, code);
            });
        } else if (iffPanel != null) {
            iffPanel.setVisible(false);
        }
        int rest = y + h - cy;
        if (rest > 22) {
            final int yFov = cy;
            final int restH = rest;
            railBlock(g, x, yFov, w, restH, () -> {
                String[] fov = {"WFOV", "MFOV", "NFOV"};
                float[] fovZoom = {1.5F, 4.0F, 8.0F};
                String cur = fovName();
                int cx0 = x + 4;
                for (int i = 0; i < fov.length; i++) {
                    String f = fov[i];
                    float z = fovZoom[i];
                    clickZones.add(new RcwsClickZone(cx0 - 2, yFov + 2, cx0 + font.width(f) + 2, yFov + 13, () -> zoom = z));
                    if (f.equals(cur)) RcwsHudPaint.invertText(g, font, f, cx0, yFov + 4);
                    else RcwsHudPaint.text(g, font, f, cx0, yFov + 4, RcwsHudPaint.SYM_DIM);
                    cx0 += font.width(f) + 8;
                }
                RcwsHudPaint.text(g, font, String.format(java.util.Locale.ROOT, "灵敏度 %.2f", sens),
                        x + 4, yFov + 16, RcwsHudPaint.SYM_DIM);
                int barY = yFov + restH - 8;
                g.fill(x + 4, barY, x + w - 4, barY + 3, 0xFF1A1E22);
                int fill = Math.round((w - 8) * (sens - 0.05F) / (4.0F - 0.05F));
                g.fill(x + 4, barY, x + 4 + Math.max(0, fill), barY + 3, RcwsHudPaint.SYM);
            });
        }
    }

    private int railBlock(GuiGraphics g, int x, int y, int w, int h, Runnable body) {
        RcwsHudPaint.rail(g, x, y, w, h);
        body.run();
        return h + 4;
    }

    private void drawKeyRow(GuiGraphics g, int x, int y, int maxW) {
        String[][] keys = pod
                ? new String[][]{{"WASD", "转动"}, {"滚轮", "视场"}, {"Ctrl+滚轮", "灵敏度"}, {"F", "锁定"},
                {"L", "激光"}, {"G", "近炸"}, {"T", "稳像"}, {"N", "热像"}, {"H", "精简显示"}, {"ESC", "退出"}}
                : heavy
                ? new String[][]{{"WASD", "转动"}, {"滚轮", "视场"}, {"Ctrl+滚轮", "灵敏度"}, {"F", "锁定"},
                {"L", "激光"}, {"G", "近炸"}, {"R", "导弹"}, {"T", "稳像"}, {"N", "热像"}, {"H", "精简显示"}, {"ESC", "退出"}}
                : new String[][]{{"WASD", "转动"}, {"滚轮", "视场"}, {"Ctrl+滚轮", "灵敏度"},
                {"T", "稳像"}, {"N", "热像"}, {"H", "精简显示"}, {"ESC", "退出"}};
        int cx = x, cy = y;
        for (String[] k : keys) {
            int cap = Math.max(10, font.width(k[0]) + 6);
            int need = cap + 4 + font.width(k[1]) + 8;
            if (cx + need > x + maxW) {
                cx = x;
                cy += 12;
            }
            int cw = RcwsHudPaint.keycap(g, font, cx, cy, k[0]);
            RcwsHudPaint.text(g, font, k[1], cx + cw + 3, cy + 2, RcwsHudPaint.SYM_DIM);
            cx += need;
        }
    }

    private String fovName() {
        if (zoom < 2.6F) return "WFOV";
        if (zoom < 5.5F) return "MFOV";
        return "NFOV";
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
    }

    private void seedFromStation() {
        RcwsStationBlockEntity station = station();
        if (station == null) return;
        yaw = station.yaw();
        pitch = station.pitch();
        heavy = station.heavy();
        pod = station.getBlockState().getBlock() instanceof com.yourname.radaraddon.rcws.CannonTurretBlock;
        seeded = true;
        preview();
        // The server's aim state outlives a screen; start it from what this screen shows.
        send(RcwsActionPacket.STAB, stab ? 1.0F : 0.0F, 0.0F);
        send(RcwsActionPacket.LEAD, leadYaw, leadPitch);
    }

    private void preview() {
        RcwsStationBlockEntity station = station();
        if (station != null) station.clientPreview(yaw, pitch);
    }

    private RcwsStationBlockEntity station() {
        if (minecraft == null) return null;
        if (ExistingBlockEntities.sensorAt(minecraft.level, menu.pos()) instanceof RcwsStationBlockEntity station) {
            return station;
        }
        return null;
    }

    private void send(int op, float a, float b) {
        RcwsNetwork.CHANNEL.sendToServer(new RcwsActionPacket(menu.pos(), op, a, b));
    }

    /** What the operator sees, as a world direction (this client's pose of the station's own ship). */
    private void sendWorldAim(int op) {
        if (minecraft == null || minecraft.level == null) return;
        Vec3 dir = RcwsMountPose.worldLook(minecraft.level, menu.pos(), yaw, pitch);
        if (dir == null || dir.lengthSqr() < 1.0E-8) return;
        float[] world = RcwsMountPose.yawPitch(dir);
        send(op, world[0], world[1]);
    }
}
