package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.aps.EcsRadarMemory;
import com.yourname.radaraddon.block.entity.MissileWarningTrack;
import com.yourname.radaraddon.ecs2.EcsFlash;
import com.yourname.radaraddon.ecs2.EcsFrameInterceptor;
import com.yourname.radaraddon.ecs2.EcsFrameTrack;
import com.yourname.radaraddon.ecs2.EcsLogCode;
import com.yourname.radaraddon.ecs2.EcsShooterKind;
import com.yourname.radaraddon.ecs2.EcsShooterState;
import com.yourname.radaraddon.ecs2.EcsThreatClass;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * ECS-2 plan position indicator: own ship centred, north up. Layers: scope grid, the three defence zones,
 * the bound antenna sweep with afterglow, own weapons (CIWS pointing wedges and tracer while firing),
 * measured tracks with velocity vector / CPA line / TTI label coloured by threat value, own interceptors with
 * their flight line and predicted intercept point, and hit / lost / miss flashes.
 */
public final class EcsPpi {
    private EcsPpi() {}

    public static void draw(GuiGraphics g, Font font, boolean opaque, EcsPpiView v) {
        draw(g, font, v, opaque);
    }

    /** @param opaque false when a terrain underlay is already painted */
    public static void draw(GuiGraphics g, Font font, EcsPpiView v, boolean opaque) {
        int cx = v.cx(), cy = v.cy(), r = v.radius();
        if (opaque) g.fill(v.x(), v.y(), v.x() + v.size(), v.y() + v.size(), EcsUi.SCOPE);
        grid(g, font, v, cx, cy, r);
        zones(g, font, v);
        if (v.zonesOnly()) { own(g, font, v); return; }
        sweep(g, v);
        shooters(g, v);
        tracks(g, font, v);
        interceptors(g, v);
        flashes(g, font, v);
        own(g, font, v);
        EcsUi.text(g, font, "量程 " + EcsUi.range(v.range()), v.x() + 3, v.y() + v.size() - 10, 80, EcsUi.MUTED);
    }

    private static void grid(GuiGraphics g, Font font, EcsPpiView v, int cx, int cy, int r) {
        EcsUi.frame(g, v.x(), v.y(), v.size(), v.size(), EcsUi.PHOS_DIM);
        for (int pct : new int[]{25, 50, 75, 100}) {
            int rr = Math.max(2, r * pct / 100);
            EcsUi.circle(g, cx, cy, rr, pct == 100 ? 0x6630A050 : 0x3330A050);
            if (v.size() >= 150 && pct < 100) EcsUi.text(g, font, EcsUi.range(v.range() * pct / 100.0), cx + 3, cy - rr - 9, 40, 0xFF2F5A3C);
        }
        g.fill(cx, cy - r + 2, cx + 1, cy + r - 2, 0x2230A050);
        g.fill(cx - r + 2, cy, cx + r - 2, cy + 1, 0x2230A050);
        for (int deg = 0; deg < 360; deg += 10) {
            boolean major = deg % 30 == 0;
            double a = Math.toRadians(deg - 90);
            int x0 = cx + (int) (Math.cos(a) * (r - 1)), y0 = cy + (int) (Math.sin(a) * (r - 1));
            int x1 = cx + (int) (Math.cos(a) * (r - (major ? 6 : 3))), y1 = cy + (int) (Math.sin(a) * (r - (major ? 6 : 3)));
            EcsUi.line(g, x0, y0, x1, y1, major ? 0xAA3CFF6A : 0x4430A050);
        }
        if (v.size() >= 120) {
            String[] card = {"N", "E", "S", "W"};
            for (int i = 0; i < 4; i++) {
                double a = Math.toRadians(i * 90 - 90);
                g.drawString(font, card[i], cx + (int) (Math.cos(a) * (r - 13)) - 2, cy + (int) (Math.sin(a) * (r - 13)) - 4,
                        i == 0 ? EcsUi.PHOS : EcsUi.MUTED, false);
            }
        }
    }

    private static void zones(GuiGraphics g, Font font, EcsPpiView v) {
        var d = v.doctrine();
        if (d == null) return;
        int cx = v.rx(0), cy = v.ry(0);
        zone(g, font, v, cx, cy, d.outerR, EcsUi.FRIEND, "SAM", 6, 3, 40);
        zone(g, font, v, cx, cy, d.midR, EcsUi.CYAN, "VLS", 0, 0, 20);
        zone(g, font, v, cx, cy, d.innerR, EcsUi.WARN, "CIWS", 0, 0, 0);
        if (d.protectR > 0) EcsUi.dashedCircle(g, cx, cy, (int) Math.round(d.protectR * v.scale()), 0x66FFFFFF, 2, 4);
    }

    private static void zone(GuiGraphics g, Font font, EcsPpiView v, int cx, int cy, int meters, int color, String label,
                             int on, int off, int labelDeg) {
        int rr = (int) Math.round(meters * v.scale());
        if (rr <= 1) return;
        if (rr > v.radius() * 3) {
            EcsUi.text(g, font, label + " " + EcsUi.range(meters) + " >", v.x() + v.size() - 64, v.y() + 3 + (labelDeg / 20) * 10, 62, EcsUi.alpha(color, 0xCC));
            return;
        }
        if (on > 0) EcsUi.dashedCircle(g, cx, cy, rr, EcsUi.alpha(color, 0xAA), on, off);
        else {
            EcsUi.circle(g, cx, cy, rr, EcsUi.alpha(color, 0xC0));
            if (rr > 6) EcsUi.circle(g, cx, cy, rr - 1, EcsUi.alpha(color, 0x40));
        }
        double a = Math.toRadians(-45 - labelDeg);
        int lx = cx + (int) (Math.cos(a) * rr) + 2, ly = cy + (int) (Math.sin(a) * rr) - 9;
        if (lx > v.x() && lx < v.x() + v.size() - 20 && ly > v.y() && ly < v.y() + v.size() - 8)
            g.drawString(font, label + " " + EcsUi.range(meters), lx, ly, EcsUi.alpha(color, 0xE0), false);
    }

    private static void sweep(GuiGraphics g, EcsPpiView v) {
        if (!v.radarUp() || v.antenna() == null) return;
        int ax = v.sx(v.antenna().x), ay = v.sy(v.antenna().z);
        int len = (int) Math.min(v.radius() * 1.5, v.effRange() * v.scale());
        if (len < 3) return;
        // Heading is the scan context angle in screen terms (0 = +X, 90 = +Z), as the ECS-1 map drew it.
        for (int i = 9; i >= 0; i--) {
            double a = Math.toRadians(v.heading() - i * 2.5);
            int col = i == 0 ? 0xCC3CFF6A : EcsUi.alpha(EcsUi.PHOS, 0x50 - i * 5);
            EcsUi.line(g, ax, ay, ax + (int) (Math.cos(a) * len), ay + (int) (Math.sin(a) * len), col);
        }
    }

    private static void shooters(GuiGraphics g, EcsPpiView v) {
        for (EcsShooterState s : v.shooters()) {
            int x = v.rx(s.x()), y = v.ry(s.z());
            int c = s.enabled() ? EcsUi.kindColor(s.kind()) : 0xFF3A5444;
            if (s.kind() == EcsShooterKind.CIWS || s.kind() == EcsShooterKind.RCWS) {
                int len = (int) Math.max(8, Math.min(v.radius(), (s.kind() == EcsShooterKind.CIWS ? v.doctrine().innerR : s.maxRange()) * v.scale()));
                for (int side = -1; side <= 1; side += 2) {
                    // Minecraft yaw: look = (-sin, cos) in (x, z), i.e. screen angle yaw + 90.
                    double a = Math.toRadians(s.yawDeg() + 90 + side * 6);
                    EcsUi.line(g, x, y, x + (int) (Math.cos(a) * len), y + (int) (Math.sin(a) * len), EcsUi.alpha(c, 0x55));
                }
                if (s.firing()) {
                    double a = Math.toRadians(s.yawDeg() + 90);
                    int phase = (int) (v.anim() * 40) % 6;
                    EcsUi.dashed(g, x, y, x + (int) (Math.cos(a) * len), y + (int) (Math.sin(a) * len), EcsUi.alpha(0xFFFFE08A, 0xE0), 2, 2 + phase % 3);
                }
            }
            g.fill(x - 1, y - 1, x + 2, y + 2, c);
        }
    }

    private static void tracks(GuiGraphics g, Font font, EcsPpiView v) {
        long blink = (long) (v.anim() * 4);
        for (MissileWarningTrack t : v.tracks()) {
            if (t.ageTicks() > EcsRadarMemory.DISPLAY_AGE) continue;
            int x = v.sx(t.pos().x), y = v.sy(t.pos().z);
            if (x < v.x() - 30 || x > v.x() + v.size() + 30 || y < v.y() - 30 || y > v.y() + v.size() + 30) continue;
            EcsFrameTrack n = v.notes().get(t.id());
            EcsThreatClass cls = n == null ? EcsThreatClass.fromTag(t.type()) : EcsThreatClass.fromCode(n.cls());
            boolean stale = t.ageTicks() > EcsRadarMemory.FIRE_AGE;
            int value = n == null ? cls.baseValue : n.value();
            int col = stale ? EcsUi.MUTED : EcsUi.threatColor(value);
            // Velocity vector: 4 s ahead. CPA: dashed to the closest point, x marks it.
            int vx = v.sx(t.pos().x + t.vel().x * 80), vy = v.sy(t.pos().z + t.vel().z * 80);
            EcsUi.line(g, x, y, vx, vy, EcsUi.alpha(col, 0x90));
            if (!stale && t.closing() && t.ttiSec() >= 0 && t.ttiSec() < 60) {
                double cxw = t.pos().x + t.vel().x * 20 * t.ttiSec(), czw = t.pos().z + t.vel().z * 20 * t.ttiSec();
                int px = v.sx(cxw), py = v.sy(czw);
                EcsUi.dashed(g, x, y, px, py, EcsUi.alpha(col, 0x70), 2, 3);
                g.fill(px - 2, py, px + 3, py + 1, col);
                g.fill(px, py - 2, px + 1, py + 3, col);
            }
            boolean terminal = !stale && t.closing() && t.ttiSec() >= 0 && t.ttiSec() < 8;
            if (terminal && blink % 2 == 0) EcsUi.circle(g, x, y, 6, EcsUi.WARN);
            EcsUi.symbol(g, cls, x, y, col);
            if (t.id().equals(v.selected())) EcsUi.brackets(g, x, y, 7, EcsUi.CYAN);
            if (v.size() >= 180 || t.id().equals(v.selected()) || terminal) {
                String label = cls.tag + (t.ttiSec() >= 0 && t.closing() ? " " + EcsUi.seconds(t.ttiSec()) : "") + (stale ? " 余迹" : "");
                EcsUi.text(g, font, label, x + 6, y - 9, 70, col);
                if (n != null && n.liveMask() != 0) {
                    int cx = x + 6;
                    for (EcsShooterKind k : EcsShooterKind.values()) if ((n.liveMask() & k.bit()) != 0) cx += EcsUi.chip(g, font, cx, y + 1, k, true);
                }
            }
        }
    }

    private static void interceptors(GuiGraphics g, EcsPpiView v) {
        for (EcsFrameInterceptor i : v.interceptors()) {
            int x = v.rx(i.x()), y = v.ry(i.z());
            int tx = v.rx(i.x() - i.vx() * 20), ty = v.ry(i.z() - i.vz() * 20);
            int c = EcsUi.kindColor(EcsShooterKind.fromCode(i.kind()));
            EcsUi.line(g, tx, ty, x, y, EcsUi.alpha(c, 0x80));
            g.fill(x - 1, y - 1, x + 2, y + 2, c);
            if (i.pip()) {
                int px = v.rx(i.px()), py = v.ry(i.pz());
                EcsUi.dashed(g, x, y, px, py, EcsUi.alpha(c, 0x90), 1, 2);
                int pr = 3 + (int) (v.anim() * 6) % 3;
                EcsUi.circle(g, px, py, pr, c);
            }
        }
    }

    private static void flashes(GuiGraphics g, Font font, EcsPpiView v) {
        for (EcsFlash f : v.flashes()) {
            int x = v.rx(f.dx()), y = v.ry(f.dz());
            int c = f.code() == EcsLogCode.HIT ? EcsUi.PHOS : f.code() == EcsLogCode.LOST ? EcsUi.AMBER : EcsUi.MUTED;
            int grow = (int) (v.anim() * 20) % 12;
            EcsUi.circle(g, x, y, 4 + grow, EcsUi.alpha(c, 0xF0 - grow * 16));
            EcsUi.circle(g, x, y, 2 + grow / 2, c);
            String tag = f.code() == EcsLogCode.HIT ? "命中" : f.code() == EcsLogCode.LOST ? "丢失待核" : "未中";
            g.drawString(font, tag, x + 6, y + 3, c, false);
        }
    }

    private static void own(GuiGraphics g, Font font, EcsPpiView v) {
        int x = v.rx(0), y = v.ry(0);
        EcsUi.frame(g, x - 3, y - 3, 7, 7, EcsUi.PHOS);
        g.fill(x, y, x + 1, y + 1, EcsUi.PHOS);
        if (v.size() >= 120) g.drawString(font, "本舰", x + 6, y + 4, EcsUi.PHOS_DIM, false);
    }

    /** Nearest measured track to a click, within 8 px. */
    public static java.util.UUID pick(EcsPpiView v, double mx, double my) {
        java.util.UUID hit = null;
        double best = 64;
        for (MissileWarningTrack t : v.tracks()) {
            if (t.ageTicks() > EcsRadarMemory.DISPLAY_AGE) continue;
            double dx = v.sx(t.pos().x) - mx, dy = v.sy(t.pos().z) - my, d = dx * dx + dy * dy;
            if (d < best) { best = d; hit = t.id(); }
        }
        return hit;
    }
}
