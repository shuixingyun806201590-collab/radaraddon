package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.airborne.AirbornePgMission;
import com.yourname.radaraddon.client.AirborneMissionClient;
import com.yourname.radaraddon.client.AirborneSketchClient;
import com.yourname.radaraddon.client.CrewBusClient;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.worldmap.WorldMapApi;
import com.yourname.radaraddon.client.worldmap.WorldMapEngine;
import com.yourname.radaraddon.client.worldmap.WorldMapSaClient;
import com.yourname.radaraddon.client.worldmap.WorldMapShips;
import com.yourname.radaraddon.client.worldmap.WorldMapView;
import com.yourname.radaraddon.client.worldmap.RadioCopHandoff;
import com.yourname.radaraddon.client.worldmap.RadioNatoMenu;
import com.yourname.radaraddon.client.worldmap.RadioNetMarksOverlay;
import com.yourname.radaraddon.client.RadioNetClient;
import com.yourname.radaraddon.firecontrol.BombReleaseSolver;
import com.yourname.radaraddon.network.AirborneMissionActionPacket;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.DesignatorManualTargetPacket;
import com.yourname.radaraddon.network.DesignatorSelectPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.SetGpsAimPacket;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import com.yourname.radaraddon.network.AirborneEsmPlotSnap;

/**
 * 全屏世界图（无洞穴层）。FCR GPS 点选；精确制导任务可多标记；J 键运维图仅 OP。
 */
public class WorldMapScreen extends Screen {

    private final Screen parent;
    @Nullable private final BlockPos fcrPos;
    private final boolean pickGps;
    private final boolean missionGps;
    private final boolean opsMap;
    private final boolean pickDesignator;
    private final WorldMapView view = new WorldMapView();
    private boolean dragging;
    private int dragPx;
    private boolean centered;
    @Nullable private Vec3 cursorWorld;
    private final List<WorldMapPylonChip> chips = new ArrayList<>();
    private int clipX, clipY, clipW, clipH;

    public WorldMapScreen(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps) {
        this(parent, fcrPos, pickGps, false, false);
    }

    public WorldMapScreen(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps, boolean missionGps) {
        this(parent, fcrPos, pickGps, missionGps, false);
    }

    public WorldMapScreen(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps, boolean missionGps, boolean opsMap) {
        this(parent, fcrPos, pickGps, missionGps, opsMap, false);
    }

    public WorldMapScreen(@Nullable Screen parent, @Nullable BlockPos fcrPos, boolean pickGps, boolean missionGps,
                          boolean opsMap, boolean pickDesignator) {
        super(Component.translatable(opsMap ? "gui.radaraddon.worldmap.ops"
                : (missionGps ? "gui.radaraddon.worldmap.mission"
                : (pickDesignator ? "gui.radaraddon.worldmap.designator"
                : (pickGps ? "gui.radaraddon.worldmap.gps" : "gui.radaraddon.worldmap.title")))));
        this.parent = parent;
        this.fcrPos = fcrPos;
        this.pickGps = pickGps;
        this.missionGps = missionGps;
        this.opsMap = opsMap;
        this.pickDesignator = pickDesignator;
    }

    public boolean isOpsMap() {
        return opsMap;
    }

    private int mapTop() {
        if (!missionGps) return 34;
        int n = countGpsPylons();
        int rows = n <= 0 ? 1 : (n + gpsChipCols() - 1) / gpsChipCols();
        return Math.max(28, 4 + rows * 26) + 18;
    }

    private int gpsChipCols() {
        int chipW = 58;
        int startX = 96;
        int maxX = Math.max(startX + chipW, this.width - 160);
        return Math.max(1, (maxX - startX) / chipW);
    }

    private int countGpsPylons() {
        if (fcrPos == null) return 0;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed == null || feed.pylons == null) return 0;
        int n = 0;
        for (AirbornePylonSnap p : feed.pylons) {
            if (p != null && p.pgWeapon() && p.pos() != null) n++;
        }
        return n;
    }

    @Override
    protected void init() {
        WorldMapEngine.INSTANCE.mapOpen = true;
        Minecraft mc = Minecraft.getInstance();
        if (!centered && mc.player != null) {
            Vec3 p = mc.player.position();
            view.center(p.x, p.z);
            view.pxPerBlock = 1.0;
            centered = true;
        }
    }

    @Override
    public void removed() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        WorldMapEngine.INSTANCE.flush();
        com.yourname.radaraddon.client.ShaderPipelineCompat.restoreAfterGui();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        WorldMapEngine.INSTANCE.mapOpen = false;
        if (opsMap) {
            RadarAddonNetwork.INSTANCE.sendToServer(
                    new com.yourname.radaraddon.network.OpsMapActionPacket(
                            com.yourname.radaraddon.network.OpsMapActionPacket.Action.CLOSE, 0));
        }
        if (minecraft != null) minecraft.setScreen(parent);
        RadioCopHandoff.close();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        int x = 0, y = mapTop(), w = this.width, h = this.height - mapTop() - 16;
        clipX = x;
        clipY = y;
        clipW = Math.max(1, w);
        clipH = Math.max(1, h);
        g.fill(0, 0, this.width, this.height, 0xFF030806);
        WorldMapApi.paint(g, x, y, w, h, view, mx, my);
        g.enableScissor(x, y, x + w, y + h);
        try {
            if (opsMap) {
                com.yourname.radaraddon.client.worldmap.WorldMapOpsOverlay.draw(g, this.font, x, y, w, h, view);
            }
            drawOwnship(g, x, y, w, h);
            if (!missionGps && !opsMap) drawGps(g, x, y, w, h);
            if (!opsMap) drawContacts(g, x, y, w, h);
            if (!opsMap) drawEsmPlots(g, x, y, w, h);
            if (missionGps) drawMissionOverlay(g, x, y, w, h);
            if (!opsMap && !pickDesignator && fcrPos != null) {
                AirborneSketchClient.paint(g, view, x, y, w, h, null, fcrPos);
            }
            if (pickDesignator) drawDesignatorLock(g, x, y, w, h);
            if (!opsMap) {
                RadioNetMarksOverlay.draw(g, this.font, x, y, w, h, view, -1, null, mx, my);
            }
        } finally {
            g.disableScissor();
        }
        WorldMapApi.restoreGuiAfterBlit();
        cursorWorld = view.screenToWorld(mx, my, x, y, w, h);
        drawHud(g, mx, my);
        super.render(g, mx, my, pt);
        RadioCopHandoff.draw(g, this.font, mx, my);
    }

    private void drawOwnship(GuiGraphics g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Vec3 p = mc.player.position();
        int[] s = view.worldToScreen(p.x, p.z, x, y, w, h);
        float yaw = mc.player.getYRot();
        if (mc.level != null && VS2ReflectionHelper.isVS2Present()) {
            Object ship = VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition());
            if (ship != null) {
                Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
                if (fwd != null && fwd.lengthSqr() > 1e-6) {
                    yaw = (float) Math.toDegrees(Math.atan2(-fwd.x, fwd.z));
                }
            }
        }
        double rad = Math.toRadians(yaw);
        int x2 = s[0] - (int) (Math.sin(rad) * 8);
        int y2 = s[1] + (int) (Math.cos(rad) * 8);
        g.fill(s[0] - 1, s[1] - 1, s[0] + 2, s[1] + 2, RadarWorkstationUi.MIL_PHOS);
        hline(g, s[0], s[1], x2, y2, RadarWorkstationUi.MIL_PHOS);
    }

    private void drawGps(GuiGraphics g, int x, int y, int w, int h) {
        if (!CrewBusClient.hasGps || CrewBusClient.gps == null || CrewBusClient.gps.lengthSqr() < 1) return;
        int[] s = view.worldToScreen(CrewBusClient.gps.x, CrewBusClient.gps.z, x, y, w, h);
        Minecraft mc = Minecraft.getInstance();
        Vec3 pos = mc.player != null ? mc.player.position() : Vec3.ZERO;
        Vec3 vel = mc.player != null ? mc.player.getDeltaMovement() : Vec3.ZERO;
        float hdg = mc.player != null ? mc.player.getYRot() : 0f;
        Object ship = mc.level != null && mc.player != null
                ? VS2ReflectionHelper.getShipManagingPos(mc.level, mc.player.blockPosition()) : null;
        var own = BombReleaseSolver.captureOwn(ship, pos, vel, hdg);
        float ring = BombReleaseSolver.maxReleaseRange(own, CrewBusClient.gps);
        if (ring < 8f) ring = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
        int rPx = (int) Math.round(ring * view.pxPerBlock);
        boolean in = BombReleaseSolver.inReleaseRing(own, CrewBusClient.gps, ring);
        dashCircle(g, s[0], s[1], Math.max(8, rPx),
                in ? RadarWorkstationUi.MIL_PHOS : 0x88FFFFFF);
        int col = RadarWorkstationUi.MIL_AMBER;
        g.fill(s[0] - 1, s[1] - 6, s[0] + 2, s[1] + 7, col);
        g.fill(s[0] - 6, s[1] - 1, s[0] + 7, s[1] + 2, col);
        g.drawString(this.font, String.format("GPS  R %.0f", (double) ring), s[0] + 7, s[1] - 10, col, false);
    }

    private void drawContacts(GuiGraphics g, int x, int y, int w, int h) {
        if (fcrPos == null) return;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed == null || feed.targets == null) return;
        for (var t : feed.targets) {
            int[] s = view.worldToScreen(t.pos().x, t.pos().z, x, y, w, h);
            if (s[0] < x || s[1] < y || s[0] > x + w || s[1] > y + h) continue;
            boolean lock = t.shipId() == feed.primaryLockedId;
            if (t.iffFriend()) {
                RadarWorkstationUi.drawIffFriendBlip(g, this.font, s[0], s[1]);
                continue;
            }
            int col = lock ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_TEXT;
            int half = lock ? 3 : 2;
            g.fill(s[0] - half, s[1] - half, s[0] + half + 1, s[1] + half + 1, col);
        }
    }

    private void drawEsmPlots(GuiGraphics g, int x, int y, int w, int h) {
        if (fcrPos == null) return;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed == null || !feed.hasEsm || feed.esmPlots == null || feed.esmPlots.isEmpty()) return;
        long t = System.currentTimeMillis();
        for (var p : feed.esmPlots) {
            int[] s = view.worldToScreen(p.x(), p.z(), x, y, w, h);
            int rPx = Math.max(8, (int) Math.round(p.radius() * view.pxPerBlock));
            if (s[0] + rPx < x || s[0] - rPx > x + w || s[1] + rPx < y || s[1] - rPx > y + h) continue;
            if (rPx <= 180) fillDisk(g, s[0], s[1], rPx, 0x334B5C28, x, y, w, h);
            dashCircle(g, s[0], s[1], rPx, 0xAA39FF14);
            dashCircle(g, s[0], s[1], Math.max(6, rPx / 2), 0x6639FF14);
            int tick = rPx <= 140 ? rPx : 14;
            for (int i = 0; i < 4; i++) {
                double a = i * Math.PI / 2.0;
                hline(g, s[0], s[1],
                        s[0] + (int) Math.round(Math.cos(a) * tick),
                        s[1] + (int) Math.round(Math.sin(a) * tick),
                        0x66556B2F);
            }
            double sweep = (t % 3600L) / 3600.0 * Math.PI * 2.0;
            int sweepR = Math.min(rPx, Math.max(clipW, clipH));
            hline(g, s[0], s[1],
                    s[0] + (int) Math.round(Math.cos(sweep) * sweepR),
                    s[1] + (int) Math.round(Math.sin(sweep) * sweepR),
                    0xEE39FF14);
            g.fill(s[0] - 1, s[1] - 5, s[0] + 2, s[1] + 6, 0xFF39FF14);
            g.fill(s[0] - 5, s[1] - 1, s[0] + 6, s[1] + 2, 0xFF39FF14);
            String lab = switch (p.kind()) {
                case 1 -> "FCR";
                case 2 -> "A/A";
                default -> "SRH";
            };
            g.drawString(this.font, lab, s[0] + 7, s[1] - 11, 0xFF39FF14, false);
        }
    }

    private static void fillDisk(GuiGraphics g, int cx, int cy, int r, int col,
                                 int mapX, int mapY, int mapW, int mapH) {
        int y0 = Math.max(mapY, cy - r);
        int y1 = Math.min(mapY + mapH, cy + r);
        double rSq = (double) r * r;
        for (int yy = y0; yy < y1; yy++) {
            int dy = yy - cy;
            int hw = (int) Math.sqrt(Math.max(0.0, rSq - (double) dy * dy));
            int x0 = Math.max(mapX, cx - hw);
            int x1 = Math.min(mapX + mapW, cx + hw + 1);
            if (x1 > x0) g.fill(x0, yy, x1, yy + 1, col);
        }
    }

    private void drawMissionOverlay(GuiGraphics g, int x, int y, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 own = mc.player != null ? mc.player.position() : Vec3.ZERO;
        float ringR = AirborneMissionClient.maxRange;
        if (ringR < 8f) ringR = BombReleaseSolver.MIN_ALT * BombReleaseSolver.GPS_GLIDE_RATIO;
        for (AirbornePgMission m : AirborneMissionClient.missions) {
            int n = 0;
            for (AirbornePgMission.Leg l : m.legs) {
                n++;
                if (l.aim == null || l.aim.lengthSqr() < 1) continue;
                int[] s = view.worldToScreen(l.aim.x, l.aim.z, x, y, w, h);
                int col = l.state == AirbornePgMission.LEG_AIR ? RadarWorkstationUi.MIL_AMBER
                        : (l.state == AirbornePgMission.LEG_HIT ? RadarWorkstationUi.MIL_MUTED : 0xAAFFFFFF);
                g.fill(s[0] - 4, s[1] - 4, s[0] + 5, s[1] + 5, 0x55FFFFFF);
                g.fill(s[0] - 1, s[1] - 7, s[0] + 2, s[1] + 8, col);
                g.fill(s[0] - 7, s[1] - 1, s[0] + 8, s[1] + 2, col);
                float r = l.ringR > 8f ? l.ringR : ringR;
                dashCircle(g, s[0], s[1], (int) Math.round(r * view.pxPerBlock),
                        l.inRing ? RadarWorkstationUi.MIL_PHOS : 0x88FFFFFF);
                boolean agm = LaserPodRackScan.isAgmKind(l.kind) || LaserPodRackScan.isOpticalMitlKind(l.kind);
                boolean arm = LaserPodRackScan.isArmKind(l.kind);
                String lab = String.format("%s%d  R %.0f", arm ? "R" : (agm ? "A" : "J"), n, (double) r);
                if (l.state == AirbornePgMission.LEG_AIR) {
                    lab += String.format("  ETA %.0fs", l.etaSec);
                } else if (l.state == AirbornePgMission.LEG_PLAN && l.etaSec > 0.5f) {
                    lab += String.format("  TOT %.0fs", l.etaSec);
                }
                g.drawString(this.font, lab, s[0] + 8, s[1] - 12, 0xEEFFFFFF, false);
                Vec3 from = l.state == AirbornePgMission.LEG_AIR && l.munPos.lengthSqr() > 1 ? l.munPos : own;
                if (l.state != AirbornePgMission.LEG_HIT) {
                    int[] a = view.worldToScreen(from.x, from.z, x, y, w, h);
                    hline(g, a[0], a[1], s[0], s[1], l.state == AirbornePgMission.LEG_AIR
                            ? RadarWorkstationUi.MIL_AMBER : 0x88FFFFFF);
                    if (l.state == AirbornePgMission.LEG_AIR) {
                        g.fill(a[0] - 2, a[1] - 2, a[0] + 3, a[1] + 3, RadarWorkstationUi.MIL_AMBER);
                    }
                }
            }
        }
    }

    private void dashCircle(GuiGraphics g, int cx, int cy, int rPx, int col) {
        if (rPx < 6) return;
        int x0 = clipX, y0 = clipY, x1 = clipX + clipW, y1 = clipY + clipH;
        if (cx + rPx < x0 || cx - rPx >= x1 || cy + rPx < y0 || cy - rPx >= y1) return;
        int yy0 = Math.max(y0, cy - rPx);
        int yy1 = Math.min(y1, cy + rPx);
        double rSq = (double) rPx * rPx;
        int thick = rPx >= 80 ? 2 : 1;
        double rIn = Math.max(0, rPx - thick);
        double rInSq = rIn * rIn;
        for (int yy = yy0; yy < yy1; yy++) {
            int dy = yy - cy;
            int dySq = dy * dy;
            if (dySq > rSq) continue;
            int hw = (int) Math.sqrt(rSq - dySq);
            int hwIn = dySq >= rInSq ? 0 : (int) Math.sqrt(rInSq - dySq);
            plotDashRim(g, cx, cy, yy, cx - hw, cx - hwIn, col);
            plotDashRim(g, cx, cy, yy, cx + hwIn, cx + hw + 1, col);
        }
    }

    private void plotDashRim(GuiGraphics g, int cx, int cy, int yy, int xa, int xb, int col) {
        int x0 = Math.max(clipX, Math.min(xa, xb));
        int x1 = Math.min(clipX + clipW, Math.max(xa, xb));
        if (x1 <= x0) return;
        double ang = Math.atan2(yy - cy, (x0 + x1) * 0.5 - cx);
        int slot = (int) Math.floor((ang + Math.PI) * (12.0 / Math.PI));
        if ((slot & 1) != 0) return;
        g.fill(x0, yy, x1, yy + 1, col);
    }

    private void drawHud(GuiGraphics g, int mx, int my) {
        int topH = mapTop();
        g.fill(0, 0, this.width, topH, 0xF0101B26);
        g.fill(0, topH - 1, this.width, topH, 0xFF365361);
        g.fill(0, this.height - 16, this.width, this.height, 0xF0101B26);
        String title = opsMap ? "OPS  MAP"
                : (missionGps ? "WSO  PG MAP"
                : (pickDesignator ? "VLS  GPS MAP"
                : (pickGps ? "WSO  GPS MAP" : "GPS  地形图")));
        g.drawString(this.font, title, 8, 4, 0xFFE1EFF4, false);
        int titleEnd = 16 + font.width(title);
        if (fcrPos != null) {
            SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
            if (feed != null && (missionGps || pickGps)) {
                String esm = feed.hasEsm ? ("ESM " + (feed.esmPlots != null ? feed.esmPlots.size() : 0)) : "NO ESM";
                int esmX = missionGps ? 8 : titleEnd;
                g.drawString(this.font, esm, esmX, missionGps ? 16 : 4,
                        feed.hasEsm ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_AMBER, false);
                if (!missionGps) titleEnd += font.width(esm) + 12;
            }
        }
        chips.clear();
        if (missionGps) drawPylonChips(g);
        String status = WorldMapEngine.INSTANCE.status();
        int statusWidth = missionGps ? Math.min(148, width - 8) : Math.max(0, width - titleEnd - 8);
        String shownStatus = font.plainSubstrByWidth(status, statusWidth);
        g.drawString(font, shownStatus, width - 8 - font.width(shownStatus), 4, 0xFF87ABB9, false);

        String location;
        if (cursorWorld != null) {
            int wx = net.minecraft.util.Mth.floor(cursorWorld.x), wz = net.minecraft.util.Mth.floor(cursorWorld.z);
            location = String.format(java.util.Locale.ROOT, "X %d  Z %d  ·  %s", wx, wz, WorldMapApi.elevationAt(wx, wz));
        } else {
            location = "移动光标查看坐标与地形高度";
        }
        g.drawString(font, font.plainSubstrByWidth(location, Math.max(0, width - 52)), 8, topH - 13,
                0xFFC3D9E2, false);
        g.drawString(font, "N ↑", width - 34, topH - 13, 0xFF74DBEC, false);

        if (WorldMapShips.hoverSlug != null && !WorldMapShips.hoverSlug.isBlank()) {
            String ship = (WorldMapSaClient.isFriend(WorldMapShips.hoverId) ? "友方 " : "载具 ")
                    + WorldMapShips.hoverSlug;
            ship = font.plainSubstrByWidth(ship, Math.max(0, width - 28));
            int sw = font.width(ship);
            g.fill(8, topH + 7, sw + 20, topH + 23, 0xDA101B26);
            g.drawString(font, ship, 14, topH + 11, RadarWorkstationUi.MIL_TEXT, false);
        }
        String hint = opsMap
                ? Component.translatable("gui.radaraddon.worldmap.hint_ops").getString()
                : (missionGps
                ? Component.translatable("gui.radaraddon.worldmap.hint_mission").getString()
                : (pickDesignator
                ? Component.translatable("gui.radaraddon.worldmap.hint_designator").getString()
                : (pickGps
                ? Component.translatable("gui.radaraddon.worldmap.hint_gps").getString()
                : Component.translatable("gui.radaraddon.worldmap.hint").getString())));
        boolean canDelete = (pickGps || missionGps) && (CrewBusClient.hasGps || AirborneMissionClient.anyMarkers());
        String del = missionGps ? "DEL=UNDO" : "DEL=CLR";
        int hintWidth = width - 16 - (canDelete ? font.width(del) + 12 : 0);
        g.drawString(this.font, font.plainSubstrByWidth(hint, Math.max(0, hintWidth)), 8, this.height - 12,
                0xFF87ABB9, false);
        if (canDelete) g.drawString(font, del, width - 8 - font.width(del), height - 12,
                RadarWorkstationUi.MIL_AMBER, false);
        if (opsMap) {
            String ops = String.format("AI %d%%  VANILLA %d%%  AUTO-I %s  AUTO-M %s  HOT %d",
                    com.yourname.radaraddon.client.ops.OpsMapClient.aiPct,
                    com.yourname.radaraddon.client.ops.OpsMapClient.vanillaPct,
                    com.yourname.radaraddon.client.ops.OpsMapClient.autoItems ? "ON" : "OFF",
                    com.yourname.radaraddon.client.ops.OpsMapClient.autoMobs ? "ON" : "OFF",
                    com.yourname.radaraddon.client.ops.OpsMapClient.hot.size());
            g.drawString(font, font.plainSubstrByWidth(ops, Math.max(0, width - 140)), 8, height - 28,
                    RadarWorkstationUi.MIL_AMBER, false);
        }
        double barM = com.yourname.radaraddon.client.worldmap.WorldMapPresentation.rulerMeters(view.pxPerBlock,
                Math.min(112, width * .25));
        int barPx = (int) Math.round(barM * view.pxPerBlock);
        if (barPx >= 12) {
            int bx = width - 16 - barPx, by = height - 28;
            g.fill(bx - 5, by - 14, width - 10, by + 5, 0xDA101B26);
            g.fill(bx, by, bx + barPx, by + 1, 0xFFA9C8D5);
            g.fill(bx, by - 2, bx + 1, by + 3, 0xFFD5E9F2);
            g.fill(bx + barPx - 1, by - 2, bx + barPx, by + 3, 0xFFD5E9F2);
            g.drawString(font, com.yourname.radaraddon.client.worldmap.WorldMapPresentation.distance(barM),
                    bx, by - 10, 0xFFA9C8D5, false);
        }
    }

    private void drawPylonChips(GuiGraphics g) {
        if (fcrPos == null) return;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        List<AirbornePylonSnap> pylons = feed != null && feed.pylons != null ? feed.pylons : List.of();
        int x = 96;
        int y = 2;
        int i = 0;
        int cols = gpsChipCols();
        int col = 0;
        int w = 54;
        AirbornePgMission sel = AirborneMissionClient.selected();
        for (AirbornePylonSnap p : pylons) {
            if (p == null || !p.pgWeapon() || p.pos() == null) continue;
            i++;
            boolean bound = p.pos().equals(AirborneMissionClient.bindRack);
            boolean used = sel != null && sel.usesRack(p.pos());
            int fill = !p.loaded() ? 0xFF101410
                    : (bound ? 0xAA3CFF6A : (used ? 0x553CFF6A : 0xFF0C1810));
            g.fill(x, y, x + w, y + 22, fill);
            RadarGuiTheme.drawBorder(g, x, y, w, 22,
                    bound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED);
            String tag = p.hudTag() + (p.count() > 1 ? "x" + p.count() : "");
            g.drawString(this.font, tag, x + 4, y + 3,
                    p.loaded() ? RadarWorkstationUi.MIL_TEXT : RadarWorkstationUi.MIL_MUTED, false);
            g.drawString(this.font, used ? "SET" : String.valueOf(i), x + 4, y + 12,
                    bound ? RadarWorkstationUi.MIL_PHOS : RadarWorkstationUi.MIL_MUTED, false);
            chips.add(new WorldMapPylonChip(x, y, x + w, y + 22, p.pos()));
            col++;
            if (col >= cols) {
                col = 0;
                x = 96;
                y += 26;
            } else {
                x += w + 4;
            }
        }
        if (i == 0) {
            g.drawString(this.font, "无 GPS 挂载", 96, 8, RadarWorkstationUi.MIL_AMBER, false);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (RadioCopHandoff.isOpen() && RadioCopHandoff.click(mx, my, button)) return true;
        if (missionGps && button == 0 && my < mapTop()) {
            for (WorldMapPylonChip c : chips) {
                if (mx >= c.x0 && mx < c.x1 && my >= c.y0 && my < c.y1 && fcrPos != null) {
                    byte mid = AirborneMissionClient.selectedId;
                    RadarAddonNetwork.INSTANCE.sendToServer(AirborneMissionActionPacket.bind(fcrPos, mid, c.rack));
                    return true;
                }
            }
        }
        if (button == 0 || button == 1) {
            dragging = true;
            dragPx = 0;
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            view.panPixels(dx, dy);
            dragPx += (int) Math.abs(dx) + (int) Math.abs(dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean was = dragging;
        int dragged = dragPx;
        dragging = false;
        dragPx = 0;
        if (!was || dragged >= 8 || opsMap) return super.mouseReleased(mx, my, button);
        int mapY = mapTop();
        int mapH = this.height - mapTop() - 16;
        if (mx < 0 || my < mapY || mx >= this.width || my >= mapY + mapH) {
            return super.mouseReleased(mx, my, button);
        }
        if (button == 1) {
            var mark = RadioNetMarksOverlay.hitMark(mx, my, 0, mapY, this.width, mapH, view);
            if (mark != null) {
                RadioNatoMenu.openMark((int) mx, (int) my, mark, fcrPos != null ? fcrPos : RadioNetClient.radio);
                return true;
            }
            if (!missionGps && !opsMap && !pickDesignator) {
                Vec3 hit = view.screenToWorld(mx, my, 0, mapY, this.width, mapH);
                RadioNatoMenu.openPlace((int) mx, (int) my, hit, fcrPos != null ? fcrPos : RadioNetClient.radio);
                return true;
            }
        }
        if (fcrPos == null) return super.mouseReleased(mx, my, button);
        if (missionGps) {
            byte mid = AirborneMissionClient.selectedId;
            BlockPos bind = AirborneMissionClient.bindRack;
            if (button == 0) {
                long shipId = WorldMapShips.pick(view, 0, mapY, this.width, mapH, mx, my);
                if (shipId == 0L) shipId = pickContact(mx, my, mapY, mapH);
                if (shipId != 0L) {
                    markMission(mid, bind, null, shipId);
                    return true;
                }
                Vec3 hit = view.screenToWorld(mx, my, 0, mapY, this.width, mapH);
                if (hit != null) {
                    markMission(mid, bind, hit, 0L);
                }
                return true;
            }
            if (button == 1) {
                var plot = pickEsmPlot(mx, my, mapY, mapH);
                if (plot != null) {
                    Vec3 hit = new Vec3(plot.x(), plot.y(), plot.z());
                    RadarAddonNetwork.INSTANCE.sendToServer(
                            AirborneMissionActionPacket.emitter(fcrPos, mid, bind, hit, plot.shipId()));
                    toast("§aARM 标定雷达中心");
                    return true;
                }
                Vec3 hit = view.screenToWorld(mx, my, 0, mapY, this.width, mapH);
                if (hit != null) {
                    markMission(mid, bind, hit, 0L);
                }
                return true;
            }
        }
        if (pickDesignator && (button == 0 || button == 1)) {
            long shipId = WorldMapShips.pick(view, 0, mapY, this.width, mapH, mx, my);
            if (shipId != 0L) {
                RadarAddonNetwork.INSTANCE.sendToServer(new DesignatorSelectPacket(fcrPos, shipId));
                toast("§a垂发装定  VS #" + shipId);
                return true;
            }
            Vec3 hit = view.screenToWorld(mx, my, 0, mapY, this.width, mapH);
            if (hit != null) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        new DesignatorManualTargetPacket(fcrPos, hit.x, hit.z, 0.0));
                toast(String.format("§a垂发坐标  %.0f  %.0f  表层", hit.x, hit.z));
                return true;
            }
        }
        if (pickGps && (button == 0 || button == 1)) {
            long shipId = WorldMapShips.pick(view, 0, mapY, this.width, mapH, mx, my);
            if (shipId != 0L) {
                RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(fcrPos, shipId));
                toast("§aGPS  lock ship  " + shipId);
                return true;
            }
            Vec3 hit = view.screenToWorld(mx, my, 0, mapY, this.width, mapH);
            if (hit != null) {
                RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(fcrPos, hit));
                toast(String.format("§aGPS  %.0f  %.0f  %.0f", hit.x, hit.y, hit.z));
                return true;
            }
        }
        return super.mouseReleased(mx, my, button);
    }

    private AirborneEsmPlotSnap pickEsmPlot(
            double mx, double my, int mapY, int mapH) {
        if (fcrPos == null) return null;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed == null || !feed.hasEsm || feed.esmPlots == null) return null;
        AirborneEsmPlotSnap best = null;
        double bestD = 16 * 16;
        for (var p : feed.esmPlots) {
            int[] s = view.worldToScreen(p.x(), p.z(), 0, mapY, this.width, mapH);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = p;
            }
        }
        return best;
    }

    private long pickContact(double mx, double my, int mapY, int mapH) {
        if (fcrPos == null) return 0L;
        SensorFeedCache.AirborneFeed feed = SensorFeedCache.getAirborne(fcrPos);
        if (feed == null || feed.targets == null) return 0L;
        long best = 0L;
        double bestD = 12 * 12;
        for (var t : feed.targets) {
            if (t.shipId() == 0L || t.iffFriend()) continue;
            int[] s = view.worldToScreen(t.pos().x, t.pos().z, 0, mapY, this.width, mapH);
            double d = (s[0] - mx) * (s[0] - mx) + (s[1] - my) * (s[1] - my);
            if (d < bestD) {
                bestD = d;
                best = t.shipId();
            }
        }
        return best;
    }

    private void drawDesignatorLock(GuiGraphics g, int x, int y, int w, int h) {
        if (!(parent instanceof CoordinateDesignatorScreen des)) return;
        Vec3 lock = des.designatedPos;
        if (lock == null || lock.lengthSqr() < 1) return;
        int[] s = view.worldToScreen(lock.x, lock.z, x, y, w, h);
        int px = s[0], py = s[1];
        if (px < x || py < y || px > x + w || py > y + h) return;
        int col = des.isManualTarget ? RadarWorkstationUi.MIL_AMBER : RadarWorkstationUi.MIL_PHOS;
        g.fill(px - 6, py - 1, px + 7, py + 2, col);
        g.fill(px - 1, py - 6, px + 2, py + 7, col);
        g.fill(px - 8, py - 8, px + 9, py - 7, col);
        g.fill(px - 8, py + 7, px + 9, py + 8, col);
        String lab = des.isManualTarget ? "MAN" : ("VS #" + des.designatedShipId);
        g.drawString(this.font, lab, px + 8, py - 10, col, false);
    }

    private void toast(String s) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.displayClientMessage(Component.literal(s), true);
        }
    }

    private void markMission(byte mid, @Nullable BlockPos bind, @Nullable Vec3 hit, long shipId) {
        if (fcrPos == null) return;
        if (shipId != 0L) {
            RadarAddonNetwork.INSTANCE.sendToServer(AirborneMissionActionPacket.ship(fcrPos, mid, bind, shipId));
            RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.ship(fcrPos, shipId));
            toast("§a进表 VS #" + shipId);
            return;
        }
        if (hit == null) return;
        RadarAddonNetwork.INSTANCE.sendToServer(AirborneMissionActionPacket.point(fcrPos, mid, bind, hit));
        RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.point(fcrPos, hit));
        toast(String.format("§a标记  %.0f  %.0f  %.0f", hit.x, hit.y, hit.z));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (RadioNatoMenu.scroll(mx, my, delta)) return true;
        view.zoomAt(mx, my, 0, mapTop(), this.width, this.height - mapTop() - 16, delta > 0 ? 1.25 : 0.8);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (opsMap) {
            return super.keyPressed(key, scan, mods);
        }
        if (key == GLFW.GLFW_KEY_DELETE && fcrPos != null) {
            if (missionGps) {
                RadarAddonNetwork.INSTANCE.sendToServer(
                        AirborneMissionActionPacket.op(fcrPos, AirbornePgBoard.UNDO_LEG, AirborneMissionClient.selectedId));
            } else if (pickGps) {
                RadarAddonNetwork.INSTANCE.sendToServer(SetGpsAimPacket.clear(fcrPos));
            }
            return true;
        }
        if (key == GLFW.GLFW_KEY_C && minecraft != null && minecraft.player != null) {
            view.center(minecraft.player.getX(), minecraft.player.getZ());
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private void hline(GuiGraphics g, int x0, int y0, int x1, int y1, int col) {
        int[] p = {x0, y0, x1, y1};
        if (!clipToMap(p)) return;
        x0 = p[0];
        y0 = p[1];
        x1 = p[2];
        y1 = p[3];
        int dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
        if (dx == 0 && dy == 0) {
            g.fill(x0, y0, x0 + 1, y0 + 1, col);
            return;
        }
        if (dx == 0) {
            g.fill(x0, Math.min(y0, y1), x0 + 1, Math.max(y0, y1) + 1, col);
            return;
        }
        if (dy == 0) {
            g.fill(Math.min(x0, x1), y0, Math.max(x0, x1) + 1, y0 + 1, col);
            return;
        }
        if (dx >= dy) {
            if (x0 > x1) {
                int tx = x0, ty = y0;
                x0 = x1;
                y0 = y1;
                x1 = tx;
                y1 = ty;
            }
            for (int x = x0; x <= x1; x++) {
                int y = y0 + (int) Math.round((double) (y1 - y0) * (x - x0) / (double) (x1 - x0));
                g.fill(x, y, x + 1, y + 1, col);
            }
        } else {
            if (y0 > y1) {
                int tx = x0, ty = y0;
                x0 = x1;
                y0 = y1;
                x1 = tx;
                y1 = ty;
            }
            for (int y = y0; y <= y1; y++) {
                int x = x0 + (int) Math.round((double) (x1 - x0) * (y - y0) / (double) (y1 - y0));
                g.fill(x, y, x + 1, y + 1, col);
            }
        }
    }

    private int outcode(int x, int y) {
        int c = 0;
        if (x < clipX) c |= 1;
        else if (x >= clipX + clipW) c |= 2;
        if (y < clipY) c |= 4;
        else if (y >= clipY + clipH) c |= 8;
        return c;
    }

    private boolean clipToMap(int[] p) {
        double x0 = p[0], y0 = p[1], x1 = p[2], y1 = p[3];
        int xmin = clipX, ymin = clipY, xmax = clipX + clipW - 1, ymax = clipY + clipH - 1;
        int c0 = outcode((int) Math.round(x0), (int) Math.round(y0));
        int c1 = outcode((int) Math.round(x1), (int) Math.round(y1));
        for (int n = 0; n < 8; n++) {
            if ((c0 | c1) == 0) {
                p[0] = (int) Math.round(x0);
                p[1] = (int) Math.round(y0);
                p[2] = (int) Math.round(x1);
                p[3] = (int) Math.round(y1);
                return true;
            }
            if ((c0 & c1) != 0) return false;
            int c = c0 != 0 ? c0 : c1;
            double x, y;
            double dx = x1 - x0, dy = y1 - y0;
            if ((c & 4) != 0) {
                x = x0 + dx * (ymin - y0) / dy;
                y = ymin;
            } else if ((c & 8) != 0) {
                x = x0 + dx * (ymax - y0) / dy;
                y = ymax;
            } else if ((c & 2) != 0) {
                y = y0 + dy * (xmax - x0) / dx;
                x = xmax;
            } else {
                y = y0 + dy * (xmin - x0) / dx;
                x = xmin;
            }
            if (c == c0) {
                x0 = x;
                y0 = y;
                c0 = outcode((int) Math.round(x0), (int) Math.round(y0));
            } else {
                x1 = x;
                y1 = y;
                c1 = outcode((int) Math.round(x1), (int) Math.round(y1));
            }
        }
        return false;
    }
}
