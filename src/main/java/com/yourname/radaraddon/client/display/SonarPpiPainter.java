package com.yourname.radaraddon.client.display;

import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.block.entity.SonarContact;
import com.yourname.radaraddon.client.sonar.SonarPpiHulls;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 共享声纳 PPI 绘制器：墙屏 SensorDisplay 使用（GUI 已恢复原生 GuiGraphics 绘制）。
 */
public final class SonarPpiPainter {

    private static final int C_BG0 = 0xFF020C0A;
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
    private static final int C_SHADOW = 0xFF041410;

    public static final class AnimState {
        public float[] phosphor = new float[SonarBlockEntity.TERRAIN_RAYS];
        /** 余晖用的世界 XZ（船移动后仍按当前原点重投影） */
        public float[] ghostWx = new float[SonarBlockEntity.TERRAIN_RAYS];
        public float[] ghostWz = new float[SonarBlockEntity.TERRAIN_RAYS];
        public float animPhase;
        public float sweepAngle;
        public long lastMs;

        void ensurePhosphorSize() {
            int n = SonarBlockEntity.TERRAIN_RAYS;
            if (phosphor == null || phosphor.length != n) phosphor = new float[n];
            if (ghostWx == null || ghostWx.length != n) {
                ghostWx = new float[n];
                ghostWz = new float[n];
                java.util.Arrays.fill(ghostWx, Float.NaN);
                java.util.Arrays.fill(ghostWz, Float.NaN);
            }
        }
    }

    private static final Map<BlockPos, AnimState> ANIM = new ConcurrentHashMap<>();

    private SonarPpiPainter() {}

    /** 断线/退档：BlockPos 键在新存档无意义，全部丢弃。 */
    public static void clearAll() {
        ANIM.clear();
    }

    public static AnimState anim(BlockPos source) {
        return ANIM.computeIfAbsent(source.immutable(), k -> new AnimState());
    }

    /** Paint full PPI into canvas (size typically 512). sourceKey may be null → OFFLINE standby. */
    public static void paint(PixelCanvas c, SensorFeedCache.SonarFeed f, BlockPos sourceKey) {
        PpiText.begin(c);
        int size = c.size;
        int pad = Math.max(3, size / 48);
        int sx = pad;
        int sy = pad;
        int scope = size - pad * 2;
        int cx = sx + scope / 2;
        int cy = sy + scope / 2;
        int r = scope / 2 - 3;
        int hudH = PpiText.lineHeight() + 6;

        boolean active = f != null && f.mode == SonarBlockEntity.Mode.ACTIVE;
        int water = active ? 0xFF0C3228 : 0xFF0A2432;
        int waterCore = active ? 0xFF104838 : 0xFF0E3040;
        int accent = active ? C_ACCENT : 0xFF40D0FF;
        int phos = active ? C_PHOS : 0xFF66E0FF;

        c.clear(C_BG0);
        PpiFx.drawBezel(c, sx, scope, accent);

        if (sourceKey == null || f == null) {
            paintOffline(c, cx, cy, r, sx, sy, scope);
            return;
        }

        AnimState st = anim(sourceKey);
        long now = System.currentTimeMillis();
        float dt = st.lastMs == 0 ? 0.05f : Math.min(0.1f, (now - st.lastMs) / 1000f);
        st.lastMs = now;
        float speed = active ? 1.35f : 0.55f;
        st.animPhase += dt * speed;
        st.sweepAngle = (st.sweepAngle + dt * (active ? 90f : 35f)) % 360f;
        updatePhosphor(st, dt, f);

        PpiFx.drawDisk(c, cx, cy, r, 0xFF061A16, water, waterCore);
        PpiFx.drawRim(c, cx, cy, r, accent);
        if (PpiDetail.current().azimuthTicks()) {
            PpiFx.drawAzimuthTicks(c, cx, cy, r, active ? 0x6620FFAA : 0x6640C0FF);
        }

        if (f.powered && active) {
            drawTerrainShadows(c, cx, cy, r, st, f);
        }

        if (PpiDetail.current().noise()) {
            PpiFx.drawNoise(c, cx, cy, r, sx, scope, now / 70, 80, phos);
        }

        for (int ring = 1; ring <= 4; ring++) {
            int rr = r * ring / 4;
            if (ring < 4) PpiFx.dashedCircle(c, cx, cy, rr, C_RING, 5, 4);
            else c.circle(cx, cy, rr, C_RING);
            if (f.powered) {
                int rangeLabel = Math.round(f.range * ring / 4f);
                PpiText.drawTiny(c, Integer.toString(rangeLabel), cx + 4, cy - rr + 2, C_MUTED);
            }
        }

        PpiFx.drawCrosshair(c, cx, cy, r, 0x28FFFFFF);
        PpiText.drawCentered(c, "N", cx, cy - r + 8, accent);
        PpiText.draw(c, "E", cx + r - 14, cy - 3, C_MUTED);
        PpiText.draw(c, "W", cx - r + 4, cy - 3, C_MUTED);
        PpiText.draw(c, "S", cx - 2, cy + r - 14, C_MUTED);

        if (f.powered && active) {
            float terrainMax = (float) SonarBlockEntity.TERRAIN_RANGE;
            float pulse = Math.max(0f, Math.min(1f, f.terrainPingR / terrainMax));
            int pr = (int) (r * pulse);
            int pa = (int) (0xB8 * (1f - pulse * 0.85f));
            c.circle(cx, cy, pr, (pa << 24) | (C_PULSE & 0x00FFFFFF));
            c.circle(cx, cy, Math.max(0, pr - 2), ((pa / 2) << 24) | 0x00FFFFFF);
            c.circle(cx, cy, Math.max(0, pr - 4), ((pa / 3) << 24) | 0x00AAFFCC);
            if (PpiDetail.current().softGlow()) {
                c.softDisk(cx, cy, Math.max(2, pr / 8), ((pa / 3) << 24) | 0x00AAFFCC);
            }
            PpiFx.drawSweepFan(c, cx, cy, r - 1, st.sweepAngle, 62, accent);
        }

        if (f.powered && active) {
            drawTerrainEchoes(c, cx, cy, r, st, f);
        }

        if (f.powered && f.mode == SonarBlockEntity.Mode.PASSIVE) {
            boolean hit = false;
            for (SonarContact ct : f.contacts) {
                if (ct.inHydroBeam()) { hit = true; break; }
            }
            int sectorCol = hit ? C_HYDRO : C_HYDRO_IDLE;
            drawSector(c, cx, cy, r - 1, f.hydroYaw, (float) SonarBlockEntity.HYDROPHONE_HALF_ANGLE, sectorCol);
            double rad = Math.toRadians(f.hydroYaw);
            int hx = cx + (int) (Math.cos(rad) * (r - 6));
            int hy = cy + (int) (Math.sin(rad) * (r - 6));
            c.softDisk(hx, hy, 5, (0x55 << 24) | (sectorCol & 0x00FFFFFF));
            c.fill(hx - 2, hy - 2, hx + 3, hy + 3, hit ? C_HYDRO : accent);
        }

        float hdg = PpiFx.drawOwnHeading(c, cx, cy, f != null ? f.pos : null, accent, 0xFF6688AA);

        if (!f.powered) {
            PpiFx.drawOwnShipDiamond(c, cx, cy, accent);
            paintOffline(c, cx, cy, r, sx, sy, scope);
            return;
        }

        SonarPpiHulls.beginWallFrame();
        boolean ownHull = false;
        if (f.ownShipId > 0) {
            var own = SonarPpiHulls.drawPixels(c, f.ownShipId, f.originX, f.originZ, f.range,
                    cx, cy, r - 8, c.size, 0xAA1A6B48, accent);
            ownHull = own.drawn() && own.span() >= 4;
            if (ownHull) {
                c.fill(cx - 1, cy - 1, cx + 2, cy + 2, C_PHOS);
            }
        }
        if (!ownHull) {
            PpiFx.drawOwnShipDiamond(c, cx, cy, accent);
        }

        int contactCount = 0;
        float maxExposure = 0f;
        for (SonarContact ct : f.contacts) {
            if (f.ownShipId > 0 && ct.shipId() == f.ownShipId) continue;
            double rdx = ct.x() - f.originX;
            double rdz = ct.z() - f.originZ;
            double dist = Math.sqrt(rdx * rdx + rdz * rdz);
            if (dist < 1e-3) continue;
            double ang = Math.atan2(rdz, rdx);
            double nd = Math.min(1.0, dist / Math.max(1.0, f.range));
            int px = cx + (int) (Math.cos(ang) * nd * (r - 8));
            int py = cy + (int) (Math.sin(ang) * nd * (r - 8));

            boolean isLocked = ct.shipId() == f.lockedShipId;
            boolean isPeri = ct.shipId() == SonarBlockEntity.PERISCOPE_CUE_ID;
            boolean isTorp = com.yourname.radaraddon.torpedo.TorpedoAcousticIndex.isContact(ct.shipId());
            float snr = isLocked ? Math.max(ct.snr(), 0.75f) : ct.snr();
            if (!isLocked && !isPeri && !isTorp && snr < 0.06f) continue;
            contactCount++;
            maxExposure = Math.max(maxExposure, ct.exposure());

            float nx = (float) (0.5 + Math.cos(ang) * nd * 0.46);
            float ny = (float) (0.5 + Math.sin(ang) * nd * 0.46);
            PpiTrailStore.push(sourceKey, ct.shipId(), nx, ny);
            if (PpiDetail.current().softGlow()) {
                PpiFx.drawTrail(c, cx, cy, r - 8, PpiTrailStore.getTrail(sourceKey, ct.shipId()), C_PHOS);
            }

            int alpha = isLocked || isPeri || isTorp ? 0xF0 : (int) (0x28 + snr * 0xD0);
            int base = isTorp ? 0xFFFF8844 : (isPeri ? 0xFFFFCC66 : (isLocked ? C_TRACK : lerpColor(C_PHOS_DIM, C_PHOS, snr)));
            if (!isLocked && !isPeri && !isTorp && snr > 0.55f) {
                base = lerpColor(base, 0xFFE8FFF0, (snr - 0.55f) / 0.45f);
            }
            int col = (alpha << 24) | (base & 0x00FFFFFF);
            int fill = ((Math.max(0x40, alpha * 2 / 3)) << 24) | (base & 0x00FFFFFF);
            int edge = (Math.min(0xFF, alpha + 0x40) << 24) | (base & 0x00FFFFFF);

            if (!isPeri && !isTorp) {
                var hull = SonarPpiHulls.drawPixels(c, ct.shipId(), f.originX, f.originZ, f.range,
                        cx, cy, r - 8, c.size, fill, edge);
                if (hull.drawn() && hull.span() >= 5) {
                    if (isLocked) {
                        drawLabel(c, "L", hull.maxX() + 4, hull.minY() - 2, C_TRACK);
                        drawNumber(c, hull.maxX() + 12, hull.minY() - 2, ct.dist(), C_TRACK);
                    }
                    if (ct.shipId() == SensorDisplayClientInteract.selectedShipId) {
                        PpiFx.drawSelectionBox(c, hull.cx(), hull.cy(), Math.max(6, hull.span() / 2 + 2), 0xFFFFEE66);
                    }
                    if (ct.exposure() > 0.72f) {
                        drawLabel(c, "!", hull.minX() - 6, hull.minY() - 2, C_WARN);
                    }
                    continue;
                }
            }

            int jx = 0, jy = 0;
            if (!isLocked && !isPeri && !isTorp && snr < 0.40f) {
                float jitter = 1f - snr;
                int j = (int) ((System.currentTimeMillis() / 50 + ct.shipId()) % 5) - 2;
                jx = (int) (jitter * j);
                jy = (int) (jitter * ((j * 3) % 5 - 2));
            }

            float sizeF = isLocked || isPeri || isTorp ? 5.5f : (2.0f + snr * 3.5f);
            int sz = Math.max(2, Math.round(sizeF));
            int qx = px + jx, qy = py + jy;
            PpiFx.BlipKind kind = isTorp ? PpiFx.BlipKind.CUE
                    : (isPeri ? PpiFx.BlipKind.CUE
                    : (isLocked ? PpiFx.BlipKind.LOCK : PpiFx.BlipKind.TRACK));
            PpiFx.drawBlipSymbol(c, qx, qy, sz, col, kind);
            if (isLocked) {
                drawLabel(c, "L", qx + 6, qy - 4, C_TRACK);
                drawNumber(c, qx + 14, qy - 4, ct.dist(), C_TRACK);
            } else if (isTorp) {
                drawLabel(c, "T", qx + 6, qy - 4, 0xFFFF8844);
                drawNumber(c, qx + 14, qy - 4, ct.dist(), 0xFFFF8844);
            } else if (isPeri) {
                drawLabel(c, "P", qx + 6, qy - 4, 0xFFFFCC66);
                drawNumber(c, qx + 14, qy - 4, ct.dist(), 0xFFFFCC66);
            }
            if (ct.shipId() == SensorDisplayClientInteract.selectedShipId) {
                PpiFx.drawSelectionBox(c, qx, qy, sz + 4, 0xFFFFEE66);
            }
            if (ct.exposure() > 0.72f && !isPeri && !isTorp) {
                drawLabel(c, "!", qx - 6, qy - 6, C_WARN);
            }
        }
        PpiTrailStore.prune(sourceKey);

        PpiFx.drawCrt(c, sx, scope, now, phos);

        // HUD
        c.fill(sx, sy, sx + scope, sy + hudH, 0xAA02100C);
        String modeTag = active ? "ACTIVE" : "PASSIVE";
        PpiText.draw(c, "SONAR " + modeTag, sx + 4, sy + 3, active ? C_WARN : accent);
        String rangeStr = String.format("%.0fM", f.range);
        PpiText.draw(c, rangeStr, sx + scope - PpiText.measure(rangeStr) - 4, sy + 3, C_MUTED);

        int footY = sy + scope - PpiText.lineHeight() - 3;
        c.fill(sx, footY - 2, sx + scope, sy + scope, 0x8802100C);
        PpiText.draw(c, "N " + contactCount, sx + 4, footY, C_TEXT);
        if (f.mode == SonarBlockEntity.Mode.PASSIVE) {
            PpiText.draw(c, String.format("HY %.0f", f.hydroYaw), sx + 4 + PpiText.measure("N 99  "), footY, C_MUTED);
        } else if (active) {
            float slice = Float.isNaN(f.terrainSliceY) ? (float) f.originY : f.terrainSliceY;
            int dep = Math.max(0, Math.round(f.seaLevel - slice));
            PpiText.draw(c, String.format("Y%.0f -%d", slice, dep),
                    sx + 4 + PpiText.measure("N 99  "), footY, C_MUTED);
        }
        PpiText.draw(c, String.format("HDG %.0f", hdg), sx + scope / 2 - 20, footY, accent);
        if (SensorDisplayClientInteract.selectedShipId != 0) {
            PpiText.draw(c, "SEL", sx + scope - PpiText.measure("SEL") - 4, footY, 0xFFFFEE66);
        }
        if (maxExposure > 0.65f) {
            PpiText.drawCentered(c, "EXPOSURE", cx, sy + hudH + 2, C_WARN);
            int barW = Math.min(60, scope / 3);
            c.fill(cx - barW / 2, sy + hudH + PpiText.lineHeight() + 4,
                    cx - barW / 2 + (int) (barW * maxExposure),
                    sy + hudH + PpiText.lineHeight() + 7, C_WARN);
        }
        PpiHudFlash.draw(c, sx, scope);
    }

    // heading via PpiFx.drawOwnHeading

    private static void paintOffline(PixelCanvas c, int cx, int cy, int r, int sx, int sy, int scope) {
        c.fill(sx, sy, sx + scope, sy + scope, 0xBB020808);
        PpiText.drawCentered(c, "OFFLINE", cx, cy - 4, C_MUTED);
    }

    private static void updatePhosphor(AnimState st, float dt, SensorFeedCache.SonarFeed f) {
        st.ensurePhosphorSize();
        float liveDecay = (float) Math.pow(0.55, dt);
        float ghostDecay = (float) Math.pow(0.78, dt);
        float[] phosphor = st.phosphor;
        if (f.terrainDx == null || f.terrainDz == null) return;
        if (f.mode != SonarBlockEntity.Mode.ACTIVE || !f.powered) {
            for (int i = 0; i < phosphor.length; i++) {
                phosphor[i] *= ghostDecay * 0.9f;
                if (phosphor[i] < 0.04f) {
                    phosphor[i] = 0f;
                    st.ghostWx[i] = Float.NaN;
                    st.ghostWz[i] = Float.NaN;
                }
            }
            return;
        }
        float terrainMax = (float) SonarBlockEntity.TERRAIN_RANGE;
        float pulseM = Math.max(SonarBlockEntity.TERRAIN_PING_START, f.terrainPingR);
        float band = Math.max(12f, terrainMax * 0.06f);
        int n = Math.min(phosphor.length, Math.min(f.terrainDx.length, f.terrainDz.length));
        for (int i = 0; i < n; i++) {
            float dx = f.terrainDx[i];
            float dz = f.terrainDz[i];
            if (SensorFeedCache.SonarFeed.hasTerrainHit(dx, dz)) {
                st.ghostWx[i] = (float) (f.originX + dx);
                st.ghostWz[i] = (float) (f.originZ + dz);
                float td = (float) Math.sqrt(dx * dx + dz * dz);
                phosphor[i] = Math.max(phosphor[i], 0.62f);
                if (Math.abs(pulseM - td) < band) {
                    float peak = 1f - Math.abs(pulseM - td) / band;
                    phosphor[i] = Math.max(phosphor[i], 0.78f + peak * 0.22f);
                }
                phosphor[i] = Math.max(phosphor[i] * liveDecay, 0.42f);
            } else {
                phosphor[i] *= ghostDecay;
                if (phosphor[i] < 0.04f) {
                    phosphor[i] = 0f;
                    st.ghostWx[i] = Float.NaN;
                    st.ghostWz[i] = Float.NaN;
                }
            }
        }
    }

    private static void drawOwnShip(PixelCanvas c, int cx, int cy) {
        c.line(cx, cy - 5, cx + 4, cy, C_ACCENT);
        c.line(cx + 4, cy, cx, cy + 5, C_ACCENT);
        c.line(cx, cy + 5, cx - 4, cy, C_ACCENT);
        c.line(cx - 4, cy, cx, cy - 5, C_ACCENT);
        c.fill(cx - 1, cy - 1, cx + 2, cy + 2, C_PHOS);
    }

    private static void drawTerrainEchoes(PixelCanvas c, int cx, int cy, int r,
                                          AnimState st, SensorFeedCache.SonarFeed f) {
        float displayRange = (float) SonarBlockEntity.TERRAIN_RANGE;
        int n = st.phosphor.length;
        // 按方位角排序连线，避免船动后「射线下标相邻但世界方位已乱」
        int[] order = new int[n];
        int count = 0;
        float[] ang = new float[n];
        int[] px = new int[n];
        int[] py = new int[n];
        float[] phs = new float[n];
        float[] tds = new float[n];
        for (int i = 0; i < n; i++) {
            float ph = st.phosphor[i];
            if (ph < 0.05f || Float.isNaN(st.ghostWx[i])) continue;
            float dx = (float) (st.ghostWx[i] - f.originX);
            float dz = (float) (st.ghostWz[i] - f.originZ);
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
        // insertion sort by angle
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
            int sz = ph > 0.7f ? 3 : 2;
            if (ph > 0.55f) {
                c.softDisk(px[i], py[i], sz + 2, ((int) (0x18 + ph * 0x48) << 24) | (C_TERRAIN & 0x00FFFFFF));
            }
            c.fill(px[i] - sz / 2, py[i] - sz / 2, px[i] + sz / 2 + 1, py[i] + sz / 2 + 1, col);
            if (k > 0) {
                int p = order[k - 1];
                float dAng = ang[i] - ang[p];
                if (dAng < 0.55f && Math.abs(tds[i] - tds[p]) < displayRange * 0.14f) {
                    float linePh = Math.min(ph, phs[p]);
                    int lineA = (int) (0x40 + linePh * 0xA0);
                    c.blendLine(px[p], py[p], px[i], py[i], (lineA << 24) | (C_TERRAIN & 0x00FFFFFF));
                    c.line(px[p], py[p], px[i], py[i], ((lineA / 2) << 24) | 0xE8FFF0);
                }
            }
        }
        if (count >= 2) {
            int first = order[0];
            int last = order[count - 1];
            float wrap = (float) (ang[first] + Math.PI * 2 - ang[last]);
            if (wrap < 0.55f && Math.abs(tds[first] - tds[last]) < displayRange * 0.14f) {
                float edgePh = Math.min(phs[first], phs[last]);
                int lineA = (int) (0x50 + edgePh * 0x80);
                c.line(px[last], py[last], px[first], py[first],
                        (lineA << 24) | (C_TERRAIN & 0x00FFFFFF));
            }
        }
    }

    private static void drawTerrainShadows(PixelCanvas c, int cx, int cy, int r,
                                           AnimState st, SensorFeedCache.SonarFeed f) {
        float displayRange = (float) SonarBlockEntity.TERRAIN_RANGE;
        int n = st.phosphor.length;
        for (int i = 0; i < n; i += 2) {
            float ph = st.phosphor[i];
            if (ph < 0.08f || Float.isNaN(st.ghostWx[i])) continue;
            float dx = (float) (st.ghostWx[i] - f.originX);
            float dz = (float) (st.ghostWz[i] - f.originZ);
            float td = (float) Math.sqrt(dx * dx + dz * dz);
            if (td < 0.5f) continue;
            double a = Math.atan2(dz, dx);
            double nd = Math.min(1.0, td / displayRange);
            int x0 = cx + (int) (Math.cos(a) * nd * (r - 6));
            int y0 = cy + (int) (Math.sin(a) * nd * (r - 6));
            int x1 = cx + (int) (Math.cos(a) * (r - 2));
            int y1 = cy + (int) (Math.sin(a) * (r - 2));
            int alpha = (int) (0x18 + ph * 0x38);
            c.line(x0, y0, x1, y1, (alpha << 24) | (C_SHADOW & 0x00FFFFFF));
        }
    }

    private static void drawSweepWedge(PixelCanvas c, int cx, int cy, int radius, float yawDeg, float halfDeg) {
        int steps = 10;
        for (int i = -steps; i <= steps; i++) {
            float t = 1f - Math.abs(i) / (float) steps;
            int a = (int) (0x10 + 0x48 * t);
            double ang = Math.toRadians(yawDeg + halfDeg * i / steps);
            c.blendLine(cx, cy,
                    cx + (int) (Math.cos(ang) * radius),
                    cy + (int) (Math.sin(ang) * radius),
                    (a << 24) | 0x00AAFFCC);
        }
        double mid = Math.toRadians(yawDeg);
        c.line(cx, cy,
                cx + (int) (Math.cos(mid) * radius),
                cy + (int) (Math.sin(mid) * radius),
                0xAA66FFCC);
    }

    private static void drawSector(PixelCanvas c, int cx, int cy, int radius,
                                   float yawDeg, float halfDeg, int color) {
        int steps = Math.max(6, (int) (halfDeg / 2));
        int aCol = (0x44 << 24) | (color & 0x00FFFFFF);
        for (int i = -steps; i <= steps; i++) {
            double a = Math.toRadians(yawDeg + halfDeg * i / steps);
            c.line(cx, cy, cx + (int) (Math.cos(a) * radius), cy + (int) (Math.sin(a) * radius), aCol);
        }
        int edge = (0xAA << 24) | (color & 0x00FFFFFF);
        double a0 = Math.toRadians(yawDeg - halfDeg);
        double a1 = Math.toRadians(yawDeg + halfDeg);
        c.line(cx, cy, cx + (int) (Math.cos(a0) * radius), cy + (int) (Math.sin(a0) * radius), edge);
        c.line(cx, cy, cx + (int) (Math.cos(a1) * radius), cy + (int) (Math.sin(a1) * radius), edge);
    }

    private static void drawNumber(PixelCanvas c, int x, int y, double value, int color) {
        PpiText.drawTiny(c, String.format("%.0f", value), x, y, color);
    }

    private static void drawLabel(PixelCanvas c, String text, int x, int y, int color) {
        PpiText.drawTiny(c, text, x, y, color);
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
}
