package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.cannon.ModernCannonScopeBind;
import com.yourname.radaraddon.client.LaserPodFlirEffects;
import com.yourname.radaraddon.client.display.RcwsFeedCapture;
import com.yourname.radaraddon.client.rcws.RcwsAction;
import com.yourname.radaraddon.client.rcws.RcwsClientConfig;
import com.yourname.radaraddon.client.rcws.RcwsCues;
import com.yourname.radaraddon.client.rcws.RcwsElement;
import com.yourname.radaraddon.client.rcws.RcwsFeel;
import com.yourname.radaraddon.client.rcws.RcwsKeys;
import com.yourname.radaraddon.client.rcws.RcwsPrefs;
import com.yourname.radaraddon.client.rcws.RcwsScreenRules;
import com.yourname.radaraddon.client.rcws.RcwsStationKind;
import com.yourname.radaraddon.client.rcws.RcwsText;
import com.yourname.radaraddon.network.RcwsActionPacket;
import com.yourname.radaraddon.network.RcwsNetwork;
import com.yourname.radaraddon.rcws.GunPodBallistics;
import com.yourname.radaraddon.rcws.RcwsBallistics;
import com.yourname.radaraddon.rcws.RcwsStationBlockEntity;
import com.yourname.radaraddon.rcws.RcwsStationMenu;
import com.yourname.radaraddon.rcws.RcwsMountPose;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.WorldShipRayClip;
import com.yourname.radaraddon.vs2.WorldShipRayHit;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/**
 * Remote weapon station screen, shared by the MG station, the heavy cannon station and the cannon pod.
 * Layout and symbols: UI-002; client feel (slew curve, FOV steps, tones, compact/full, saved preferences,
 * rebindable keys): PL-002 R4. Per-station differences come from {@link RcwsScreenRules}.
 */
public class RcwsStationScreen extends AbstractContainerScreen<RcwsStationMenu> {

    private static final int TITLE_H = 14;
    private static final int WELL = 0xFF0A0E10;

    private float yaw;
    private float pitch = 8.0F;
    private float sens = RcwsFeel.SENS_DEFAULT;
    private float zoom = RcwsFeel.zoomFor(0);
    private int fovStep;
    private boolean thermal;
    private boolean blackHot;
    private boolean full = true;
    private boolean cues = true;
    private boolean prefsApplied;
    private boolean savedBlackHot;
    private boolean blackHotTouched;
    private double wheelAcc;
    private double sensWheelAcc;
    private int heldYaw;
    private int heldPitch;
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
    private RcwsStationKind kind = RcwsStationKind.MG;
    private boolean seeded;
    private int feedX;
    private int feedY;
    private int feedW;
    private int feedH;
    private int keysH = RcwsScreenRules.keyRowHeight(1);
    private int iffX0;
    private int iffY0;
    private int iffX1;
    private int iffY1;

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
        if (!prefsApplied) applyPrefs();
        seedFromStation();
        // Only the text box is a widget: the rail paints the four IFF cells itself (no SET/CLR buttons).
        iffPanel = new IffXpdrPanel().create(font, () -> {});
        addRenderableWidget(iffPanel.box);
        iffPanel.box.visible = kind.canLock();
        layoutFeed();
    }

    /** Saved client preferences (RcwsClientConfig); the scope item's sensitivity only before the file loads. */
    private void applyPrefs() {
        RcwsPrefs p = RcwsClientConfig.load();
        if (RcwsClientConfig.loaded()) {
            sens = p.sens();
        } else if (minecraft != null && minecraft.player != null) {
            var hand = minecraft.player.getMainHandItem();
            if (!ModernCannonScopeBind.isRcws(hand)) hand = minecraft.player.getOffhandItem();
            sens = RcwsFeel.sanitizeSens(ModernCannonScopeBind.sensitivity(hand));
        }
        fovStep = p.fovStep();
        zoom = RcwsFeel.zoomFor(fovStep);
        thermal = p.thermal();
        blackHot = p.blackHot();
        full = p.fullHud();
        cues = p.cues();
        savedBlackHot = LaserPodFlirEffects.isBlackHot();
        applyPolarity();
        RcwsCues.reset();
        prefsApplied = true;
    }

    private RcwsPrefs currentPrefs() {
        return new RcwsPrefs(full, thermal, blackHot, fovStep, sens, cues);
    }

    private void savePrefs() {
        RcwsClientConfig.save(currentPrefs());
    }

    /** The feed reuses the pod's thermal post chain; its polarity is global, so it is put back on close. */
    private void applyPolarity() {
        if (thermal && LaserPodFlirEffects.isBlackHot() != blackHot) {
            LaserPodFlirEffects.setBlackHot(blackHot);
            blackHotTouched = true;
        }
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

    private boolean vis(RcwsElement element) {
        return RcwsScreenRules.visible(kind, element, full);
    }

    private void layoutFeed() {
        int rail = Mth.clamp(Math.round(imageWidth * 0.30F), 132, 190);
        keysH = RcwsScreenRules.keyRowHeight(RcwsScreenRules.keyLines(
                RcwsScreenRules.wrapKeys(keyWidths(keyCaps()), imageWidth - 8)));
        feedX = leftPos + 4;
        feedY = topPos + TITLE_H;
        feedW = Math.max(120, imageWidth - 8 - rail);
        feedH = Math.max(72, imageHeight - TITLE_H - keysH - 2);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (minecraft == null || minecraft.player == null) return;
        if (!seeded) seedFromStation();
        RcwsStationBlockEntity shown = station();
        syncIff(shown);
        long window = minecraft.getWindow().getWindow();
        boolean typing = iffEditing();
        int ax = typing ? 0 : RcwsFeel.axis(RcwsKeys.down(RcwsKeys.SLEW_LEFT), RcwsKeys.down(RcwsKeys.SLEW_RIGHT));
        int ay = typing ? 0 : RcwsFeel.axis(RcwsKeys.down(RcwsKeys.SLEW_UP), RcwsKeys.down(RcwsKeys.SLEW_DOWN));
        heldYaw = RcwsFeel.nextHeld(heldYaw, ax);
        heldPitch = RcwsFeel.nextHeld(heldPitch, ay);
        float fovNow = RcwsFeel.fovDeg(fovStep);
        float dYaw = RcwsFeel.step(heldYaw, sens, fovNow);
        float dPitch = RcwsFeel.step(heldPitch, sens, fovNow);
        boolean slewing = ax != 0 || ay != 0;
        RcwsStationBlockEntity lockedStation = station();
        boolean locked = kind.canLock() && lockedStation != null && lockedStation.lockShip() > 0L;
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
        RcwsCues.tick(station == null ? 0L : station.lockShip(), station != null && station.lasing(), cues);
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

    // ---- input -------------------------------------------------------------------------------------

    /** One station action from a key, a click on the rail or the key row. False when this station lacks it. */
    private boolean act(RcwsAction action) {
        if (!RcwsScreenRules.has(kind, action)) return false;
        switch (action) {
            case LOCK -> {
                RcwsCues.userLock();
                send(2, 0, 0);
            }
            case LASER -> send(3, 0, 0);
            case MISSILE -> send(4, 0, 0);
            case PROX -> send(6, 0, 0);
            case STAB -> toggleStab();
            case THERMAL -> cycleChannel();
            case DISPLAY -> {
                full = !full;
                savePrefs();
                layoutFeed();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private RcwsAction actionOf(KeyMapping mapping) {
        if (mapping == RcwsKeys.LOCK) return RcwsAction.LOCK;
        if (mapping == RcwsKeys.LASER) return RcwsAction.LASER;
        if (mapping == RcwsKeys.MISSILE) return RcwsAction.MISSILE;
        if (mapping == RcwsKeys.PROX) return RcwsAction.PROX;
        if (mapping == RcwsKeys.STAB) return RcwsAction.STAB;
        if (mapping == RcwsKeys.THERMAL) return RcwsAction.THERMAL;
        if (mapping == RcwsKeys.DISPLAY) return RcwsAction.DISPLAY;
        return null;
    }

    /** R2: the stabiliser runs on the server (op STAB); the client keeps its own hold only as display prediction. */
    private void toggleStab() {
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
    }

    private void cycleChannel() {
        int next = RcwsFeel.nextChannel(RcwsFeel.channel(thermal, blackHot));
        RcwsPrefs p = currentPrefs().withChannel(next);
        thermal = p.thermal();
        blackHot = p.blackHot();
        applyPolarity();
        savePrefs();
    }

    private void setFovStep(int step) {
        int s = RcwsFeel.clampFov(step);
        if (s == fovStep) return;
        fovStep = s;
        zoom = RcwsFeel.zoomFor(fovStep);
        savePrefs();
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        boolean onIff = mx >= iffX0 && mx < iffX1 && my >= iffY0 && my < iffY1;
        if (iffEditing() && !(button == 0 && onIff)) endIffEdit(!iffPanel.box.getValue().isEmpty());
        if (button == 0) {
            for (RcwsClickZone zone : clickZones) {
                if (zone.contains(mx, my)) {
                    zone.action().run();
                    return true;
                }
            }
        } else {
            for (KeyMapping mapping : RcwsKeys.actions()) {
                if (mapping.matchesMouse(button) && act(actionOf(mapping))) return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (iffEditing()) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
                endIffEdit(true);
            } else if (key == GLFW.GLFW_KEY_ESCAPE) {
                endIffEdit(false);
            } else {
                // Everything else belongs to the code field (no inventory-key close, no F/L while typing).
                iffPanel.box.keyPressed(key, scan, mods);
            }
            return true;
        }
        for (KeyMapping mapping : RcwsKeys.actions()) {
            if (mapping.matches(key, scan) && act(actionOf(mapping))) return true;
        }
        // Slew keys are polled in containerTick; keep them (and Tab) away from the screen's focus navigation,
        // which would otherwise move focus to the IFF field when slew is rebound to the arrow keys.
        if (key == GLFW.GLFW_KEY_TAB || RcwsKeys.SLEW_UP.matches(key, scan) || RcwsKeys.SLEW_DOWN.matches(key, scan)
                || RcwsKeys.SLEW_LEFT.matches(key, scan) || RcwsKeys.SLEW_RIGHT.matches(key, scan)) {
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        boolean used = super.charTyped(c, mods);
        if (iffEditing() && iffPanel.box.getValue().length() >= 4) endIffEdit(true);
        return used;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (hasControlDown()) {
            sensWheelAcc += delta;
            int n = RcwsFeel.wholeNotches(sensWheelAcc);
            if (n != 0) {
                sensWheelAcc -= n;
                sens = RcwsFeel.nudgeSens(sens, n);
                send(5, sens, 0);
                savePrefs();
            }
            return true;
        }
        wheelAcc += delta;
        int n = RcwsFeel.wholeNotches(wheelAcc);
        if (n != 0) {
            wheelAcc -= n;
            setFovStep(RcwsFeel.fovAfterScroll(fovStep, n));
        }
        return true;
    }

    private boolean iffEditing() {
        return iffPanel != null && iffPanel.box != null && iffPanel.box.isFocused();
    }

    private void beginIffEdit() {
        if (iffPanel == null || iffPanel.box == null || !kind.canLock()) return;
        iffPanel.box.visible = true;
        iffPanel.box.setValue("");
        iffPanel.box.setFocused(true);
        setFocused(iffPanel.box);
    }

    /** Enter or four digits commit (blank clears the code); Esc or a click away with nothing typed cancels. */
    private void endIffEdit(boolean commit) {
        if (iffPanel == null || iffPanel.box == null) return;
        String typed = iffPanel.box.getValue();
        iffPanel.box.setFocused(false);
        setFocused(null);
        if (commit) send(7, RcwsText.parseIff(typed), 0);
        RcwsStationBlockEntity station = station();
        iffPanel.box.setValue(station == null || station.iffCode() <= 0 ? "" : String.format("%04d", station.iffCode()));
    }

    private void syncIff(RcwsStationBlockEntity shown) {
        if (iffPanel == null || iffPanel.box == null) return;
        iffPanel.box.visible = kind.canLock();
        if (kind.canLock() && shown != null && !iffPanel.box.isFocused()) {
            String want = shown.iffCode() <= 0 ? "" : String.format("%04d", shown.iffCode());
            if (!want.equals(iffPanel.box.getValue())) iffPanel.box.setValue(want);
        }
    }

    @Override
    public void onClose() {
        RcwsFeedCapture.clear();
        super.onClose();
    }

    @Override
    public void removed() {
        savePrefs();
        if (blackHotTouched) {
            LaserPodFlirEffects.setBlackHot(savedBlackHot);
            blackHotTouched = false;
        }
        RcwsCues.reset();
        super.removed();
    }

    // GP-1 [RcwsPerf]: frame time in the 0.5 s after a shot (the station's ammo count dropped) vs other frames.
    private long perfLastFrame;
    private long perfShotAt = Long.MIN_VALUE;
    private int perfAmmo = -1;

    private void perfFrame() {
        long now = System.nanoTime();
        RcwsStationBlockEntity station = station();
        int ammo = station == null ? -1 : station.gunAmmo();
        if (perfAmmo >= 0 && ammo >= 0 && ammo < perfAmmo) perfShotAt = now;
        perfAmmo = ammo;
        if (perfLastFrame != 0L) {
            boolean afterShot = perfShotAt != Long.MIN_VALUE && now - perfShotAt < 500_000_000L;
            com.yourname.radaraddon.rcws.RcwsPerf.sample(afterShot ? "client.frameAfterShot" : "client.frame",
                    now - perfLastFrame, now, com.yourname.radaraddon.RadarAddonMod.LOGGER::info);
        }
        perfLastFrame = now;
    }

    // ---- drawing -----------------------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        perfFrame();
        g.fill(0, 0, this.width, this.height, 0xCC05080A);
        super.render(g, mx, my, partial);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        layoutFeed();
        clickZones.clear();
        int x = leftPos;
        int y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF0A0E10);
        RcwsHudPaint.box(g, x, y, x + imageWidth - 1, y + imageHeight - 1, RcwsHudPaint.RAIL_EDGE);
        drawTitleBar(g, x, y);
        g.fill(feedX, feedY, feedX + feedW, feedY + feedH, 0xFF000000);
        RcwsFeedCapture.draw(g, feedX, feedY, feedW, feedH);
        g.enableScissor(feedX, feedY, feedX + feedW, feedY + feedH);
        drawAzimuth(g, feedX, feedY, feedW);
        drawPitchScale(g, feedX + feedW - 10, feedY + 30, feedH - 66);
        drawCross(g, feedX, feedY, feedW, feedH);
        if (vis(RcwsElement.TRACK_BOX)) drawLead(g);
        drawFeedReadout(g, feedX, feedY, feedW, feedH);
        g.disableScissor();
        int sx = feedX + feedW + 4;
        int sw = x + imageWidth - 4 - sx;
        drawRail(g, sx, feedY, sw, feedH);
        drawKeyRow(g, x + 4, feedY + feedH + 3, imageWidth - 8);
    }

    private void drawAzimuth(GuiGraphics g, int x, int y, int w) {
        int band = 14;
        g.fill(x, y, x + w, y + band, 0x88050A08);
        float px = w / 30.0F;
        int cx = x + w / 2;
        RcwsHudPaint.hLine(g, x + 6, x + w - 6, y + band - 1, RcwsHudPaint.SYM_DIM);
        for (int d = -15; d <= 15; d++) {
            int deg = Math.floorMod(Math.round(yaw) + d, 360);
            int tx = cx + Math.round(d * px);
            if (tx < x + 4 || tx > x + w - 4) continue;
            if (deg % 5 != 0) continue;
            int tick = deg % 10 == 0 ? 5 : 3;
            RcwsHudPaint.vLine(g, tx, y + band - tick, y + band - 1, RcwsHudPaint.SYM_DIM);
            if (vis(RcwsElement.AZIMUTH_LABELS) && deg % 10 == 0 && Math.abs(d) > 3) {
                RcwsHudPaint.centered(g, font, RcwsText.bearing(deg), tx, y + 1, RcwsHudPaint.SYM_DIM);
            }
        }
        String now = RcwsText.bearing(yaw);
        int nw = font.width(now) + 6;
        g.fill(cx - nw / 2, y + 1, cx + nw / 2, y + 11, 0xCC05080A);
        RcwsHudPaint.box(g, cx - nw / 2, y + 1, cx + nw / 2, y + 11, RcwsHudPaint.SYM);
        RcwsHudPaint.centered(g, font, now, cx, y + 3, RcwsHudPaint.SYM);
        for (int i = 0; i < 3; i++) {
            g.fill(cx - i, y + band + 1 + i, cx + i + 1, y + band + 2 + i, RcwsHudPaint.SYM);
        }
    }

    /** Right-edge elevation scale: top is the station's highest elevation, labels at both limits and 0. */
    private void drawPitchScale(GuiGraphics g, int lineX, int top, int h) {
        if (h < 20) return;
        float eHi = RcwsText.elevation(pitchLo());
        float eLo = RcwsText.elevation(pitchHi());
        if (eHi - eLo < 1.0F) return;
        RcwsHudPaint.vLine(g, lineX, top, top + h, RcwsHudPaint.SYM_DIM);
        for (int m = (int) Math.ceil(eLo / 10.0F) * 10; m <= eHi; m += 10) {
            int ty = top + Math.round((eHi - m) / (eHi - eLo) * h);
            RcwsHudPaint.hLine(g, lineX - 3, lineX, ty, RcwsHudPaint.SYM_DIM);
        }
        if (vis(RcwsElement.PITCH_LABELS)) {
            int[] marks = {Math.round(eHi), 0, Math.round(eLo)};
            for (int i = 0; i < marks.length; i++) {
                int m = marks[i];
                if (m > eHi + 0.5F || m < eLo - 0.5F) continue;
                if (i == 1 && (Math.abs(m - eHi) < 8 || Math.abs(m - eLo) < 8)) continue;
                int ty = top + Math.round((eHi - m) / (eHi - eLo) * h);
                String s = RcwsText.scaleLabel(m);
                RcwsHudPaint.hLine(g, lineX - 5, lineX, ty, RcwsHudPaint.SYM);
                RcwsHudPaint.text(g, font, s, lineX - 8 - font.width(s), ty - 4, RcwsHudPaint.SYM_DIM);
            }
        }
        float cur = Mth.clamp(RcwsText.elevation(pitch), eLo, eHi);
        int py = top + Math.round((eHi - cur) / (eHi - eLo) * h);
        for (int i = 0; i < 4; i++) {
            g.fill(lineX + 2 + i, py - i, lineX + 3 + i, py + i + 1, RcwsHudPaint.SYM);
        }
    }

    private void drawFeedReadout(GuiGraphics g, int x, int y, int w, int h) {
        RcwsHudPaint.text(g, font, RcwsText.channel(thermal, blackHot), x + 5, y + 17, RcwsHudPaint.SYM);
        RcwsHudPaint.text(g, font, RcwsText.fov(fovStep), x + 5, y + 27, RcwsHudPaint.SYM);
        int stbW = font.width("STB") + 6;
        int sx = x + w - 6 - stbW;
        int stbC = stab ? RcwsHudPaint.SYM : RcwsHudPaint.SYM_DIM;
        RcwsHudPaint.box(g, sx, y + 16, sx + stbW, y + 26, stbC);
        RcwsHudPaint.text(g, font, "STB", sx + 3, y + 18, stbC);

        drawHullIcon(g, x + 8, y + h - 30);
        if (vis(RcwsElement.HULL_TEXT)) {
            RcwsHudPaint.text(g, font, RcwsText.relativeLine(yaw), x + 24, y + h - 26, RcwsHudPaint.SYM_DIM);
            RcwsHudPaint.text(g, font, RcwsText.elevationLine(pitch), x + 24, y + h - 15, RcwsHudPaint.SYM_DIM);
        }

        String lrf = RcwsText.lrf(rangeM);
        RcwsHudPaint.text(g, font, lrf, x + w - 6 - font.width(lrf), y + h - 26, RcwsHudPaint.SYM);
        RcwsStationBlockEntity station = station();
        int ammo = station == null ? 0 : station.gunAmmo();
        int wait = station == null ? 0 : station.gunLeft();
        String status = RcwsText.gunStatus(ammo, wait);
        int bx = x + w - 6 - font.width(status);
        if (ammo > 0 && wait <= 0) RcwsHudPaint.invertText(g, font, status, bx, y + h - 14);
        else RcwsHudPaint.cautionBadge(g, font, status, bx, y + h - 14);
    }

    /** Top view of the turret on its hull: bow up, barrel turned by the relative bearing. */
    private void drawHullIcon(GuiGraphics g, int x, int y) {
        int w = 10;
        int h = 22;
        RcwsHudPaint.box(g, x, y + 3, x + w, y + h, RcwsHudPaint.SYM_DIM);
        RcwsHudPaint.hLine(g, x + 2, x + w - 2, y + 1, RcwsHudPaint.SYM_DIM);
        int cx = x + w / 2;
        int cy = y + h - 7;
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, RcwsHudPaint.SYM);
        double a = Math.toRadians(yaw);
        int ex = cx + (int) Math.round(Math.sin(a) * 11);
        int ey = cy - (int) Math.round(Math.cos(a) * 11);
        stroke(g, cx, cy, ex, ey, RcwsHudPaint.SYM);
    }

    private void drawCross(GuiGraphics g, int x, int y, int w, int h) {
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
        if (!vis(RcwsElement.RANGE_MARKS)) return;
        RcwsBallistics.Spec spec = heavy ? GunPodBallistics.SPEC : RcwsBallistics.MG;
        for (int i = 0; i < 3; i++) {
            int ty = cy + down + RcwsFeel.rangeMarkOffset(i, spec.gravity(), spec.speedMps(),
                    RcwsFeel.fovDeg(fovStep), h);
            if (ty > y + h - 34) break;
            int half = 4 - i;
            RcwsHudPaint.hLine(g, cx - half - 2, cx + half - 2, ty, RcwsHudPaint.SYM_DIM);
            RcwsHudPaint.text(g, font, Integer.toString(i + 1), cx + half + 1, ty - 4, RcwsHudPaint.SYM_DIM);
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
        int hw = 14, hh = 9;
        RcwsHudPaint.box(g, tgt[0] - hw, tgt[1] - hh, tgt[0] + hw, tgt[1] + hh, RcwsHudPaint.SYM);
        RcwsHudPaint.centered(g, font, RcwsText.track(VS2ReflectionHelper.getShipSlug(ship), vel.length()),
                tgt[0], tgt[1] - hh - 11, RcwsHudPaint.SYM);
        if (!vis(RcwsElement.LEAD)) return;
        if (heavy) {
            // GP-1: the CBC round's own model (drag, drop, inherited ship velocity), the one GunPodCbc spawns with.
            Vec3 own = station.ownVel();
            GunPodBallistics.Solution sol = GunPodBallistics.lead(
                    new RcwsBallistics.Vec3d(muzzle.x, muzzle.y, muzzle.z),
                    new RcwsBallistics.Vec3d(target.x, target.y, target.z),
                    new RcwsBallistics.Vec3d(vel.x / 20.0, vel.y / 20.0, vel.z / 20.0),
                    new RcwsBallistics.Vec3d(own.x, own.y, own.z));
            if (sol == null) {
                RcwsHudPaint.text(g, font, RcwsText.noSolution(true), tgt[0] + hw + 4, tgt[1] - 4, RcwsHudPaint.CAUTION);
                return;
            }
            double reach = target.distanceTo(muzzle);
            Vec3 bore = muzzle.add(sol.dir().x() * reach, sol.dir().y() * reach, sol.dir().z() * reach);
            int[] pipAt = projectSight(eye, forward, bore);
            if (pipAt != null) {
                ring(g, pipAt[0], pipAt[1], 6, RcwsHudPaint.SYM);
                RcwsHudPaint.text(g, font, "LEAD", pipAt[0] + 8, pipAt[1] - 10, RcwsHudPaint.SYM_DIM);
            }
            return;
        }
        RcwsBallistics.Spec spec = RcwsBallistics.MG;
        RcwsBallistics.Intercept lead = RcwsBallistics.lead(
                new RcwsBallistics.Vec3d(muzzle.x, muzzle.y, muzzle.z),
                new RcwsBallistics.Vec3d(target.x, target.y, target.z),
                new RcwsBallistics.Vec3d(vel.x, vel.y, vel.z),
                RcwsBallistics.Vec3d.ZERO, spec);
        if (lead == null || !lead.hit()) {
            String miss = RcwsText.noSolution(lead != null && lead.reason() == RcwsBallistics.Reason.OUT_OF_RANGE);
            RcwsHudPaint.text(g, font, miss, tgt[0] + hw + 4, tgt[1] - 4, RcwsHudPaint.CAUTION);
            return;
        }
        Vec3 pip = new Vec3(lead.aimPoint().x(), lead.aimPoint().y(), lead.aimPoint().z());
        int[] at = projectSight(eye, forward, pip);
        if (at != null) {
            ring(g, at[0], at[1], 6, RcwsHudPaint.SYM);
            RcwsHudPaint.text(g, font, "LEAD", at[0] + 8, at[1] - 10, RcwsHudPaint.SYM_DIM);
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

    private String fit(String s, int maxW) {
        if (s == null || font.width(s) <= maxW) return s;
        return font.plainSubstrByWidth(s, Math.max(0, maxW));
    }

    private void drawTitleBar(GuiGraphics g, int x, int y) {
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 12, RcwsHudPaint.RAIL);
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
        String esc = "ESC 退出";
        int ex = x + imageWidth - 8 - font.width(esc);
        RcwsHudPaint.text(g, font, esc, ex, y + 3, RcwsHudPaint.SYM_DIM);
        boolean linked = station() != null;
        String conn = linked ? "连接" : "断开";
        int connC = linked ? RcwsHudPaint.CONN : RcwsHudPaint.CAUTION;
        int cw = font.width(conn) + 6;
        int c1 = ex - 8;
        int c0 = c1 - cw;
        RcwsHudPaint.box(g, c0, y + 1, c1, y + 11, connC);
        RcwsHudPaint.text(g, font, conn, c0 + 3, y + 3, connC);
        int room = c0 - 8 - (x + 6);
        name = fit(name, room);
        RcwsHudPaint.text(g, font, name, x + 6, y + 3, RcwsHudPaint.SYM);
        int sub = x + 6 + font.width(name) + 8;
        String subtitle = fit(RcwsText.subtitle(kind, ship), c0 - 8 - sub);
        if (subtitle != null && !subtitle.isEmpty()) RcwsHudPaint.text(g, font, subtitle, sub, y + 3, RcwsHudPaint.SYM_DIM);
    }

    /** Rebuilt every frame with the rail and key row, so hit boxes always match what is drawn. */
    private final java.util.List<RcwsClickZone> clickZones = new java.util.ArrayList<>();

    private void drawRail(GuiGraphics g, int x, int y, int w, int h) {
        RcwsStationBlockEntity station = station();
        int[] heights = RcwsScreenRules.railHeights(kind, h);
        int cy = y;
        iffX0 = iffY0 = iffX1 = iffY1 = 0;
        for (int i = 0; i < heights.length; i++) {
            int bh = heights[i];
            if (bh <= 0) continue;
            RcwsHudPaint.rail(g, x, cy, w, bh);
            switch (RcwsScreenRules.RAIL[i]) {
                case AMMO_BLOCK -> drawAmmo(g, station, x, cy, w, bh);
                case MISSILE_BLOCK -> drawMissiles(g, station, x, cy, w, bh);
                case MODE_BLOCK -> drawModes(g, station, x, cy, w, bh);
                case IFF_BLOCK -> drawIff(g, station, x, cy, w, bh);
                case FOV_BLOCK -> drawFov(g, x, cy, w, bh);
                default -> {
                }
            }
            cy += bh + RcwsScreenRules.RAIL_GAP;
        }
    }

    private void headerRow(GuiGraphics g, String left, String right, int x, int y, int w) {
        RcwsHudPaint.text(g, font, left, x + 4, y + 3, RcwsHudPaint.SYM_DIM);
        if (right != null && !right.isEmpty()) {
            RcwsHudPaint.text(g, font, right, x + w - 5 - font.width(right), y + 3, RcwsHudPaint.SYM_DIM);
        }
    }

    private void drawAmmo(GuiGraphics g, RcwsStationBlockEntity station, int x, int y, int w, int h) {
        int ammo = station == null ? 0 : station.gunAmmo();
        int cap = heavy ? RcwsStationBlockEntity.CANNON_BOX : RcwsStationBlockEntity.MG_BOX;
        int wait = station == null ? 0 : station.gunLeft();
        headerRow(g, kind.gunName, RcwsText.seconds(kind.intervalTicks), x, y, w);
        float scale = h >= 36 ? 2.0F : 1.0F;
        String big = Integer.toString(Math.max(0, ammo));
        RcwsHudPaint.bigText(g, font, big, x + 4, y + 13, RcwsHudPaint.SYM, scale);
        int baseY = y + 13 + Math.round(8 * scale) - 8;
        RcwsHudPaint.text(g, font, RcwsText.ofCap(cap), x + 4 + Math.round(font.width(big) * scale) + 4, baseY,
                RcwsHudPaint.SYM_DIM);
        String ready = RcwsText.gunReady(ammo, wait);
        RcwsHudPaint.text(g, font, ready, x + w - 5 - font.width(ready), baseY,
                ammo > 0 && wait <= 0 ? RcwsHudPaint.CONN : RcwsHudPaint.CAUTION);
        int barY = y + h - 6;
        g.fill(x + 4, barY, x + w - 4, barY + 3, 0xFF1A1E22);
        int fill = Math.round((w - 8) * (cap <= 0 ? 0 : Mth.clamp(ammo / (float) cap, 0.0F, 1.0F)));
        g.fill(x + 4, barY, x + 4 + fill, barY + 3, RcwsHudPaint.SYM);
    }

    private void drawMissiles(GuiGraphics g, RcwsStationBlockEntity station, int x, int y, int w, int h) {
        int missiles = station == null ? 0 : station.heatAmmo();
        int wait = station == null ? 0 : station.heatLeft();
        int capN = RcwsStationBlockEntity.HEAT_CAP;
        clickZones.add(new RcwsClickZone(x, y, x + w, y + h, () -> act(RcwsAction.MISSILE)));
        headerRow(g, "反坦克导弹 HEAT", RcwsKeys.label(RcwsKeys.MISSILE), x, y, w);
        int gap = 2;
        int cell = Math.max(4, (w - 8 - gap * (capN - 1)) / capN);
        for (int i = 0; i < capN; i++) {
            int c0 = x + 4 + i * (cell + gap);
            if (i < missiles) g.fill(c0, y + 12, c0 + cell, y + 18, RcwsHudPaint.SYM);
            else RcwsHudPaint.box(g, c0, y + 12, c0 + cell - 1, y + 18, RcwsHudPaint.SYM_DIM);
        }
        int rowY = y + h - 10;
        RcwsHudPaint.text(g, font, RcwsText.count(missiles, capN), x + 4, rowY, RcwsHudPaint.SYM_DIM);
        if (wait > 0) {
            String t = RcwsText.reload(wait);
            RcwsHudPaint.text(g, font, t, x + w - 5 - font.width(t), rowY, RcwsHudPaint.CAUTION);
        }
    }

    private void drawModes(GuiGraphics g, RcwsStationBlockEntity station, int x, int y, int w, int h) {
        boolean locked = station != null && station.lockShip() > 0L;
        boolean lasing = station != null && station.lasing();
        boolean prox = station != null && station.prox();
        int cw = (w - 10) / 2;
        int ch = Math.min(12, (h - 8) / 2);
        int r0 = y + 3;
        int r1 = r0 + ch + 2;
        int c0 = x + 3;
        int c1 = x + 5 + cw;
        modeCell(g, c0, r0, cw, ch, RcwsKeys.LOCK, RcwsAction.LOCK, locked, locked ? 1 : 0);
        modeCell(g, c1, r0, cw, ch, RcwsKeys.LASER, RcwsAction.LASER, lasing, lasing ? 2 : 0);
        modeCell(g, c0, r1, cw, ch, RcwsKeys.PROX, RcwsAction.PROX, prox, prox ? 1 : 0);
        modeCell(g, c1, r1, cw, ch, RcwsKeys.THERMAL, RcwsAction.THERMAL, thermal, thermal ? 1 : 0);
    }

    private void modeCell(GuiGraphics g, int x, int y, int w, int h, KeyMapping key, RcwsAction action, boolean on, int look) {
        clickZones.add(new RcwsClickZone(x, y, x + w, y + h, () -> act(action)));
        RcwsHudPaint.modeCell(g, font, x, y, w, h, RcwsKeys.label(key), RcwsText.mode(action, on, blackHot), look);
    }

    private void drawIff(GuiGraphics g, RcwsStationBlockEntity station, int x, int y, int w, int h) {
        boolean editing = iffEditing();
        int code = station == null ? 0 : station.iffCode();
        headerRow(g, "IFF 码", editing ? "Enter 确认" : "同码才能引导", x, y, w);
        int gap = 3;
        int top = y + 13;
        int bottom = y + h - 3;
        int cellW = (w - 8 - gap * 3) / 4;
        int cellH = Math.max(8, bottom - top);
        iffX0 = x + 4;
        iffY0 = top;
        iffX1 = iffX0 + cellW * 4 + gap * 3;
        iffY1 = top + cellH;
        if (iffPanel != null && iffPanel.box != null) {
            iffPanel.box.setX(iffX0);
            iffPanel.box.setY(iffY0);
            iffPanel.box.setWidth(iffX1 - iffX0);
            iffPanel.box.setHeight(cellH);
        }
        clickZones.add(new RcwsClickZone(iffX0, iffY0, iffX1, iffY1, this::beginIffEdit));
        String typed = iffPanel == null || iffPanel.box == null ? "" : iffPanel.box.getValue();
        char[] cells = RcwsText.iffCells(typed, code, editing);
        float scale = cellH >= 15 ? 1.5F : 1.0F;
        boolean caretOn = (System.currentTimeMillis() / 400L) % 2L == 0L;
        for (int i = 0; i < 4; i++) {
            int c0 = iffX0 + i * (cellW + gap);
            g.fill(c0, top, c0 + cellW, top + cellH, WELL);
            RcwsHudPaint.box(g, c0, top, c0 + cellW - 1, top + cellH - 1, editing ? RcwsHudPaint.SYM : RcwsHudPaint.SYM_DIM);
            String d = String.valueOf(cells[i]);
            int dw = Math.round(font.width(d) * scale);
            int dh = Math.round(8 * scale);
            RcwsHudPaint.bigText(g, font, d, c0 + (cellW - dw) / 2, top + (cellH - dh) / 2 + 1,
                    cells[i] == '-' ? RcwsHudPaint.SYM_DIM : RcwsHudPaint.SYM, scale);
            if (editing && caretOn && i == Math.min(3, typed.length())) {
                g.fill(c0 + 2, top + cellH - 3, c0 + cellW - 2, top + cellH - 2, RcwsHudPaint.SYM);
            }
        }
    }

    private void drawFov(GuiGraphics g, int x, int y, int w, int h) {
        headerRow(g, "视场", "滚轮", x, y, w);
        int gap = 2;
        int n = RcwsFeel.FOV_DEG.length;
        int cw = (w - 8 - gap * (n - 1)) / n;
        for (int i = 0; i < n; i++) {
            int c0 = x + 4 + i * (cw + gap);
            int step = i;
            clickZones.add(new RcwsClickZone(c0, y + 12, c0 + cw, y + 24, () -> setFovStep(step)));
            String f = RcwsFeel.fovName(i);
            if (i == fovStep) {
                g.fill(c0, y + 12, c0 + cw, y + 24, RcwsHudPaint.SYM);
                g.drawString(font, f, c0 + (cw - font.width(f)) / 2, y + 14, RcwsHudPaint.INK, false);
            } else {
                RcwsHudPaint.box(g, c0, y + 12, c0 + cw - 1, y + 23, RcwsHudPaint.SYM_DIM);
                RcwsHudPaint.centered(g, font, f, c0 + cw / 2, y + 14, RcwsHudPaint.SYM_DIM);
            }
        }
        if (h >= 46) headerRow(g, "转炮灵敏度", "Ctrl+滚轮", x, y + 25, w);
        String v = RcwsText.sens(sens);
        int barY = y + h - 7;
        int barEnd = x + w - 8 - font.width(v);
        g.fill(x + 4, barY, barEnd, barY + 3, 0xFF1A1E22);
        int fill = Math.round((barEnd - x - 4) * RcwsFeel.sensFraction(sens));
        g.fill(x + 4, barY, x + 4 + Math.max(0, fill), barY + 3, RcwsHudPaint.SYM);
        RcwsHudPaint.text(g, font, v, x + w - 5 - font.width(v), barY - 3, RcwsHudPaint.SYM);
    }

    /** Keycap text per key-row entry, in {@link RcwsScreenRules#keyRow} order; the label sits in [1]. */
    private String[][] keyCaps() {
        List<RcwsAction> row = RcwsScreenRules.keyRow(kind, full);
        String[][] out = new String[row.size()][];
        for (int i = 0; i < row.size(); i++) {
            RcwsAction a = row.get(i);
            String cap = switch (a) {
                case SLEW -> RcwsText.slewCap(RcwsKeys.label(RcwsKeys.SLEW_UP), RcwsKeys.label(RcwsKeys.SLEW_LEFT),
                        RcwsKeys.label(RcwsKeys.SLEW_DOWN), RcwsKeys.label(RcwsKeys.SLEW_RIGHT));
                case FIRE -> "左键";
                case FOV -> "滚轮";
                case LOCK -> RcwsKeys.label(RcwsKeys.LOCK);
                case LASER -> RcwsKeys.label(RcwsKeys.LASER);
                case MISSILE -> RcwsKeys.label(RcwsKeys.MISSILE);
                case PROX -> RcwsKeys.label(RcwsKeys.PROX);
                case STAB -> RcwsKeys.label(RcwsKeys.STAB);
                case THERMAL -> RcwsKeys.label(RcwsKeys.THERMAL);
                case DISPLAY -> RcwsKeys.label(RcwsKeys.DISPLAY);
            };
            String label = a == RcwsAction.DISPLAY ? RcwsScreenRules.displayLabel(full) : a.label;
            out[i] = new String[]{cap, label};
        }
        return out;
    }

    private int[] keyWidths(String[][] caps) {
        int[] w = new int[caps.length];
        for (int i = 0; i < caps.length; i++) {
            int cap = Math.max(10, font.width(caps[i][0]) + 6);
            w[i] = cap + 3 + font.width(caps[i][1]);
        }
        return w;
    }

    private void drawKeyRow(GuiGraphics g, int x, int y, int maxW) {
        String[][] caps = keyCaps();
        int[] widths = keyWidths(caps);
        int[][] at = RcwsScreenRules.wrapKeys(widths, maxW);
        List<RcwsAction> row = RcwsScreenRules.keyRow(kind, full);
        for (int i = 0; i < caps.length; i++) {
            int kx = x + at[i][0];
            int ky = y + at[i][1] * RcwsScreenRules.KEY_LINE;
            int cw = RcwsHudPaint.keycap(g, font, kx, ky, caps[i][0]);
            RcwsHudPaint.text(g, font, caps[i][1], kx + cw + 3, ky + 2, RcwsHudPaint.SYM_DIM);
            RcwsAction a = row.get(i);
            if (a == RcwsAction.DISPLAY) {
                clickZones.add(new RcwsClickZone(kx, ky, kx + widths[i], ky + 11, () -> act(RcwsAction.DISPLAY)));
            }
        }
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
        kind = RcwsStationKind.of(heavy, pod);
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
