package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.client.hmd.HmdSymbology;
import com.yourname.radaraddon.guidance.SeekerLampSnap;
import com.yourname.radaraddon.network.LaserPodRackEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.List;

/**
 * 光电吊舱 HUD：战争雷霆式磷光准星、RWR、SRC ESM、万向节 FOR、挂架清单。
 */
@OnlyIn(Dist.CLIENT)
public final class LaserPodHudRenderer {

    private static final Minecraft mc = Minecraft.getInstance();
    private static final int SEG = 64;

    private LaserPodHudRenderer() {}

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (!LaserPodClientController.isActive()) return;
        if (MissileChaseCamController.isActive()) return;
        GuiGraphics g = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int cx = w / 2;
        int cy = h / 2;

        long lock = LaserPodTrackClient.primaryId();
        if (lock == 0L) lock = LaserPodClientController.getLockedShipId();
        boolean locked = lock != 0L;
        var optical = com.yourname.radaraddon.client.eo.EoClientSession.state();
        if (optical != null)
            locked = "TRACKING".equals(optical.trackState);
        boolean lase = LaserPodClientController.isLasing();
        double range = LaserPodClientController.getAimRange();
        float zoom = LaserPodClientController.getZoomDisplay();
        float mag = zoom > 0.001f ? (1f / zoom) : 1f;
        boolean stab = LaserPodClientController.isStabEnabled();
        boolean flir = LaserPodClientController.isFlirMode();
        String mode = LaserPodClientController.getModeName();

        boolean eoPath = com.yourname.radaraddon.client.eo.EoClientSession.ready() || LaserPodClientController.wingmanEntityId == 0;
        if (eoPath) {
            // Targeting-pod display: white symbology, secondary panels only in the full display.
            int prevPhos = HmdSymbology.pushPhos(0xF2F2F2);
            try {
                com.yourname.radaraddon.client.eo.EoTgpHud.draw(g, w, h);
                if (com.yourname.radaraddon.client.eo.EoTgpHud.full()) drawSidePanels(g, w, h);
                com.yourname.radaraddon.client.eo.EoSeekerPreview.draw(g, w, h);
            } finally {
                HmdSymbology.PHOS = prevPhos;
            }
            return;
        }
        int prev = HmdSymbology.pushPhos(0xF2F2F2);
        try {
            com.yourname.radaraddon.client.eo.EoTgpHud.drawWingman(
                    g, w, h, LaserPodClientController.clientProfile.labelZh, wingmanHint());
            if (com.yourname.radaraddon.client.eo.EoTgpHud.full()) drawSidePanels(g, w, h);
            if (LaserPodClientController.clientProfile == com.yourname.radaraddon.wingman.WingmanPodProfile.LOYAL) {
                drawLoyalTd(g, w, h);
            }
            drawFireLamp(g, cx, cy);
            com.yourname.radaraddon.client.eo.EoSeekerPreview.draw(g, w, h);
        } finally {
            HmdSymbology.PHOS = prev;
        }
    }

    /**
     * Full-display side panels, each in its own quadrant clear of the crosshair line and the chrome
     * ({@link com.yourname.radaraddon.client.eo.EoTgpPanels}); a panel that does not fit is skipped. Drawn a step
     * dimmer than the pod symbology so the picture stays the focus.
     */
    private static void drawSidePanels(GuiGraphics g, int w, int h) {
        var layout = com.yourname.radaraddon.client.eo.EoTgpLayout.of(w, h);
        var p = com.yourname.radaraddon.client.eo.EoTgpPanels.of(layout, MitlFlightRoster.selectedSlot() != null
                || com.yourname.radaraddon.client.eo.RackSeekerTile.active());
        int prev = HmdSymbology.pushPhos(0xB9C3C3);
        try {
            if (p.rwr) drawRwr(g, p.rwrX, p.rwrY);
            if (p.stores) drawRackList(g, p.storesX, p.storesY);
            if (p.esm) drawEsm(g, p.esmX, p.esmY);
            if (p.infl) drawInflight(g, p.inflX, p.inflY);
        } finally {
            HmdSymbology.PHOS = prev;
        }
    }

    private static void drawOpticalTarget(GuiGraphics g, int w, int h) {
        var s=com.yourname.radaraddon.client.eo.EoClientSession.state();
        if(s==null||s.target==null||s.aim==null)return;
        boolean fresh=com.yourname.radaraddon.client.eo.EoClientSession.observationFresh();
        boolean tracking=fresh&&"TRACKING".equals(s.trackState);
        boolean memory=!fresh||"MEMORY".equals(s.trackState);
        if(!tracking&&!memory&&!"ACQUIRING".equals(s.trackState))return;
        int[] p=com.yourname.radaraddon.client.hmd.HudWorldProjector.projectOnScreen(mc,s.aim,w,h);
        if(p==null)return;
        boolean ready=tracking&&s.weaponState.contains("可发射");
        int color=memory?0xFFFFBF55:ready?0xFF63FF93:0xFFF1F5F3;
        if(memory)HmdSymbology.drawDashedBox(g,p[0],p[1],19,color);
        else HmdSymbology.drawBox(g,p[0],p[1],19,color,true);
        String label=memory?"观测记忆":ready?"可发射":tracking?"吊舱已跟踪":"捕获中";
        HmdSymbology.textCentered(g,mc.font,label,p[0],p[1]-31,color);
        if(ready&&s.weaponState.contains("待捕获"))HmdSymbology.textCentered(g,mc.font,"弹上待捕获",p[0],p[1]+24,0xFFFFBF55);
    }

    private static void drawSoftVignette(GuiGraphics g, int cx, int cy, int w, int h, float mag, boolean flir) {
        float strength = Mth.clamp((mag - 1.2f) / 8f, 0f, 1f);
        if (flir) strength = Math.max(strength, 0.22f);
        if (strength < 0.05f) return;
        int R = Math.min(w, h) / 2 - 6;
        float edgeA = 0.16f + strength * 0.28f;
        float innerFrac = 0.66f - strength * 0.08f;

        if (ShaderPipelineCompat.packInUse()) {
            int a = Math.min(180, (int) (edgeA * 220f)) << 24;
            g.fill(0, 0, w, 16, a);
            g.fill(0, h - 16, w, h, a);
            g.fill(0, 0, 16, h, a);
            g.fill(w - 16, 0, w, h, a);
            return;
        }

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionColorShader);
        BufferBuilder b = EoRenderMesh.begin(VertexFormat.Mode.TRIANGLE_STRIP, DefaultVertexFormat.POSITION_COLOR);
        float inner = R * innerFrac;
        for (int i = 0; i <= SEG; i++) {
            double a = Math.toRadians(i * 360.0 / SEG);
            float c = (float) Math.cos(a), s = (float) Math.sin(a);
            b.vertex(cx + inner * c, cy + inner * s, 0).color(0f, 0f, 0f, 0f).endVertex();
            b.vertex(cx + R * c, cy + R * s, 0).color(0f, 0f, 0f, edgeA).endVertex();
        }
        EoRenderMesh.draw();
    }

    private static void drawEoReticle(GuiGraphics g, int cx, int cy,
                                      boolean locked, boolean lase, double range, float mag) {
        int col = lase ? HmdSymbology.MISSILE : HmdSymbology.PHOS;
        int dim = HmdSymbology.withAlpha(col, 0.55f);
        int arm = Math.min(cx, cy) - 28;
        arm = Mth.clamp(arm, 48, 90);
        int gap = 9;

        HmdSymbology.dashedLine(g, cx - arm, cy, cx - gap, cy, dim);
        HmdSymbology.dashedLine(g, cx + gap, cy, cx + arm, cy, dim);
        HmdSymbology.dashedLine(g, cx, cy - arm, cx, cy - gap, dim);
        HmdSymbology.dashedLine(g, cx, cy + gap, cx, cy + arm, dim);
        HmdSymbology.drawDashedBox(g, cx, cy, 7, col);
        g.fill(cx, cy, cx + 1, cy + 1, col);

        int br = 26 + (int) Mth.clamp(mag, 0f, 6f);
        // 已有目标绿框时不再叠一层屏幕中心大门，避免远距看起来像错位锁框
        if (!locked && LaserPodTrackClient.tracks().isEmpty()) {
            HmdSymbology.drawBox(g, cx, cy, br, HmdSymbology.withAlpha(col, 0.75f), true);
        }

        if (lase) {
            float pulse = 0.55f + 0.45f * (float) Math.sin(System.currentTimeMillis() / 180.0);
            int pr = 2 + (int) (pulse * 2);
            g.fill(cx - pr, cy - pr, cx + pr + 1, cy + pr + 1,
                    HmdSymbology.withAlpha(HmdSymbology.MISSILE, 0.4f + pulse * 0.5f));
        }

        if (range > 0.5) {
            HmdSymbology.textCentered(g, mc.font, String.format("%.0f 米", range),
                    cx, cy + br + 8, HmdSymbology.withAlpha(col, 0.92f));
            if (range < LaserTargetingPodBlockEntity.MAX_LASE_RANGE + 1) {
                double spd = EoWeapons.tofSpeedSelected(
                        LaserPodClientController.getRackSlots(), LaserPodClientController.getSelectedRack());
                double tof = range / Math.max(1.0, spd);
                HmdSymbology.textCentered(g, mc.font, String.format("TOF %.1fs", tof),
                        cx, cy + br + 18, HmdSymbology.withAlpha(col, 0.65f));
            }
        }
    }

    private static void drawCompass(GuiGraphics g, int cx, int y, float yawMc) {
        float hdg = Mth.wrapDegrees(yawMc + 180f);
        if (hdg < 0f) hdg += 360f;
        int halfW = 108;
        float pxPerDeg = halfW / 40f;
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.85f);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.45f);
        HmdSymbology.hLine(g, cx - halfW, cx + halfW, y + 10, dim);
        int start = (Math.round(hdg / 5f) * 5) - 40;
        for (int deg = start; deg <= start + 80; deg += 5) {
            float rel = wrapDelta(deg - hdg);
            int x = cx + Math.round(rel * pxPerDeg);
            if (x < cx - halfW || x > cx + halfW) continue;
            int wrap = Math.floorMod(deg, 360);
            boolean major = wrap % 10 == 0;
            HmdSymbology.vLine(g, x, y + (major ? 4 : 7), y + 10, major ? col : dim);
            if (wrap % 15 == 0) {
                String lab = cardinal(wrap);
                HmdSymbology.textCentered(g, mc.font, lab, x, y - 2, col);
            }
        }
        HmdSymbology.vLine(g, cx, y + 11, y + 16, col);
        HmdSymbology.textCentered(g, mc.font, String.format("%03.0f", hdg), cx, y + 17,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.7f));
    }

    private static String cardinal(int wrap) {
        return switch (wrap) {
            case 0 -> "N";
            case 90 -> "E";
            case 180 -> "S";
            case 270 -> "W";
            default -> String.valueOf(wrap);
        };
    }

    private static float wrapDelta(float d) {
        while (d > 180f) d -= 360f;
        while (d < -180f) d += 360f;
        return d;
    }

    private static void drawStatus(GuiGraphics g, int x, int y,
                                   boolean locked, boolean lase, boolean stab, boolean flir,
                                   double range, float mag, String mode) {
        int col = "LASE".equals(mode) ? HmdSymbology.MISSILE
                : ("TRACK".equals(mode) ? HmdSymbology.PHOS : HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.55f));
        var optical = com.yourname.radaraddon.client.eo.EoClientSession.state();
        if (com.yourname.radaraddon.client.eo.EoClientSession.ready() || LaserPodClientController.wingmanEntityId == 0) {
            String track = optical == null ? "连接中" : switch (optical.trackState) {
                case "TRACKING" -> "跟踪"; case "ACQUIRING" -> "捕获中";
                case "MEMORY" -> "遮挡记忆"; case "LOST" -> "失锁"; default -> "搜索";
            };
            HmdSymbology.text(g, mc.font, "吊舱：" + track + "  激光：" + (lase ? "照射" : "关闭"), x, y, col);
            HmdSymbology.text(g, mc.font, String.format(java.util.Locale.ROOT, "%s  ×%.1f  %.0fm  %s", flir ? "热成像" : "可见光", mag, range, stab ? "稳定" : "随动"), x, y + 12, col);
            if (optical != null) HmdSymbology.text(g, mc.font, optical.reason, x, y + 24, HmdSymbology.AMBER);
            if (LaserPodClientController.isMechanicallyLimited())
                HmdSymbology.text(g, mc.font, "云台转动中 · 120°/秒", x, y + 36, HmdSymbology.AMBER);
            return;
        }
        lamp(g, x, y, col, mode);
        lamp(g, x + 46, y, locked ? HmdSymbology.PHOS : HmdSymbology.DIM, locked ? "LOCK" : "IDLE");
        lamp(g, x + 90, y, lase ? HmdSymbology.MISSILE : HmdSymbology.DIM, lase ? "LASE" : "OFF");
        lamp(g, x + 128, y, stab ? HmdSymbology.PHOS : HmdSymbology.DIM, stab ? "STAB" : "BODY");
        lamp(g, x + 168, y, flir ? HmdSymbology.AMBER : HmdSymbology.DIM, flir ? "FLIR" : "CCD");
        HmdSymbology.text(g, mc.font, String.format("x%.1f", mag), x, y + 12,
                HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.8f));
        if (range > 0.5) {
            HmdSymbology.text(g, mc.font, String.format("%.0fm", range), x + 42, y + 12,
                    HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.55f));
        }
        int n = 0;
        for (LaserPodTrackClient.Track t : LaserPodTrackClient.tracks()) {
            if (t.locked) n++;
        }
        if (n > 0) {
            HmdSymbology.text(g, mc.font, "TRK " + n, x + 92, y + 12, HmdSymbology.PHOS);
        }
        if (LaserPodClientController.wingmanEntityId != 0) {
            var p = LaserPodClientController.clientProfile;
            HmdSymbology.text(g, mc.font, p.labelZh, x, y + 24, HmdSymbology.AMBER);
        }
    }

    private static void lamp(GuiGraphics g, int x, int y, int color, String label) {
        g.fill(x, y, x + 5, y + 5, color);
        HmdSymbology.text(g, mc.font, label, x + 8, y - 1, HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.9f));
    }

    private static void drawRwr(GuiGraphics g, int cx, int cy) {
        int r = 34;
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.8f);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.4f);
        HmdSymbology.drawCircle(g, cx, cy, r, col, 8);
        HmdSymbology.hLine(g, cx - 5, cx + 5, cy, dim);
        HmdSymbology.vLine(g, cx, cy - 5, cy + 5, dim);
        for (int i = 0; i < 12; i++) {
            double a = Math.toRadians(i * 30);
            int x0 = cx + (int) ((r - 1) * Math.sin(a));
            int y0 = cy - (int) ((r - 1) * Math.cos(a));
            int x1 = cx + (int) ((r - 5) * Math.sin(a));
            int y1 = cy - (int) ((r - 5) * Math.cos(a));
            HmdSymbology.line(g, x0, y0, x1, y1, dim);
        }
            HmdSymbology.textCentered(g, mc.font, "RWR", cx, cy - r - 10, dim);
        SeekerLampSnap focus = SeekerLampClient.focus(0);
        lamp(g, cx + r + 10, cy - r - 8, focus.dl() ? HmdSymbology.PHOS : dim, "DL");
        if (focus.stt()) {
            lamp(g, cx + r + 10, cy - r + 4, HmdSymbology.AMBER, "STT");
        }
        if (focus.pb()) {
            lamp(g, cx + r + 10, cy - r + 16, HmdSymbology.MISSILE, "PB");
        }
        if (focus.gSat()) {
            lamp(g, cx + r + 10, cy - r + 28, HmdSymbology.AMBER, "G");
        }

        SensorFeedCache.AirborneFeed feed = LaserPodTrackClient.airborneFeedNearPod();
        if (feed != null) {
            if (feed.illuminated && feed.threatDirection >= 0) {
                float rel = sectorToRel(feed.threatDirection);
                plotRwr(g, cx, cy, r - 12, rel, "AI", HmdSymbology.AMBER);
            } else if (feed.threatDirection >= 0) {
                float rel = sectorToRel(feed.threatDirection);
                plotRwr(g, cx, cy, r - 12, rel, "SRCH", col);
            }
            if (feed.missileThreatActive && feed.missileThreatDir >= 0) {
                float rel = sectorToRel(feed.missileThreatDir);
                boolean blink = ((System.currentTimeMillis() / 90) % 2) == 0;
                plotRwr(g, cx, cy, r - 8, rel, "MSL",
                        HmdSymbology.withAlpha(HmdSymbology.MISSILE, blink ? 1f : 0.35f));
            }
        }
        int n = 0;
        for (LaserPodTrackClient.Emitter e : LaserPodTrackClient.emitters()) {
            if (n++ >= 6) break;
            plotRwr(g, cx, cy, r - 14, e.relDeg, e.label, col);
        }
    }

    private static float sectorToRel(int sector8) {
        float world = sector8 * 45f;
        float own = LaserPodTrackClient.ownHeadingMc();
        return Mth.wrapDegrees(world - own);
    }

    private static void plotRwr(GuiGraphics g, int cx, int cy, int rr, float relDeg, String lab, int col) {
        double a = Math.toRadians(relDeg);
        int x = cx + (int) (rr * Math.sin(a));
        int y = cy - (int) (rr * Math.cos(a));
        HmdSymbology.drawDiamond(g, x, y, 3, col);
        HmdSymbology.textCentered(g, mc.font, lab, x, y + 5, col);
    }

    private static void drawEsm(GuiGraphics g, int x, int y) {
        int gw = 108;
        int gh = 78;
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.85f);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.4f);
        HmdSymbology.corners(g, x, y, gw, gh, 8, col);
        HmdSymbology.textCentered(g, mc.font, "SRC ESM", x + gw / 2, y - 10, col);
        for (int i = 0; i <= 4; i++) {
            int lx = x + Math.round(i * (gw - 1) / 4f);
            HmdSymbology.vLine(g, lx, y, y + gh - 1, dim);
        }
        for (int i = 1; i <= 2; i++) {
            int ly = y + Math.round(i * (gh - 1) / 3f);
            HmdSymbology.hLine(g, x, x + gw - 1, ly, dim);
        }
        String[] az = {"-30", "-15", "0", "15", "30"};
        for (int i = 0; i < az.length; i++) {
            int lx = x + Math.round(i * (gw - 1) / 4f);
            HmdSymbology.textCentered(g, mc.font, az[i], lx, y - 1, dim);
        }
        String[] bands = {"短", "中", "远"};
        for (int i = 0; i < 3; i++) {
            int ly = y + 8 + i * (gh / 3);
            HmdSymbology.text(g, mc.font, bands[i], x + gw + 3, ly, dim);
        }
        if (!LaserPodTrackClient.hasOwnEsm() && LaserPodTrackClient.emitters().isEmpty()) {
            HmdSymbology.textCentered(g, mc.font, "NO ESM", x + gw / 2, y + gh / 2 - 4, dim);
            return;
        }
        for (LaserPodTrackClient.Emitter e : LaserPodTrackClient.emitters()) {
            if (Math.abs(e.relDeg) > 34f) continue;
            float nx = Mth.clamp(e.relDeg / 30f, -1f, 1f);
            float ny = (float) Mth.clamp(e.dist / 8000.0, 0.0, 1.0);
            int px = x + gw / 2 + Math.round(nx * (gw / 2f - 6));
            int py = y + 6 + Math.round(ny * (gh - 14));
            HmdSymbology.corners(g, px - 10, py - 6, 20, 12, 3, col);
            HmdSymbology.textCentered(g, mc.font, e.label, px, py - 4, col);
        }
    }

    /** 万向节视场位置：内十字 = 当前瞄准在吊舱总 FOR 里的位置。 */
    private static void drawForBox(GuiGraphics g, int cx, int by) {
        int bw = 92;
        int bh = 52;
        int x = cx - bw / 2;
        int y = by - bh / 2;
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.85f);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.4f);
        HmdSymbology.corners(g, x, y, bw, bh, 10, col);
        HmdSymbology.hLine(g, cx - 4, cx + 4, y + bh / 2, dim);
        HmdSymbology.vLine(g, cx, y + bh / 2 - 4, y + bh / 2 + 4, dim);

        float yaw = LaserPodClientController.getYawOffset();
        float pitch = LaserPodClientController.getPitchOffset();
        boolean rack = LaserPodClientController.isRackView();
        float nx = Mth.clamp(yaw / (rack ? 60f : LaserTargetingPodBlockEntity.MAX_YAW), -1f, 1f);
        float p0 = rack ? -60f : LaserTargetingPodBlockEntity.MIN_PITCH;
        float p1 = rack ? 60f : LaserTargetingPodBlockEntity.MAX_PITCH;
        float ny = Mth.clamp((pitch - p0) / (p1 - p0), 0f, 1f);
        int px = cx + Math.round(nx * (bw / 2f - 6));
        int py = y + 6 + Math.round(ny * (bh - 12));
        HmdSymbology.hLine(g, px - 5, px + 5, py, col);
        HmdSymbology.vLine(g, px, py - 5, py + 5, col);
        g.fill(px, py, px + 1, py + 1, col);
    }

    private static void drawRackList(GuiGraphics g, int x, int y) {
        List<LaserPodRackEntry> slots = LaserPodClientController.getRackSlots();
        int sel = LaserPodClientController.getSelectedRack();
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.9f);
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.45f);
        HmdSymbology.text(g, mc.font, "STORES", x, y, dim);
        if (LaserPodClientController.wingmanEntityId != 0) {
            HmdSymbology.text(g, mc.font, "C循环  " + LaserPodClientController.clientProfile.labelZh, x, y + 10, dim);
            if (LaserPodClientController.clientProfile.weaponsAllowed()) {
                if (LaserPodClientController.clientProfile == com.yourname.radaraddon.wingman.WingmanPodProfile.LOYAL) {
                    HmdSymbology.text(g, mc.font, "H跟随舰  G解锁  J回站  K盘旋  U返航", x, y + 20, dim);
                } else {
                    HmdSymbology.text(g, mc.font, "F锁定  G解锁  1-6挂架  L照射  U返航", x, y + 20, dim);
                }
            } else {
                HmdSymbology.text(g, mc.font, "滚轮变焦  Shift高度  F前往  J跟随站  K盘旋  U返航", x, y + 20, dim);
            }
            if (com.yourname.radaraddon.client.WingmanHudClient.fireAsk) {
                HmdSymbology.text(g, mc.font, "Y确认开火 B拒绝", x, y + 30, HmdSymbology.MISSILE);
                y += 11;
            }
            y += 22;
        }
        if (slots == null || slots.isEmpty()) {
            HmdSymbology.text(g, mc.font, "  —  无挂架", x, y + 11, HmdSymbology.MISSILE);
            return;
        }
        final int window = 8;
        int start = Math.max(0, sel - window / 2);
        int end = Math.min(slots.size(), start + window);
        start = Math.max(0, end - window);
        int row = y + 12;
        for (int i = start; i < end; i++) {
            LaserPodRackEntry e = slots.get(i);
            boolean selected = i == sel;
            String mark = selected ? ">" : " ";
            String cat;
            String name;
            String cnt;
            int c;
            if (!e.loaded()) {
                cat = "----";
                name = "—";
                cnt = "-";
                c = dim;
            } else {
                cat = catOf(e.kind());
                name = LaserPodRackScan.zhName(e.kind(), e.count());
                if (name.length() > 8) name = name.substring(0, 8);
                cnt = String.valueOf(Math.max(1, e.count()));
                c = selected ? col : HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.7f);
            }
            String line = String.format("%s %s  %s  %s", mark, cat, cnt, name);
            HmdSymbology.text(g, mc.font, line, x, row, c);
            row += 11;
        }
        if (end < slots.size()) {
            HmdSymbology.text(g, mc.font, "  … " + slots.size(), x, row, dim);
        }
    }

    private static String catOf(byte kind) {
        var a = com.yourname.radaraddon.guidance.SeekerArchetype.ofRack(kind);
        if (a != com.yourname.radaraddon.guidance.SeekerArchetype.OTHER && !a.label.isEmpty()) {
            return a.label;
        }
        return switch (kind) {
            case 0, 1, 3 -> "激光";
            case 4 -> "复合";
            case 13, 14, 16, 17, 20 -> "空对空";
            case 15 -> "反辐射";
            case 10, 11 -> "垂发";
            case 12, 21 -> "防空";
            case 5, 28 -> "巡航";
            case 6, 22, 23, 24, 25, 26, 27, 30, 36, 37, 38 -> "航弹";
            default -> "空对地";
        };
    }

    private static void drawFireLamp(GuiGraphics g, int cx, int cy) {
        if (com.yourname.radaraddon.client.eo.EoClientSession.ready() || LaserPodClientController.wingmanEntityId == 0) {
            var optical = com.yourname.radaraddon.client.eo.EoClientSession.state();
            String state = optical == null ? "连接中" : optical.weaponState;
            HmdSymbology.textCentered(g, mc.font, "武器：" + state, cx, cy - 58, HmdSymbology.PHOS);
            return;
        }
        String fb = LaserPodClientController.getFeedback();
        String lamp;
        int color;
        if (fb != null && !fb.isEmpty()) {
            String plain = fb.replaceAll("§.", "");
            if (plain.contains("发射") || plain.contains("FIRE") || plain.contains("已发送")) {
                lamp = "FIRE";
                color = HmdSymbology.AMBER;
            } else if (plain.contains("空") || plain.contains("无") || plain.contains("失败") || plain.contains("NO")) {
                lamp = "NO WPN";
                color = HmdSymbology.MISSILE;
            } else {
                lamp = plain.length() > 14 ? plain.substring(0, 14) : plain;
                color = HmdSymbology.PHOS;
            }
        } else {
            List<LaserPodRackEntry> slots = LaserPodClientController.getRackSlots();
            int sel = LaserPodClientController.getSelectedRack();
            boolean ready = slots != null && sel >= 0 && sel < slots.size() && slots.get(sel).loaded();
            boolean canFire = ready && EoWeapons.canFireSelected(slots, sel,
                    LaserPodClientController.isLasing(), LaserPodClientController.getLockedShipId());
            lamp = canFire ? "RDY" : "STBY";
            color = canFire ? HmdSymbology.PHOS : HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.45f);
        }
        HmdSymbology.textCentered(g, mc.font, lamp, cx, cy - 58, color);
    }

    private static void drawInflight(GuiGraphics g, int x, int y) {
        MitlFlightRoster.prune();
        int n = MitlFlightRoster.size();
        int dim = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.45f);
        int col = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.9f);
        HmdSymbology.text(g, mc.font, "INFLT", x, y, dim);
        if (n <= 0) {
            HmdSymbology.text(g, mc.font, "  —  无在途弹", x, y + 11, dim);
            return;
        }
        int sel = MitlFlightRoster.selectedIndex();
        var all = MitlFlightRoster.snapshot();
        int window = 8;
        int start = Math.max(0, sel - window / 2);
        int end = Math.min(all.size(), start + window);
        start = Math.max(0, end - window);
        int row = y + 12;
        for (int i = start; i < end; i++) {
            MitlFlightSlot s = all.get(i);
            boolean on = i == sel;
            String line = String.format("%s %d  %s", on ? ">" : " ", i + 1, s.label);
            if (line.length() > 18) line = line.substring(0, 18);
            HmdSymbology.text(g, mc.font, line, x, row, on ? col : dim);
            row += 11;
        }
        if (end < all.size()) {
            HmdSymbology.text(g, mc.font, "  … " + n, x, row, dim);
            row += 11;
        }
        HmdSymbology.text(g, mc.font, "V 进弹头  [ ] 切换", x, row + 2, dim);
    }

    private static void drawHint(GuiGraphics g, int w, int h) {
        int color = HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.38f);
        if (LaserPodClientController.wingmanEntityId != 0) {
            HmdSymbology.text(g, mc.font, wingmanHint(), 8, h - 12, color);
            return;
        }
        String first = keyHint(com.yourname.radaraddon.client.eo.EoKeys.TRACK, "跟踪") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.UNTRACK, "解除") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.LASER, "照射") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.CHANNEL, "通道") + "  滚轮变焦  Shift滚轮挂架";
        String second = keyHint(com.yourname.radaraddon.client.eo.EoKeys.PREVIOUS, "上枚") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.NEXT, "下枚") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.SEEKER, "弹头") + "  "
                + keyHint(com.yourname.radaraddon.client.eo.EoKeys.PANEL, "面板") + "  "
                + keyHint(KeyBindings.HUD_EO, "退出");
        HmdSymbology.text(g, mc.font, first, 8, h - 24, color);
        HmdSymbology.text(g, mc.font, second, 8, h - 12, color);
    }

    private static String keyHint(net.minecraft.client.KeyMapping mapping, String label) {
        return mapping.getTranslatedKeyMessage().getString() + label;
    }

    private static String wingmanHint() {
        return switch (LaserPodClientController.clientProfile) {
            case CRUISE -> "C模式  滚轮变焦  F跟踪  M前往  L照射  P面板  J/K/U  T退出";
            case STRIKE -> "C模式  滚轮变焦  Shift滚轮挂架  F跟踪  P面板  T退出";
            case LOYAL -> "C模式  H跟随船  F跟踪  滚轮变焦  Shift滚轮挂架  P面板  T退出";
        };
    }

    private static void drawLoyalTd(GuiGraphics g, int w, int h) {
        if (mc.level == null) return;
        long primary = LaserPodTrackClient.primaryId();
        if (primary == 0L) primary = LaserPodClientController.getLockedShipId();
        int n = 0;
        for (Object ship : com.yourname.radaraddon.vs2.VS2ReflectionHelper.getAllShips(mc.level)) {
            if (++n > 24) break;
            long id = com.yourname.radaraddon.vs2.VS2ReflectionHelper.getShipId(ship);
            if (id == 0L || id == LaserPodTrackClient.ownShipId()) continue;
            int[] rect = LaserPodTrackClient.projectShip(id);
            if (rect == null) continue;
            int cx = (rect[0] + rect[2]) / 2;
            int cy = (rect[1] + rect[3]) / 2;
            int half = Math.max(8, Math.min(18, (rect[2] - rect[0]) / 2));
            boolean locked = id == primary;
            int col = locked ? HmdSymbology.PHOS : HmdSymbology.withAlpha(HmdSymbology.PHOS, 0.55f);
            HmdSymbology.drawTdBox(g, cx, cy, half, col, locked, false);
        }
    }
}
