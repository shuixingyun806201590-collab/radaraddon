package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.network.RcwsActionPacket;
import com.yourname.radaraddon.network.RcwsNetwork;
import com.yourname.radaraddon.rcws.RcwsLead;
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
        int side = Math.min(SIDE, Math.max(120, imageWidth / 4));
        feedW = imageWidth - 16 - side;
        int bottom = heavy ? 52 : 22;
        feedH = Math.max(80, imageHeight - 26 - bottom);
        feedX = leftPos + 8;
        feedY = topPos + 26;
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
        if (locked) {
            float[] track = trackLock();
            if (track != null) {
                leadYaw = Mth.wrapDegrees(leadYaw + dYaw);
                float roomLo = pitchLo() - track[1];
                float roomHi = pitchHi() - track[1];
                leadPitch = Mth.clamp(leadPitch + dPitch, roomLo, roomHi);
                nextYaw = Mth.wrapDegrees(track[0] + leadYaw);
                nextPitch = Mth.clamp(track[1] + leadPitch, pitchLo(), pitchHi());
            }
        } else if (stab && !slewing && stabPoint != null) {
            float[] held = holdStab();
            if (held != null) {
                nextYaw = held[0];
                nextPitch = held[1];
            }
        }
        if (nextYaw != yaw || nextPitch != pitch) {
            yaw = nextYaw;
            pitch = nextPitch;
            send(0, yaw, pitch);
        }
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
        g.fill(0, 0, this.width, this.height, 0xFF050A08);
        super.render(g, mx, my, partial);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        layoutFeed();
        int x = leftPos;
        int y = topPos;
        RadarGuiTheme.drawWindow(g, x, y, imageWidth, imageHeight);
        RadarGuiTheme.drawTitle(g, font, pod ? "机炮吊舱" : (heavy ? "重型机炮遥控" : "机枪遥控"), x, y, imageWidth);
        g.fill(feedX - 1, feedY - 1, feedX + feedW + 1, feedY + feedH + 1, 0xFF000000);
        RcwsFeedCapture.draw(g, feedX, feedY, feedW, feedH);
        drawAzimuth(g, feedX, feedY, feedW);
        drawPitchLadder(g, feedX + feedW - 28, feedY + 14, feedH - 28);
        drawCross(g, feedX, feedY, feedW, feedH, thermal);
        drawLead(g);
        drawFeedReadout(g, feedX, feedY, feedW, feedH);
        RadarGuiTheme.drawCornerBrackets(g, feedX - 2, feedY - 2, feedW + 4, feedH + 4, RadarGuiTheme.C_ACCENT, 10);

        int sx = feedX + feedW + 8;
        int sy = feedY;
        int sw = x + imageWidth - 8 - sx;
        RadarGuiTheme.drawSectionLabel(g, font, "瞄准", sx, sy, sw);
        sy += 16;
        g.drawString(font, String.format("方位 %6.1f", yaw), sx, sy, RadarGuiTheme.C_TEXT, false);
        RadarGuiTheme.drawProgressBar(g, sx, sy + 11, sw, 6, RadarGuiTheme.C_ACCENT,
                (Mth.wrapDegrees(yaw) + 180.0F) / 360.0F);
        sy += 24;
        g.drawString(font, String.format("俯仰 %5.1f", pitch), sx, sy, RadarGuiTheme.C_TEXT, false);
        float pitchSpan = pitchHi() - pitchLo();
        RadarGuiTheme.drawProgressBar(g, sx, sy + 11, sw, 6, RadarGuiTheme.C_ACCENT,
                (pitch - pitchLo()) / pitchSpan);
        sy += 24;
        g.drawString(font, String.format("灵敏度 %.2f", sens), sx, sy, RadarGuiTheme.C_TEXT, false);
        RadarGuiTheme.drawProgressBar(g, sx, sy + 11, sw, 6, RadarGuiTheme.C_ACCENT,
                (sens - 0.05F) / (4.0F - 0.05F));
        sy += 24;
        g.drawString(font, String.format("变焦 %4.1fx", zoom), sx, sy, RadarGuiTheme.C_TEXT, false);
        RadarGuiTheme.drawProgressBar(g, sx, sy + 11, sw, 6, RadarGuiTheme.C_ACCENT,
                (zoom - 1.5F) / (10.0F - 1.5F));
        sy += 26;
        RadarGuiTheme.drawSectionLabel(g, font, "状态", sx, sy, sw);
        sy += 16;
        RcwsStationBlockEntity station = station();
        int gun = station == null ? 0 : station.gunLeft();
        boolean gunReady = gun <= 0;
        RadarGuiTheme.drawLamp(g, sx, sy, 8, gunReady ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, true);
        String gunName = heavy ? "机炮" : "机枪";
        g.drawString(font, gunReady ? gunName + "  就绪" : String.format("%s  %.1f 秒", gunName, gun / 20.0F),
                sx + 12, sy, gunReady ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, false);
        if (heavy) {
            sy += 14;
            boolean locked = station != null && station.lockShip() > 0L;
            RadarGuiTheme.drawLamp(g, sx, sy, 8, RadarGuiTheme.C_ACCENT, locked);
            g.drawString(font, locked ? "锁定  已锁定" : "锁定  未锁定", sx + 12, sy,
                    locked ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
            sy += 14;
            boolean lasing = station != null && station.lasing();
            RadarGuiTheme.drawLamp(g, sx, sy, 8, RadarGuiTheme.C_AMBER, lasing);
            g.drawString(font, lasing ? "激光  照射" : "激光  关闭", sx + 12, sy,
                    lasing ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED, false);
            if (!pod) {
                sy += 14;
                int heat = station == null ? 0 : station.heatLeft();
                boolean heatReady = heat <= 0;
                RadarGuiTheme.drawLamp(g, sx, sy, 8, heatReady ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, true);
                g.drawString(font, heatReady ? "HEAT  就绪" : String.format("HEAT  %.1f 秒", heat / 20.0F),
                        sx + 12, sy, heatReady ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, false);
            }
            sy += 14;
            int code = station == null ? 0 : station.iffCode();
            RadarGuiTheme.drawLamp(g, sx, sy, 8, RadarGuiTheme.C_ACCENT, code > 0);
            g.drawString(font, code > 0 ? String.format("IFF  %04d", code) : "IFF  ----",
                    sx + 12, sy, code > 0 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
        }
        if (heavy && iffPanel != null) {
            int code = station == null ? 0 : station.iffCode();
            iffPanel.layout(x + 8, y + imageHeight - 24);
            iffPanel.draw(g, font, code);
        }
        String help = pod
                ? "WASD  滚轮变焦  F跟锁  G近炸  L激光  T稳像  N热成像    点四格输入，同码才能引导"
                : (heavy
                ? "WASD  滚轮变焦  F跟锁  G近炸  L激光  R弹  T稳像  N热成像    点四格输入，同码才能引导"
                : "WASD  滚轮变焦  Ctrl滚轮灵敏度  T稳像  N热成像");
        int helpLimit = Math.max(40, feedW - 8);
        String shown = font.plainSubstrByWidth(help, helpLimit);
        g.drawString(font, shown, x + 10, y + imageHeight - (heavy ? 40 : 12), RadarGuiTheme.C_MUTED, false);
    }

    private void drawAzimuth(GuiGraphics g, int x, int y, int w) {
        g.fill(x, y, x + w, y + 12, 0xAA050A08);
        float px = 3.2F;
        int from = Mth.floor(yaw - w / (2.0F * px)) - 1;
        int to = Mth.ceil(yaw + w / (2.0F * px)) + 1;
        for (int deg = from; deg <= to; deg++) {
            int wrapped = Math.floorMod(deg, 360);
            if (wrapped % 10 != 0) continue;
            float tx = x + w / 2.0F + (deg - yaw) * px;
            if (tx < x + 2 || tx > x + w - 2) continue;
            int h = wrapped % 30 == 0 ? 8 : 4;
            g.fill((int) tx, y + 12 - h, (int) tx + 1, y + 12, RadarGuiTheme.C_ACCENT);
            if (wrapped % 30 == 0) {
                String label = Integer.toString(wrapped);
                g.drawString(font, label, (int) tx - font.width(label) / 2, y + 1, RadarGuiTheme.C_ACCENT, false);
            }
        }
    }

    private void drawPitchLadder(GuiGraphics g, int x, int y, int h) {
        g.fill(x, y, x + 26, y + h, 0x66050A08);
        float px = 2.4F;
        float center = y + h / 2.0F;
        int markFrom;
        int markTo;
        if (pod) {
            markFrom = -30;
            markTo = 90;
        } else if (heavy) {
            markFrom = -60;
            markTo = 60;
        } else {
            markFrom = -90;
            markTo = 60;
        }
        for (int mark = markFrom; mark <= markTo; mark += 10) {
            float ty = center + (pitch - mark) * px;
            if (ty < y + 1 || ty > y + h - 2) continue;
            g.fill(x + 2, (int) ty, x + 10, (int) ty + 1, RadarGuiTheme.C_ACCENT);
            g.drawString(font, Integer.toString(mark), x + 12, (int) ty - 3, RadarGuiTheme.C_TEXT, false);
        }
        g.fill(x, (int) center, x + 12, (int) center + 1, 0xFFFFFFFF);
    }

    private void drawFeedReadout(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 4, y + 16, x + 168, y + 64, 0xAA050A08);
        g.drawString(font, String.format("%.1fx", zoom), x + 8, y + 18, RadarGuiTheme.C_ACCENT, false);
        g.drawString(font, thermal ? "热成像" : "日光", x + 48, y + 18,
                thermal ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_TEXT, false);
        g.drawString(font, stab ? "稳像" : "随动", x + 8, y + 30,
                stab ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
        String range = rangeM < 0 ? "距离  ----" : String.format("距离  %d m", rangeM);
        g.drawString(font, range, x + 40, y + 30, RadarGuiTheme.C_TEXT, false);
        if (heavy) {
            RcwsStationBlockEntity station = station();
            int rounds = station == null ? 0 : station.gunAmmo();
            boolean prox = station != null && station.prox();
            boolean follow = station != null && station.lockShip() > 0L;
            g.drawString(font, "炮弹 " + rounds, x + 8, y + 42, rounds > 0 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, false);
            if (!pod) {
                int missiles = station == null ? 0 : station.heatAmmo();
                g.drawString(font, "导弹 " + missiles, x + 56, y + 42, missiles > 0 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_MUTED, false);
            }
            g.drawString(font, prox ? "近炸" : "碰炸", x + (pod ? 56 : 104), y + 42, prox ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_MUTED, false);
            g.drawString(font, follow ? "跟锁" : "", x + (pod ? 96 : 132), y + 42, RadarGuiTheme.C_ACCENT, false);
        } else {
            RcwsStationBlockEntity station = station();
            int rounds = station == null ? 0 : station.gunAmmo();
            g.drawString(font, "弹药 " + rounds, x + 8, y + 42,
                    rounds > 0 ? RadarGuiTheme.C_ACCENT : RadarGuiTheme.C_AMBER, false);
        }
        g.fill(x + w - 14, y + 18, x + w - 6, y + h - 18, 0x66050A08);
        float span = 10.0F - 1.5F;
        int bar = y + h - 18 - (int) ((zoom - 1.5F) / span * (h - 36));
        g.fill(x + w - 14, bar, x + w - 6, bar + 2, RadarGuiTheme.C_ACCENT);
    }

    private void drawCross(GuiGraphics g, int x, int y, int w, int h, boolean hot) {
        int cx = x + w / 2;
        int cy = y + h / 2;
        int c = hot ? RadarGuiTheme.C_AMBER : RadarGuiTheme.C_ACCENT;
        g.fill(cx - 18, cy, cx - 5, cy + 1, c);
        g.fill(cx + 5, cy, cx + 18, cy + 1, c);
        g.fill(cx, cy - 14, cx + 1, cy - 5, c);
        g.fill(cx, cy + 5, cx + 1, cy + 14, c);
        g.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
    }

    /** 锁定后：目标框、速度方向线、提前量空心圆。十字仍是炮口，套到圆上再开火。 */
    private void drawLead(GuiGraphics g) {
        if (!heavy || minecraft == null || minecraft.level == null) return;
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
        Vec3 vel = VS2ReflectionHelper.getPointWorldVelocity(ship, target);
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
        drawBrackets(g, tgt[0], tgt[1], 0xFF7CFF9A);
        Vec3 lead = RcwsLead.intercept(muzzle, target, vel);
        if (vel.lengthSqr() > 0.25) {
            Vec3 dir = vel.normalize();
            Vec3 tip = lead != null
                    ? lead.add(dir.scale(Math.max(5.0, vel.length() * 0.2)))
                    : target.add(dir.scale(18.0));
            int[] end = projectSight(eye, forward, tip);
            if (end != null) stroke(g, tgt[0], tgt[1], end[0], end[1], 0xFF9DFF6A);
        }
        Vec3 pip = lead != null ? lead : target;
        int[] at = projectSight(eye, forward, pip);
        if (at != null) ring(g, at[0], at[1], 6, 0xFFFFE14A);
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
}
