package com.yourname.radaraddon.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.yourname.radaraddon.RadarBand;
import com.yourname.radaraddon.client.screen.RadarFeedScreen;
import com.yourname.radaraddon.network.RadarSightFramePacket;
import com.yourname.radaraddon.radar.RadarAperture;
import com.yourname.radaraddon.radar.RadarFeedFx;
import com.yourname.radaraddon.radar.RadarFeedOpenSnap;
import com.yourname.radaraddon.radar.RadarSightBeam;
import com.yourname.radaraddon.radar.RadarSightClimate;
import com.yourname.radaraddon.radar.RadarSightClutterBin;
import com.yourname.radaraddon.radar.RadarSightCommands;
import com.yourname.radaraddon.radar.RadarSightContact;
import com.yourname.radaraddon.radar.RadarSightHit;
import com.yourname.radaraddon.radar.RadarSightStamp;
import com.yourname.radaraddon.sensor.EmClimateSlice;
import com.yourname.radaraddon.sensor.PropagationChannel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * OP 雷达电磁透视。自有 ImmediateMeshGuard，不碰全局 Tesselator / FAR_MESH。
 */
@OnlyIn(Dist.CLIENT)
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RadarSightRenderer {

    private static final ImmediateMeshGuard MESH = ImmediateMeshGuard.worldColor("radarsight", 65536);
    /** 标签自有批次：endBatch() 只冲自己的字，不提前冲掉原版全局 bufferSource 里其它待画批次 */
    private static final net.minecraft.client.renderer.MultiBufferSource.BufferSource LABELS =
            net.minecraft.client.renderer.MultiBufferSource.immediate(new BufferBuilder(2048));
    private static final int MAX_VERTS = 16000;

    private static volatile boolean enabled;
    private static volatile byte mode;
    private static volatile int layers = RadarSightCommands.LAYER_ALL;
    private static volatile boolean xray;
    private static volatile RadarSightFramePacket frame;
    private static volatile long lastMs;
    private static int verts;

    private RadarSightRenderer() {}

    public static void onPacket(RadarSightFramePacket pkt) {
        if (pkt == null || !pkt.enabled) {
            forgetAll();
            return;
        }
        enabled = true;
        mode = pkt.mode;
        layers = pkt.layers;
        xray = pkt.xray;
        frame = pkt;
        lastMs = System.currentTimeMillis();
    }

    public static void forgetAll() {
        enabled = false;
        frame = null;
        mode = 0;
        layers = RadarSightCommands.LAYER_ALL;
        xray = false;
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (!live()) return;
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        RadarSightFramePacket f = frame;
        if (f == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (!MESH.tryEnter()) return;

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        verts = 0;
        echoMarks = 0;
        pose.pushPose();
        try {
            Matrix4f mat = pose.last().pose();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableCull();
            if (xray) {
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
            } else {
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(true);
            }
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.lineWidth(1.8f);
            BufferBuilder buf = MESH.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);

            if (f.echo != null) {
                RenderSystem.disableDepthTest();
                RenderSystem.depthMask(false);
                RenderSystem.lineWidth(2.6f);
                drawEcho(buf, mat, cam, f.echo);
                RenderSystem.lineWidth(1.8f);
                if (xray) {
                    RenderSystem.disableDepthTest();
                    RenderSystem.depthMask(false);
                } else {
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(true);
                }
            }
            for (RadarSightBeam b : f.beams) {
                if (b == null) continue;
                if (b.kind == RadarSightBeam.KIND_JAM) {
                    if (b.range >= 200f && b.halfDeg >= 25f) {
                        drawEwDome(buf, mat, cam, b);
                    } else {
                        drawJamBeam(buf, mat, cam, b);
                    }
                } else if (b.kind == RadarSightBeam.KIND_DECOY) {
                    drawDecoyBeam(buf, mat, cam, b);
                } else {
                    drawBeam(buf, mat, cam, f, b);
                }
            }
            for (RadarSightHit h : f.hits) {
                if (h == null) continue;
                drawHit(buf, mat, cam, f, h);
            }
            for (RadarSightContact c : f.contacts) {
                if (c == null) continue;
                drawContact(buf, mat, cam, f, c);
            }
            if (lay(RadarSightCommands.LAYER_ATLAS)) {
                for (RadarSightStamp s : f.stamps) {
                    if (s == null) continue;
                    drawStamp(buf, mat, cam, s);
                }
            }
            if (lay(RadarSightCommands.LAYER_SKIP) || lay(RadarSightCommands.LAYER_DUCT)
                    || lay(RadarSightCommands.LAYER_RAIN) || lay(RadarSightCommands.LAYER_FOG)) {
                for (RadarSightClimate cl : f.climates) {
                    if (cl == null) continue;
                    drawClimate(buf, mat, cam, cl);
                }
            }
            if (lay(RadarSightCommands.LAYER_CLUTTER)) {
                for (RadarSightClutterBin bin : f.clutter) {
                    if (bin == null) continue;
                    drawClutter(buf, mat, cam, bin);
                }
            }

            MESH.drawIfBuilding();
        } catch (Throwable t) {
            MESH.discardQuiet();
        } finally {
            try {
                RenderSystem.lineWidth(1.0f);
                RenderSystem.depthMask(true);
                RenderSystem.enableDepthTest();
                RenderSystem.enableCull();
                RenderSystem.disableBlend();
                pose.popPose();
            } catch (Throwable ignored) {
            }
            MESH.exit();
        }

        var buffers = LABELS;
        int nLabel = 0;
        for (RadarSightHit h : f.hits) {
            if (h == null || h.kind == RadarSightHit.UNKNOWN || h.kind == RadarSightHit.JAM_SPARK) continue;
            if (nLabel >= 12) break;
            Vec3 p = new Vec3(h.hx, h.hy + 1.2, h.hz);
            if (p.distanceToSqr(cam) > 90 * 90) continue;
            billboard(mc, pose, cam, buffers, p, String.format(java.util.Locale.ROOT, "c=%.2f", h.clarity),
                    clarityRgb(h.clarity));
            nLabel++;
        }
        for (RadarSightContact c : f.contacts) {
            if (c == null) continue;
            Vec3 p = new Vec3(c.tx, c.ty + 2.2, c.tz);
            if (p.distanceToSqr(cam) > 110 * 110) continue;
            String lab;
            if (c.kind == RadarSightContact.FOLD) {
                lab = String.format(java.util.Locale.ROOT, "FOLD SNR %.2f", c.snr);
            } else if (c.kind == RadarSightContact.JAM) {
                lab = c.hdn() ? "HDN" : "EA JAM";
            } else if (c.kind == RadarSightContact.DECOY) {
                lab = "DECOY";
            } else if (c.mtiNotch()) {
                lab = String.format(java.util.Locale.ROOT, "MTI X  vr %.2f", c.vrBpt);
            } else {
                lab = String.format(java.util.Locale.ROOT, "SNR %.2f  Pd %.2f  vr %.2f",
                        c.snr, c.pd, c.vrBpt);
            }
            billboard(mc, pose, cam, buffers, p, lab, contactColor(c.kind));
        }
        drawEchoRangeLabels(mc, pose, cam, buffers);
        int nRing = 0;
        for (RadarSightBeam b : f.beams) {
            if (b == null || nRing >= 4) break;
            Vec3 o = new Vec3(b.ox, b.oy, b.oz);
            if (b.unambRange > 16f && b.unambRange <= b.range * 1.05) {
                Vec3 p = tip(o, b.headingDeg, b.unambRange, b.pitchDeg).add(0, 1.4, 0);
                if (p.distanceToSqr(cam) <= 140 * 140) {
                    billboard(mc, pose, cam, buffers, p,
                            String.format(java.util.Locale.ROOT, "Rua %.0f", b.unambRange),
                            new float[]{0.55f, 0.92f, 1f});
                    nRing++;
                }
            }
            if (b.mpNullR > 24f && b.mpNullR <= b.range * 1.05 && nRing < 4) {
                Vec3 p = tip(o, b.headingDeg, b.mpNullR, b.pitchDeg).add(0, 1.0, 0);
                if (p.distanceToSqr(cam) <= 140 * 140) {
                    billboard(mc, pose, cam, buffers, p, "MP null",
                            new float[]{0.45f, 0.55f, 1f});
                    nRing++;
                }
            }
            float ghz = visGhz(b, o);
            if (ghz >= 0.3f && o.distanceToSqr(cam) <= 90 * 90 && nRing < 4) {
                RadarBand band = RadarBand.fromGHz(ghz);
                float hpbw = visHpbw(b, o);
                float[] rgb = new float[3];
                RadarFeedFx.bandRgb(band, rgb);
                billboard(mc, pose, cam, buffers, o.add(0, 3.2, 0),
                        String.format(java.util.Locale.ROOT, "%s %.1fGHz HPBW%.0f°",
                                band.code, ghz, hpbw),
                        rgb);
                nRing++;
            }
        }
        buffers.endBatch();
    }

    @SubscribeEvent
    public static void onHud(RenderGuiEvent.Post event) {
        if (!live()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        RadarSightFramePacket f = frame;
        if (f == null) return;

        GuiGraphics g = event.getGuiGraphics();
        Font font = mc.font;
        int x = 4;
        int y = 32;
        String title = "RADARSIGHT  OP  mode=" + RadarSightCommands.name(mode)
                + (xray ? "  XRAY" : "");
        String counts = "beam " + f.beams.size()
                + "  los " + f.hits.size()
                + "  trk " + f.contacts.size()
                + "  em " + f.climates.size()
                + "  git " + f.clutter.size()
                + "  atlas " + f.stamps.size();
        RadarSightBeam near = nearestBeam(f, mc.player.position());
        String rf;
        if (near == null) {
            rf = "—";
        } else {
            Vec3 o = new Vec3(near.ox, near.oy, near.oz);
            float ghz = visGhz(near, o);
            float hpbw = visHpbw(near, o);
            RadarBand band = ghz >= 0.3f ? RadarBand.fromGHz(ghz) : null;
            rf = String.format(java.util.Locale.ROOT,
                    "%s %.2f GHz  HPBW %.0f° (半角 %.0f°)  k %s  duct %s  rain %s",
                    band != null ? band.code : "—", ghz, hpbw, RadarFeedFx.hpbwHalf(hpbw),
                    kStr(f, near), ductStr(f, near), rainStr(f, near));
        }
        int w = Math.max(font.width(title), Math.max(font.width(counts),
                Math.max(font.width(rf),
                        font.width("SKIP青环  DUCT紫板  雨红雾灰  MTI黄箭  波段色锥")))) + 12;
        int h = 122;
        g.fill(x, y, x + w, y + h, 0xC0081218);
        g.fill(x + 1, y + 1, x + 3, y + h - 1, 0xFF3CFF6A);
        g.drawString(font, title, x + 6, y + 4, 0xFF3CFF6A, false);
        g.drawString(font, counts, x + 6, y + 14, 0xFFB8E8C0, false);
        g.drawString(font, rf, x + 6, y + 26, 0xFFE8F0A0, false);
        g.drawString(font, "波段色锥=HPBW/2  虚线=搜索FOV/锅张角  红晕=泄漏  PRF环", x + 6, y + 40, 0xFF4A7058, false);
        g.drawString(font, "SKIP青环  DUCT紫板  雨红雾灰  MTI黄箭  L绿S黄C橙X红Ku粉", x + 6, y + 52, 0xFF4A7058, false);
        g.drawString(font, "海蓝GIT / 陆橙杂波  品红EA  青虚EP  线框罩ground_ew", x + 6, y + 64, 0xFFFF66CC, false);
        g.drawString(font, "HDN绿箭 vs 品红雪  刀刃扁椭球  远距无字十字", x + 6, y + 76, 0xFF4A7058, false);
        g.drawString(font, "/radarsight mode em|rf   layer … on|off   xray", x + 6, y + 92, 0xFF3CFF6A, false);
        g.drawString(font, "layer mask " + Integer.toBinaryString(layers & 0xFFFF), x + 6, y + 104, 0xFF3C6A48, false);
    }

    private static boolean live() {
        if (!enabled) return false;
        if (System.currentTimeMillis() - lastMs > 2500L) {
            forgetAll();
            return false;
        }
        return true;
    }

    private static boolean lay(int bit) {
        return RadarSightCommands.layerOn(layers, bit);
    }

    private static boolean liveFeedNear(Vec3 o) {
        if (!RadarFeedScreen.isOpen() || o == null) return false;
        RadarFeedOpenSnap snap = RadarFeedScreen.liveSnap();
        if (snap == null || snap.worldPos == null) return false;
        return o.distanceToSqr(Vec3.atCenterOf(snap.worldPos)) <= 24.0 * 24.0;
    }

    private static float visGhz(RadarSightBeam b, Vec3 o) {
        if (liveFeedNear(o)) return RadarFeedScreen.liveGhz();
        return b == null ? 0f : b.freqGhz;
    }

    private static float visHpbw(RadarSightBeam b, Vec3 o) {
        if (liveFeedNear(o)) return RadarFeedScreen.liveHpbw();
        return b == null ? 0f : b.feedHpbw;
    }

    private static float visDishHalf(RadarSightBeam b, Vec3 o) {
        if (liveFeedNear(o)) {
            RadarFeedOpenSnap snap = RadarFeedScreen.liveSnap();
            if (snap != null) {
                double dish = Math.sqrt(Math.max(1, snap.apBlocks));
                return RadarFeedFx.dishHalf(RadarAperture.requiredIllumDeg(dish, snap.feedAlong));
            }
        }
        if (b == null) return 0f;
        int area = Math.max(1, b.apW) * Math.max(1, b.apH);
        double dish = Math.sqrt(area);
        return RadarFeedFx.dishHalf(RadarAperture.requiredIllumDeg(dish, 2.0));
    }

    private static boolean searchish(byte kind) {
        return kind == RadarSightBeam.KIND_SEARCH
                || kind == RadarSightBeam.KIND_AIR
                || kind == RadarSightBeam.KIND_TWS;
    }

    private static final int[] ECHO_RGB = {
            0x00FF00, 0xFFFF00, 0xFFAA00, 0xFF0000, 0xFF66AA
    };

    /** 色带只错开一小截。回波大小走外法线，长船侧面满刻度约 10 格。 */
    private static final int[] ECHO_BLUR = {3, 2, 1, 1, 0};
    private static final float[] ECHO_PAD = {1.2f, 0.95f, 0.7f, 0.45f, 0.25f};
    private static final String[] ECHO_BAND = {"L", "S", "C", "X", "Ku"};
    private static final double[] ECHO_TIP_X = new double[5 * 36];
    private static final double[] ECHO_TIP_Y = new double[5 * 36];
    private static final double[] ECHO_TIP_Z = new double[5 * 36];
    private static final boolean[] ECHO_TIP_OK = new boolean[5 * 36];
    private static final int[] ECHO_EDGE_AZ = new int[36];
    private static final int ECHO_MARK_CAP = 96;
    private static final double[] ECHO_MARK_X = new double[ECHO_MARK_CAP];
    private static final double[] ECHO_MARK_Y = new double[ECHO_MARK_CAP];
    private static final double[] ECHO_MARK_Z = new double[ECHO_MARK_CAP];
    private static final int[] ECHO_MARK_M = new int[ECHO_MARK_CAP];
    private static final int[] ECHO_MARK_BAND = new int[ECHO_MARK_CAP];
    private static int echoMarks;

    /** 线落在最外方块上，再沿外法线让出回波。船头船尾收到外壳外约 1 格。 */
    private static void drawEcho(BufferBuilder buf, Matrix4f mat, Vec3 cam, com.yourname.radaraddon.radar.RadarSightEcho echo) {
        if (echo.gloss == null || echo.hullX == null || echo.hullZ == null) return;
        java.util.Arrays.fill(ECHO_TIP_OK, false);
        float fx = echo.fx, fz = echo.fz;
        float ux = echo.ux, uy = echo.uy, uz = echo.uz;
        float rx = uy * fz - uz * 0f;
        float ry = uz * fx - ux * fz;
        float rz = ux * 0f - uy * fx;
        double rl = Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rl < 1.0e-4) return;
        rx /= (float) rl;
        ry /= (float) rl;
        rz /= (float) rl;
        Vec3 origin = new Vec3(echo.x, echo.y, echo.z);
        Vec3 up = new Vec3(ux, uy, uz);
        double mx = 0;
        double mz = 0;
        int live = 0;
        for (int az = 0; az < 36; az++) {
            float hx = az < echo.hullX.length ? echo.hullX[az] : 0f;
            float hz = az < echo.hullZ.length ? echo.hullZ[az] : 0f;
            if (!Float.isFinite(hx) || !Float.isFinite(hz)) continue;
            mx += hx;
            mz += hz;
            live++;
        }
        if (live == 0) return;
        mx /= live;
        mz /= live;
        double half = 0;
        for (int az = 0; az < 36; az++) {
            float hx = az < echo.hullX.length ? echo.hullX[az] : 0f;
            float hz = az < echo.hullZ.length ? echo.hullZ[az] : 0f;
            if (!Float.isFinite(hx) || !Float.isFinite(hz)) continue;
            half = Math.max(half, Math.hypot(hx - mx, hz - mz));
        }
        float reach = (float) Math.max(4.0, half * 0.55);
        float lobe = (float) Math.min(10.0, Math.max(1.0, half * 0.2));
        double nose = -1.0e9;
        double tail = 1.0e9;
        for (int az = 0; az < 36; az++) {
            float hz = az < echo.hullZ.length ? echo.hullZ[az] : Float.NaN;
            if (!Float.isFinite(hz)) continue;
            if (hz > nose) nose = hz;
            if (hz < tail) tail = hz;
        }
        for (int band = 0; band < 5; band++) {
            int rgb = ECHO_RGB[band];
            float cr = ((rgb >> 16) & 255) / 255f;
            float cg = ((rgb >> 8) & 255) / 255f;
            float cb = (rgb & 255) / 255f;
            int blur = ECHO_BLUR[band];
            float pad = ECHO_PAD[band];
            Vec3 lift = up.scale(band * 0.2);
            Vec3 prev = null;
            Vec3 first = null;
            for (int az = 0; az < 36; az++) {
                float baseX = az < echo.hullX.length ? echo.hullX[az] : Float.NaN;
                float baseZ = az < echo.hullZ.length ? echo.hullZ[az] : Float.NaN;
                if (!Float.isFinite(baseX) || !Float.isFinite(baseZ)) continue;
                double sx = 0;
                double sz = 0;
                double sg = 0;
                double wsum = 0;
                for (int k = -blur; k <= blur; k++) {
                    int i = Math.floorMod(az + k, 36);
                    float hx = i < echo.hullX.length ? echo.hullX[i] : Float.NaN;
                    float hz = i < echo.hullZ.length ? echo.hullZ[i] : Float.NaN;
                    if (!Float.isFinite(hx) || !Float.isFinite(hz)) continue;
                    if (k != 0 && Math.hypot(hx - baseX, hz - baseZ) > reach) continue;
                    double w = blur + 1 - Math.abs(k);
                    sx += hx * w;
                    sz += hz * w;
                    int gi = band * 36 + i;
                    sg += (gi < echo.gloss.length ? (echo.gloss[gi] & 255) : 0) * w;
                    wsum += w;
                }
                if (wsum < 1.0e-4) {
                    sx = baseX;
                    sz = baseZ;
                } else {
                    sx /= wsum;
                    sz /= wsum;
                    sg /= wsum;
                }
                double bulge = pad + sg / 255.0 * lobe * bowKeep(az);
                double[] nrm = echoOutward(echo.hullX, echo.hullZ, az, mx, mz, sx, sz);
                double lx = sx + nrm[0] * bulge;
                double lz = sz + nrm[1] * bulge;
                double scale = 1.0;
                if (lz > nose + 1.5) {
                    double denom = lz - sz;
                    double allow = nose + 1.5 - sz;
                    if (denom > 0.05) scale = Math.min(scale, Math.max(0.0, allow / denom));
                }
                if (lz < tail - 1.5) {
                    double denom = lz - sz;
                    double allow = tail - 1.5 - sz;
                    if (denom < -0.05) scale = Math.min(scale, Math.max(0.0, allow / denom));
                }
                lx = sx + (lx - sx) * scale;
                lz = sz + (lz - sz) * scale;
                Vec3 tip = origin.add(rx * lx + fx * lz, ry * lx, rz * lx + fz * lz).add(lift);
                int ti = band * 36 + az;
                ECHO_TIP_X[ti] = tip.x;
                ECHO_TIP_Y[ti] = tip.y;
                ECHO_TIP_Z[ti] = tip.z;
                ECHO_TIP_OK[ti] = true;
                if (first == null) first = tip;
                if (prev != null) line(buf, mat, cam, prev, tip, cr, cg, cb, 0.92f);
                prev = tip;
            }
            if (prev != null && first != null) line(buf, mat, cam, prev, first, cr, cg, cb, 0.92f);
        }
        markEchoRuns(echo);
        float bx = echo.hullX.length > 0 && Float.isFinite(echo.hullX[0]) ? echo.hullX[0] : 0f;
        float bz = echo.hullZ.length > 0 && Float.isFinite(echo.hullZ[0]) ? echo.hullZ[0] : 0f;
        Vec3 bowA = origin.add(rx * bx + fx * bz, ry * bx, rz * bx + fz * bz).add(up.scale(0.6));
        double bz2 = bz + 3.0;
        Vec3 bowB = origin.add(rx * bx + fx * bz2, ry * bx, rz * bx + fz * bz2).add(up.scale(0.6));
        line(buf, mat, cam, bowA, bowB, 1f, 1f, 1f, 0.95f);
    }

    /** 船头船尾 ±40° 把鼓出收掉，正横保持满刻度。尖角不再沿斜法线扎出去。 */
    private static double bowKeep(int az) {
        int toBow = Math.min(az, 36 - az);
        int toStern = Math.abs(az - 18);
        int cone = Math.min(toBow, toStern);
        if (cone >= 4) return 1.0;
        double u = cone / 4.0;
        return u * u;
    }

    /** 沿前后两个不同的外壳点求边的外法线。角点重合时退回离开外形中心的方向。 */
    private static final double[] ECHO_NRM = new double[2];

    private static double[] echoOutward(float[] hx, float[] hz, int az, double mx, double mz,
                                        double sx, double sz) {
        float x0 = az < hx.length ? hx[az] : Float.NaN;
        float z0 = az < hz.length ? hz[az] : Float.NaN;
        int prev = -1;
        int next = -1;
        if (Float.isFinite(x0) && Float.isFinite(z0)) {
            for (int k = 1; k < 18; k++) {
                int i = Math.floorMod(az - k, 36);
                if (i >= hx.length || i >= hz.length) continue;
                if (!Float.isFinite(hx[i]) || !Float.isFinite(hz[i])) continue;
                if (Math.hypot(hx[i] - x0, hz[i] - z0) > 0.4) {
                    prev = i;
                    break;
                }
            }
            for (int k = 1; k < 18; k++) {
                int i = Math.floorMod(az + k, 36);
                if (i >= hx.length || i >= hz.length) continue;
                if (!Float.isFinite(hx[i]) || !Float.isFinite(hz[i])) continue;
                if (Math.hypot(hx[i] - x0, hz[i] - z0) > 0.4) {
                    next = i;
                    break;
                }
            }
        }
        double nx;
        double nz;
        if (prev >= 0 && next >= 0) {
            double tx = hx[next] - hx[prev];
            double tz = hz[next] - hz[prev];
            nx = -tz;
            nz = tx;
            double vx = sx - mx;
            double vz = sz - mz;
            if (nx * vx + nz * vz < 0) {
                nx = -nx;
                nz = -nz;
            }
        } else {
            nx = sx - mx;
            nz = sz - mz;
        }
        double nr = Math.hypot(nx, nz);
        if (nr < 0.35) {
            ECHO_NRM[0] = 0;
            ECHO_NRM[1] = 0;
        } else {
            ECHO_NRM[0] = nx / nr;
            ECHO_NRM[1] = nz / nr;
        }
        return ECHO_NRM;
    }

    private static void drawBeam(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightFramePacket f,
                                 RadarSightBeam b) {
        Vec3 o = new Vec3(b.ox, b.oy, b.oz);
        int lod = lodOf(cam, o);
        float ghz = visGhz(b, o);
        float hpbw = visHpbw(b, o);
        float hpHalf = hpbw > 0.6f ? RadarFeedFx.hpbwHalf(hpbw) : 0f;
        float dishHalf = visDishHalf(b, o);
        float[] col = beamColor(b, ghz);
        marker(buf, mat, cam, o, col[0], col[1], col[2], 0.95f, 1.4);
        RadarSightClimate cl = climateNear(f, b.ox, b.oz);
        double k = cl != null ? cl.kFactor : 1.333;
        boolean sag = lay(RadarSightCommands.LAYER_SAG) && lod >= 1;
        boolean rfPri = searchish(b.kind) && hpHalf > 0.5f;
        float fanHalf = rfPri ? hpHalf : b.halfDeg;

        double from = b.headingDeg - fanHalf;
        double to = b.headingDeg + fanHalf;
        if (b.dwell && !Float.isNaN(b.prevHeadingDeg)) {
            double span = wrap(b.headingDeg - b.prevHeadingDeg);
            if (Math.abs(span) <= 80.0) {
                from = b.prevHeadingDeg - fanHalf;
                to = b.headingDeg + fanHalf;
                if (span < 0) {
                    from = b.headingDeg - fanHalf;
                    to = b.prevHeadingDeg + fanHalf;
                }
            }
        }
        int rays = b.kind == RadarSightBeam.KIND_STT ? 5 : (b.dwell ? (lod >= 2 ? 11 : 7) : 7);
        if (lod == 0) rays = Math.min(rays, 5);
        if (mode == RadarSightCommands.MODE_RF) rays = Math.min(rays + 2, 13);
        Vec3 firstTip = null;
        Vec3 lastTip = null;
        for (int i = 0; i < rays; i++) {
            double az = from + (to - from) * (i / (double) Math.max(1, rays - 1));
            Vec3 t = sag ? sagPath(buf, mat, cam, o, az, b.range, b.pitchDeg, k, col, i == rays / 2 ? 0.95f : 0.42f, lod)
                    : tip(o, az, b.range, b.pitchDeg);
            if (!sag) {
                line(buf, mat, cam, o, t, col[0], col[1], col[2], i == rays / 2 ? 0.95f : 0.42f);
            }
            if (firstTip == null) firstTip = t;
            lastTip = t;
        }
        Vec3 mid = sag ? sagTip(o, b.headingDeg, b.range, b.pitchDeg, k) : tip(o, b.headingDeg, b.range, b.pitchDeg);
        if (!sag) line(buf, mat, cam, o, mid, col[0], col[1], col[2], 1f);
        if (firstTip != null && lastTip != null) {
            line(buf, mat, cam, firstTip, lastTip, col[0], col[1], col[2], 0.55f);
        }
        if (rfPri && Math.abs(b.halfDeg - hpHalf) > 1.5f) {
            drawAzWedge(buf, mat, cam, o, b, sag, k, lod, b.halfDeg, col[0], col[1], col[2], 0.22f, true);
        }
        if (!rfPri && hpHalf > 0.5f && Math.abs(hpHalf - b.halfDeg) > 0.8f) {
            drawAzWedge(buf, mat, cam, o, b, sag, k, lod, hpHalf, col[0], col[1], col[2], 0.72f, false);
        }
        if (dishHalf > 2f && hpHalf > 0.5f && Math.abs(dishHalf - hpHalf) > 1.5f) {
            drawAzWedge(buf, mat, cam, o, b, sag, k, lod, dishHalf, 0.85f, 0.85f, 0.62f, 0.32f, true);
        }
        if (dishHalf > 2f && hpHalf > dishHalf * 1.08f) {
            drawAzWedge(buf, mat, cam, o, b, sag, k, lod, hpHalf, 1f, 0.22f, 0.12f, 0.48f, true);
        }
        if (b.dwell && lod >= 1 && b.kind == RadarSightBeam.KIND_SEARCH) {
            int nArc = lod >= 2 ? 10 : 6;
            for (double frac : new double[]{0.18, 0.38}) {
                Vec3 prev = null;
                for (int i = 0; i <= nArc; i++) {
                    double az = from + (to - from) * (i / (double) nArc);
                    Vec3 t = sagTip(o, az, b.range * frac, b.pitchDeg, sag ? k : 1.333);
                    if (prev != null) line(buf, mat, cam, prev, t, col[0], col[1], col[2], 0.28f);
                    prev = t;
                }
            }
        }
        Minecraft mc = Minecraft.getInstance();
        if (hpHalf > 0.5f && mc.level != null && lod >= 1) {
            RadarBand band = RadarBand.fromGHz(ghz);
            float phase = RadarFeedFx.pulsePhase(mc.level.getGameTime(), band);
            double rr = Math.max(32.0, b.range * (0.08 + 0.72 * phase));
            if (rr <= b.range * 1.02) {
                ring(buf, mat, cam, b, o, b.headingDeg - hpHalf, b.headingDeg + hpHalf, rr,
                        col[0], col[1], col[2], 0.62f, false, lod);
            }
        }
        int nEl = b.elPattern == 0 ? (lod >= 2 ? 5 : 3) : 3;
        if (lod == 0) nEl = 2;
        double el0 = b.pitchDeg - b.elBelowDeg;
        double el1 = b.pitchDeg + b.halfElDeg;
        Vec3 elFirst = null;
        Vec3 elLast = null;
        for (int i = 0; i < nEl; i++) {
            double el = nEl <= 1 ? b.pitchDeg : el0 + (el1 - el0) * (i / (double) (nEl - 1));
            Vec3 t = sagTip(o, b.headingDeg, b.range, el, sag ? k : 1.333);
            float a = Math.abs(el - b.pitchDeg) < 0.8 ? 0.9f : 0.42f;
            line(buf, mat, cam, o, t, col[0], col[1], col[2], a);
            if (elFirst == null) elFirst = t;
            elLast = t;
        }
        if (elFirst != null && elLast != null) {
            line(buf, mat, cam, elFirst, elLast, col[0], 0.85f, col[2], 0.5f);
        }
        if (b.lookDown) {
            Vec3 low = tip(o, b.headingDeg, b.range * 0.72, b.pitchDeg - b.elBelowDeg);
            line(buf, mat, cam, o, low, 0.95f, 0.85f, 0.2f, 0.55f);
        }
        if (b.unambRange > 16f) {
            for (int kRing = 1; kRing <= 4; kRing++) {
                double rr = b.unambRange * kRing;
                if (rr > b.range * 1.02) break;
                ring(buf, mat, cam, b, o, from, to, rr, 0.55f, 0.92f, 1f, kRing == 1 ? 0.7f : 0.38f, false, lod);
            }
        }
        if (b.mpNullR > 24f) {
            for (int n = 1; n <= 3; n++) {
                double rr = b.mpNullR / n;
                if (rr < 18 || rr > b.range * 1.02) continue;
                ring(buf, mat, cam, b, o, from, to, rr, 0.4f, 0.5f, 1f, n == 1 ? 0.35f : 0.22f, true, lod);
            }
        }
        if ((b.apW > 0 || b.apH > 0) && lod >= 1) {
            drawAperture(buf, mat, cam, o, b);
        }
    }

    private static void drawAzWedge(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 o,
                                    RadarSightBeam b, boolean sag, double k, int lod,
                                    float half, float r, float g, float bl, float a, boolean dash) {
        double from = b.headingDeg - half;
        double to = b.headingDeg + half;
        int n = lod >= 2 ? 9 : 5;
        if (lod == 0) n = 4;
        Vec3 first = null;
        Vec3 last = null;
        for (int i = 0; i < n; i++) {
            if (dash && (i & 1) == 1) continue;
            double az = from + (to - from) * (i / (double) Math.max(1, n - 1));
            Vec3 t = sagTip(o, az, b.range * (dash ? 0.96 : 0.92), b.pitchDeg, sag ? k : 1.333);
            line(buf, mat, cam, o, t, r, g, bl, a);
            if (first == null) first = t;
            last = t;
        }
        if (first != null && last != null && !dash) {
            line(buf, mat, cam, first, last, r, g, bl, a * 0.7f);
        }
    }

    private static void drawAperture(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 o, RadarSightBeam b) {
        double az = Math.toRadians(b.headingDeg);
        Vec3 right = new Vec3(-Math.sin(az), 0, Math.cos(az));
        Vec3 up = new Vec3(0, 1, 0);
        double hw = Math.max(0.35, b.apW * 0.28);
        double hh = Math.max(0.35, b.apH * 0.28);
        Vec3 a = o.add(right.scale(-hw)).add(up.scale(-hh));
        Vec3 c = o.add(right.scale(hw)).add(up.scale(hh));
        Vec3 d = o.add(right.scale(-hw)).add(up.scale(hh));
        Vec3 e = o.add(right.scale(hw)).add(up.scale(-hh));
        line(buf, mat, cam, a, e, 0.95f, 0.9f, 0.35f, 0.8f);
        line(buf, mat, cam, e, c, 0.95f, 0.9f, 0.35f, 0.8f);
        line(buf, mat, cam, c, d, 0.95f, 0.9f, 0.35f, 0.8f);
        line(buf, mat, cam, d, a, 0.95f, 0.9f, 0.35f, 0.8f);
    }

    private static void drawHit(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightFramePacket f, RadarSightHit h) {
        Vec3 o = new Vec3(h.ox, h.oy, h.oz);
        Vec3 p = new Vec3(h.hx, h.hy, h.hz);
        float[] col;
        float a;
        if (h.kind == RadarSightHit.UNKNOWN) {
            col = new float[]{0.45f, 0.48f, 0.52f};
            a = 0.28f;
        } else if (h.kind == RadarSightHit.JAM_SPARK) {
            col = new float[]{1f, 0.22f, 0.72f};
            a = 0.82f;
        } else if (h.kind == RadarSightHit.SKIP) {
            col = new float[]{0.15f, 0.95f, 1f};
            a = 0.62f;
        } else if (h.kind == RadarSightHit.DUCT) {
            col = new float[]{0.85f, 0.35f, 1f};
            a = 0.70f;
        } else if (h.kind == RadarSightHit.CLUTTER) {
            col = new float[]{1f, 0.55f, 0.12f};
            a = 0.55f;
        } else {
            col = clarityRgb(h.clarity);
            a = h.kind == RadarSightHit.LAND ? 0.92f : 0.72f;
        }
        line(buf, mat, cam, o, p, col[0], col[1], col[2], a);
        marker(buf, mat, cam, p, col[0], col[1], col[2], a, 0.9);
        if (lay(RadarSightCommands.LAYER_FRESNEL) && h.kind == RadarSightHit.RIDGE && h.clarity < 0.7f
                && lodOf(cam, p) >= 1) {
            drawFresnel(buf, mat, cam, o, p, h.clarity);
        }
    }

    private static void drawFresnel(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 o, Vec3 peak, float clarity) {
        double rx = 6.0 + (0.7 - clarity) * 18.0;
        double ry = rx * 0.38;
        double rz = rx;
        int n = lodOf(cam, peak) >= 2 ? 10 : 6;
        ellipse(buf, mat, cam, peak, rx, 0, rz, n, 1f, 0.55f, 0.12f, 0.45f);
        ellipse(buf, mat, cam, peak, rx, ry, 0, n, 1f, 0.55f, 0.12f, 0.35f);
        ellipse(buf, mat, cam, peak, 0, ry, rz, n, 1f, 0.45f, 0.08f, 0.3f);
        Vec3 away = peak.subtract(o);
        double len = away.length();
        if (len > 4) {
            Vec3 dir = away.scale(18.0 / len);
            Vec3 tip = peak.add(dir);
            line(buf, mat, cam, peak, tip, 0.55f, 0.2f, 0.08f, 0.4f);
            Vec3 side = new Vec3(-dir.z, 0, dir.x).normalize().scale(6);
            line(buf, mat, cam, peak, tip.add(side), 0.55f, 0.2f, 0.08f, 0.28f);
            line(buf, mat, cam, peak, tip.subtract(side), 0.55f, 0.2f, 0.08f, 0.28f);
        }
    }

    private static void ellipse(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 c,
                                double ax, double ay, double az, int n,
                                float r, float g, float bl, float a) {
        Vec3 prev = null;
        Vec3 first = null;
        for (int i = 0; i <= n; i++) {
            double t = i / (double) n * Math.PI * 2;
            Vec3 p = c.add(Math.cos(t) * ax, Math.sin(t) * ay + (ax == 0 ? Math.cos(t) * 0 : 0),
                    Math.sin(t) * az);
            if (ax == 0) {
                p = c.add(0, Math.cos(t) * ay, Math.sin(t) * az);
            } else if (ay == 0) {
                p = c.add(Math.cos(t) * ax, 0, Math.sin(t) * az);
            } else if (az == 0) {
                p = c.add(Math.cos(t) * ax, Math.sin(t) * ay, 0);
            }
            if (prev != null) line(buf, mat, cam, prev, p, r, g, bl, a);
            if (first == null) first = p;
            prev = p;
        }
    }

    private static void drawContact(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightFramePacket f,
                                    RadarSightContact c) {
        Vec3 o = new Vec3(c.ox, c.oy, c.oz);
        Vec3 t = new Vec3(c.tx, c.ty, c.tz);
        float[] col = contactColor(c.kind);
        if (c.hdn()) col = new float[]{0.25f, 1f, 0.45f};
        float a;
        if (c.kind == RadarSightContact.COAST || c.kind == RadarSightContact.MASKED
                || c.kind == RadarSightContact.FOLD || c.kind == RadarSightContact.DECOY) {
            a = 0.42f;
        } else {
            a = 0.88f;
        }
        boolean dash = c.kind == RadarSightContact.COAST || c.kind == RadarSightContact.FOLD
                || c.kind == RadarSightContact.DECOY;
        if (!dash && lay(RadarSightCommands.LAYER_SKIP)) {
            RadarSightClimate cl = climateNear(f, c.ox, c.oz);
            if (cl != null && cl.skipMaxR > cl.skipMinR + 8) {
                double horiz = Math.sqrt((c.tx - c.ox) * (c.tx - c.ox) + (c.tz - c.oz) * (c.tz - c.oz));
                if (horiz >= cl.skipMinR && horiz <= cl.skipMaxR) dash = true;
            }
        }
        if (dash) {
            Vec3 mid = o.add(t.subtract(o).scale(0.5));
            line(buf, mat, cam, o, mid, col[0], col[1], col[2], a);
            line(buf, mat, cam, mid.add(0, 0.4, 0), t, col[0], col[1], col[2], a * 0.7f);
        } else {
            line(buf, mat, cam, o, t, col[0], col[1], col[2], a);
        }
        marker(buf, mat, cam, t, col[0], col[1], col[2], 1f, 1.8);
        if (c.kind == RadarSightContact.LOCK || c.kind == RadarSightContact.JAM) {
            marker(buf, mat, cam, t.add(0, 3, 0), col[0], col[1], col[2], 1f, 1.2);
        }
        if (lay(RadarSightCommands.LAYER_MTI)) {
            if (c.mtiNotch()) {
                double s = 1.6;
                line(buf, mat, cam, t.add(-s, s, 0), t.add(s, -s, 0), 1f, 0.2f, 0.15f, 0.95f);
                line(buf, mat, cam, t.add(s, s, 0), t.add(-s, -s, 0), 1f, 0.2f, 0.15f, 0.95f);
            } else if (Math.abs(c.vrBpt) > 0.02f) {
                Vec3 dir = t.subtract(o);
                double len = dir.length();
                if (len > 1) {
                    Vec3 arrow = dir.scale((8.0 * Math.max(-1.5, Math.min(1.5, c.vrBpt))) / len);
                    Vec3 tip = t.add(arrow);
                    line(buf, mat, cam, t, tip, 1f, 0.92f, 0.2f, 0.9f);
                    marker(buf, mat, cam, tip, 1f, 0.92f, 0.2f, 1f, 0.7);
                }
            }
        }
    }

    private static void drawStamp(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightStamp s) {
        Vec3 a = new Vec3(s.x, s.y, s.z);
        Vec3 b = new Vec3(s.x, s.y + 6.0, s.z);
        line(buf, mat, cam, a, b, 0.12f, 0.9f, 0.28f, 0.55f);
        line(buf, mat, cam, a.add(-1.1, 0, 0), a.add(1.1, 0, 0), 0.12f, 0.9f, 0.28f, 0.4f);
        line(buf, mat, cam, a.add(0, 0, -1.1), a.add(0, 0, 1.1), 0.12f, 0.9f, 0.28f, 0.4f);
    }

    private static void drawClimate(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightClimate cl) {
        Vec3 o = new Vec3(cl.ox, cl.oy, cl.oz);
        int lod = lodOf(cam, o);
        if (lay(RadarSightCommands.LAYER_DUCT) && cl.ductKind != EmClimateSlice.DUCT_NONE
                && cl.ductTopY > cl.ductBaseY + 0.5f && cl.ductStrength > 0.08f) {
            double r = cl.range;
            if (cl.ductKind == EmClimateSlice.DUCT_VALLEY) r *= 0.42;
            if (cl.ductKind == EmClimateSlice.DUCT_EVAP) r = Math.min(r, 220);
            int segs = lod >= 2 ? 16 : (lod == 1 ? 10 : 6);
            horizRing(buf, mat, cam, cl.ox, cl.ductBaseY, cl.oz, r, segs, 0.85f, 0.35f, 1f, 0.55f);
            horizRing(buf, mat, cam, cl.ox, cl.ductTopY, cl.oz, r, segs, 0.75f, 0.28f, 1f, 0.45f);
            if (lod >= 1) {
                int spokes = lod >= 2 ? 8 : 4;
                for (int i = 0; i < spokes; i++) {
                    double az = i * (Math.PI * 2 / spokes);
                    double x = cl.ox + Math.cos(az) * r;
                    double z = cl.oz + Math.sin(az) * r;
                    line(buf, mat, cam, new Vec3(x, cl.ductBaseY, z), new Vec3(x, cl.ductTopY, z),
                            0.8f, 0.3f, 1f, 0.28f);
                }
            }
        }
        if (lay(RadarSightCommands.LAYER_SKIP) && cl.skipMaxR > cl.skipMinR + 8) {
            int segs = lod >= 2 ? 20 : (lod == 1 ? 12 : 8);
            horizRing(buf, mat, cam, cl.ox, cl.oy, cl.oz, cl.skipMinR, segs, 0.15f, 0.95f, 1f, 0.55f);
            horizRing(buf, mat, cam, cl.ox, cl.oy, cl.oz, cl.skipMaxR, segs, 0.15f, 0.95f, 1f, 0.55f);
            if (lod >= 1) {
                for (int i = 0; i < 6; i++) {
                    double az = i * (Math.PI / 3);
                    Vec3 a = new Vec3(cl.ox + Math.cos(az) * cl.skipMinR, cl.oy, cl.oz + Math.sin(az) * cl.skipMinR);
                    Vec3 b = new Vec3(cl.ox + Math.cos(az) * cl.skipMaxR, cl.oy, cl.oz + Math.sin(az) * cl.skipMaxR);
                    line(buf, mat, cam, a, b, 0.15f, 0.95f, 1f, 0.35f);
                }
            }
        }
        if (lod == 0) return;
        int bands = lod >= 2 ? 8 : 4;
        if (lay(RadarSightCommands.LAYER_RAIN) && cl.rain01 > 0.08f) {
            for (int i = 1; i <= bands; i++) {
                double frac = i / (double) (bands + 1);
                double rr = cl.range * frac;
                float a = 0.18f + 0.35f * cl.rain01 * (1f - (float) frac);
                horizArc(buf, mat, cam, o, rr, cl.headingDeg, 0, 24, lod >= 2 ? 8 : 5, 1f, 0.22f, 0.18f, a);
            }
        }
        if (lay(RadarSightCommands.LAYER_FOG) && cl.fog01 > 0.08f) {
            for (int i = 1; i <= Math.max(3, bands - 2); i++) {
                double frac = i / (double) (bands);
                double rr = cl.range * frac * 0.72;
                horizArc(buf, mat, cam, o, rr, cl.headingDeg, 8, 20, lod >= 2 ? 7 : 4, 0.7f, 0.72f, 0.78f, 0.16f + 0.28f * cl.fog01);
            }
        }
        if (cl.lightning01 > 0.25f && lod >= 2 && verts < MAX_VERTS - 80) {
            Minecraft mc = Minecraft.getInstance();
            long gt = mc.level != null ? mc.level.getGameTime() : 0;
            long h = gt * 6364136223846793005L ^ Float.floatToIntBits(cl.ox);
            for (int i = 0; i < 6; i++) {
                h = h * 6364136223846793005L + 1L;
                if (((h >> 20) & 7) > 2) continue;
                double frac = 0.2 + ((h >> 8) & 31) / 48.0;
                double az = ((h >> 16) & 31) * (Math.PI * 2 / 32.0);
                double rr = cl.range * frac;
                Vec3 p = new Vec3(cl.ox + Math.cos(az) * rr, cl.oy + 4 + ((h >> 24) & 7), cl.oz + Math.sin(az) * rr);
                marker(buf, mat, cam, p, 1f, 1f, 0.75f, 0.7f, 0.8);
            }
        }
    }

    private static void drawClutter(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightClutterBin bin) {
        Vec3 o = new Vec3(bin.ox, bin.oy, bin.oz);
        int lod = lodOf(cam, o);
        if (lod == 0) return;
        if (verts > MAX_VERTS - 400) return;
        double span = Math.max(24.0, bin.halfDeg * 4.0);
        double from = Math.toRadians(bin.headingDeg - span * 0.5);
        int azStep = lod >= 2 ? 1 : 2;
        int rngStep = lod >= 2 ? 1 : 2;
        for (int a = 0; a < RadarSightClutterBin.AZ; a += azStep) {
            double a0 = from + a * (Math.toRadians(span) / RadarSightClutterBin.AZ);
            double a1 = from + (a + azStep) * (Math.toRadians(span) / RadarSightClutterBin.AZ);
            for (int r = 0; r < RadarSightClutterBin.RNG; r += rngStep) {
                int p = bin.pwr(a, r);
                if (p < 12) continue;
                double t0 = r / (double) RadarSightClutterBin.RNG;
                double t1 = Math.min(1.0, (r + rngStep) / (double) RadarSightClutterBin.RNG);
                double r0 = bin.range * t0;
                double r1 = bin.range * t1;
                float nrm = p / 255f;
                float cr, cg, cb;
                if (bin.sea) {
                    cr = 0.12f;
                    cg = 0.45f + 0.4f * nrm;
                    cb = 0.85f + 0.15f * nrm;
                } else {
                    cr = 1f;
                    cg = 0.35f + 0.4f * nrm;
                    cb = 0.08f;
                }
                if (bin.lookDown) {
                    cr = Math.min(1f, cr + 0.12f);
                    cg = Math.min(1f, cg + 0.08f);
                }
                float al = 0.22f + 0.5f * nrm;
                Vec3 p00 = new Vec3(bin.ox + Math.cos(a0) * r0, bin.oy + 0.4, bin.oz + Math.sin(a0) * r0);
                Vec3 p10 = new Vec3(bin.ox + Math.cos(a1) * r0, bin.oy + 0.4, bin.oz + Math.sin(a1) * r0);
                Vec3 p11 = new Vec3(bin.ox + Math.cos(a1) * r1, bin.oy + 0.4, bin.oz + Math.sin(a1) * r1);
                Vec3 p01 = new Vec3(bin.ox + Math.cos(a0) * r1, bin.oy + 0.4, bin.oz + Math.sin(a0) * r1);
                line(buf, mat, cam, p00, p10, cr, cg, cb, al);
                line(buf, mat, cam, p10, p11, cr, cg, cb, al);
                line(buf, mat, cam, p11, p01, cr, cg, cb, al);
                line(buf, mat, cam, p01, p00, cr, cg, cb, al);
            }
        }
    }

    private static void drawEwDome(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightBeam b) {
        Vec3 o = new Vec3(b.ox, b.oy, b.oz);
        int lod = lodOf(cam, o);
        int mer = lod >= 2 ? 10 : 6;
        int par = lod >= 2 ? 6 : 4;
        double R = b.range;
        float[] col = beamColor(b);
        marker(buf, mat, cam, o, col[0], col[1], col[2], 1f, 1.6);
        for (int i = 0; i < mer; i++) {
            double az = i * (Math.PI * 2 / mer);
            Vec3 prev = null;
            int n = lod >= 2 ? 10 : 6;
            for (int k = 0; k <= n; k++) {
                double el = -Math.PI / 2 + Math.PI * (k / (double) n);
                Vec3 p = o.add(Math.cos(az) * Math.cos(el) * R, Math.sin(el) * R, Math.sin(az) * Math.cos(el) * R);
                if (prev != null) line(buf, mat, cam, prev, p, col[0], col[1], col[2], 0.32f);
                prev = p;
            }
        }
        for (int j = 1; j < par; j++) {
            double el = -Math.PI / 2 + Math.PI * (j / (double) par);
            double cr = Math.cos(el) * R;
            double y = o.y + Math.sin(el) * R;
            Vec3 prev = null;
            Vec3 first = null;
            int n = mer;
            for (int i = 0; i <= n; i++) {
                double az = i * (Math.PI * 2 / n);
                Vec3 p = new Vec3(o.x + Math.cos(az) * cr, y, o.z + Math.sin(az) * cr);
                if (prev != null) line(buf, mat, cam, prev, p, col[0], col[1], col[2], 0.28f);
                if (first == null) first = p;
                prev = p;
            }
        }
    }

    private static void ring(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightBeam b, Vec3 o,
                             double from, double to, double radius,
                             float r, float g, float bl, float a, boolean dash, int lod) {
        int n = b.kind == RadarSightBeam.KIND_STT ? 6 : (lod >= 2 ? 10 : 6);
        Vec3 prev = null;
        for (int i = 0; i <= n; i++) {
            double az = from + (to - from) * (i / (double) n);
            Vec3 t = tip(o, az, radius, b.pitchDeg);
            if (prev != null && (!dash || (i & 1) == 0)) {
                line(buf, mat, cam, prev, t, r, g, bl, a);
            }
            prev = t;
        }
    }

    private static void horizRing(BufferBuilder buf, Matrix4f mat, Vec3 cam,
                                  float ox, float oy, float oz, double radius, int n,
                                  float r, float g, float bl, float a) {
        Vec3 prev = null;
        Vec3 first = null;
        for (int i = 0; i <= n; i++) {
            double az = i * (Math.PI * 2 / n);
            Vec3 p = new Vec3(ox + Math.cos(az) * radius, oy, oz + Math.sin(az) * radius);
            if (prev != null) line(buf, mat, cam, prev, p, r, g, bl, a);
            if (first == null) first = p;
            prev = p;
        }
    }

    private static void horizArc(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 o, double radius,
                                 double headingDeg, double elOff, double halfDeg, int n,
                                 float r, float g, float bl, float a) {
        Vec3 prev = null;
        for (int i = 0; i <= n; i++) {
            double az = headingDeg - halfDeg + (2 * halfDeg) * (i / (double) n);
            Vec3 p = tip(o, az, radius, elOff);
            if (prev != null) line(buf, mat, cam, prev, p, r, g, bl, a);
            prev = p;
        }
    }

    private static Vec3 tip(Vec3 o, double azDeg, double range, double elDeg) {
        double az = Math.toRadians(azDeg);
        double el = Math.toRadians(elDeg);
        double ce = Math.cos(el);
        return o.add(Math.cos(az) * ce * range, Math.sin(el) * range, Math.sin(az) * ce * range);
    }

    private static Vec3 sagTip(Vec3 o, double azDeg, double range, double elDeg, double k) {
        Vec3 t = tip(o, azDeg, range, elDeg);
        if (range < 16) return t;
        double kk = k < 0.9 ? 1.333 : k;
        double sag = (range * range) / (2.0 * kk * PropagationChannel.EARTH_R);
        return new Vec3(t.x, t.y - sag, t.z);
    }

    private static Vec3 sagPath(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 o,
                                double az, double range, double el, double k, float[] col, float a, int lod) {
        int segs = lod >= 2 ? 8 : 4;
        Vec3 prev = o;
        Vec3 last = o;
        for (int i = 1; i <= segs; i++) {
            double t = i / (double) segs;
            Vec3 p = sagTip(o, az, range * t, el, k);
            if ((i & 1) == 0) {
                line(buf, mat, cam, prev, p, col[0], col[1], col[2], a * 0.55f);
            } else {
                line(buf, mat, cam, prev, p, col[0], col[1], col[2], a);
            }
            prev = p;
            last = p;
        }
        return last;
    }

    private static float[] clarityRgb(float c) {
        if (c >= 0.95f) return new float[]{0.12f, 1f, 0.28f};
        if (c >= com.yourname.radaraddon.sensor.RadarKernel.LOCK_MIN) {
            float t = (c - com.yourname.radaraddon.sensor.RadarKernel.LOCK_MIN)
                    / (0.95f - com.yourname.radaraddon.sensor.RadarKernel.LOCK_MIN);
            return new float[]{1f - t * 0.85f, 0.78f + t * 0.22f, 0.12f + t * 0.16f};
        }
        if (c >= com.yourname.radaraddon.sensor.RadarKernel.DETECT_MIN) {
            float t = (c - com.yourname.radaraddon.sensor.RadarKernel.DETECT_MIN)
                    / (com.yourname.radaraddon.sensor.RadarKernel.LOCK_MIN
                    - com.yourname.radaraddon.sensor.RadarKernel.DETECT_MIN);
            return new float[]{1f, 0.35f + t * 0.43f, 0.08f};
        }
        return new float[]{1f, 0.16f, 0.1f};
    }

    /** 同一方向上的小段加成长边再标。直角切开。挤在拐角上的点不加长度、不写字。 */
    private static void markEchoRuns(com.yourname.radaraddon.radar.RadarSightEcho echo) {
        echoMarks = 0;
        if (echo.rangeM == null) return;
        boolean[] used = new boolean[36];
        for (int band = 0; band < 5; band++) {
            int n = 0;
            for (int az = 0; az < 36; az++) {
                if (ECHO_TIP_OK[band * 36 + az]) ECHO_EDGE_AZ[n++] = az;
            }
            if (n < 2) continue;
            java.util.Arrays.fill(used, 0, n, false);
            for (int i = 0; i < n && echoMarks < ECHO_MARK_CAP; i++) {
                if (used[i]) continue;
                int i0 = i;
                double vx = 0, vy = 0, vz = 0, vlen = 0;
                double run = 0;
                int end = i0;
                int k = i0;
                int steps = 0;
                while (steps < n - 1) {
                    int k2 = (k + 1) % n;
                    if (k2 == i0 || used[k]) break;
                    int tk = band * 36 + ECHO_EDGE_AZ[k];
                    int tn = band * 36 + ECHO_EDGE_AZ[k2];
                    double sx = ECHO_TIP_X[tn] - ECHO_TIP_X[tk];
                    double sy = ECHO_TIP_Y[tn] - ECHO_TIP_Y[tk];
                    double sz = ECHO_TIP_Z[tn] - ECHO_TIP_Z[tk];
                    double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
                    if (sl >= 0.6) {
                        if (vlen < 0.6) {
                            vx = sx;
                            vy = sy;
                            vz = sz;
                            vlen = sl;
                        } else {
                            double dot = (vx * sx + vy * sy + vz * sz) / (vlen * sl);
                            if (dot < 0.50) break;
                        }
                    }
                    run += sl;
                    end = k2;
                    used[k] = true;
                    k = k2;
                    steps++;
                }
                if (run < 4.0) continue;
                int pieces = (int) Math.ceil(run / 14.0);
                if (pieces < 1) pieces = 1;
                if (pieces > 3) pieces = 3;
                double slice = run / pieces;
                for (int c = 0; c < pieces && echoMarks < ECHO_MARK_CAP; c++) {
                    placeEchoMark(echo, band, n, i0, end, (c + 0.5) * slice);
                }
            }
            markEchoCorners(echo, band, n);
        }
    }

    /** 尖角（机头、尾尖、翼尖）写在顶点上。平缓的边不写。 */
    private static void markEchoCorners(com.yourname.radaraddon.radar.RadarSightEcho echo, int band, int n) {
        if (n < 3) return;
        for (int i = 0; i < n && echoMarks < ECHO_MARK_CAP; i++) {
            int tp = band * 36 + ECHO_EDGE_AZ[i];
            int ip = i;
            double px = 0, py = 0, pz = 0, psl = 0;
            for (int back = 0; back < n - 1 && psl < 1.5; back++) {
                ip = (ip + n - 1) % n;
                int tq = band * 36 + ECHO_EDGE_AZ[ip];
                px = ECHO_TIP_X[tp] - ECHO_TIP_X[tq];
                py = ECHO_TIP_Y[tp] - ECHO_TIP_Y[tq];
                pz = ECHO_TIP_Z[tp] - ECHO_TIP_Z[tq];
                psl = Math.sqrt(px * px + py * py + pz * pz);
            }
            int inx = i;
            double nx = 0, ny = 0, nz = 0, nsl = 0;
            for (int fwd = 0; fwd < n - 1 && nsl < 1.5; fwd++) {
                inx = (inx + 1) % n;
                int tq = band * 36 + ECHO_EDGE_AZ[inx];
                nx = ECHO_TIP_X[tq] - ECHO_TIP_X[tp];
                ny = ECHO_TIP_Y[tq] - ECHO_TIP_Y[tp];
                nz = ECHO_TIP_Z[tq] - ECHO_TIP_Z[tp];
                nsl = Math.sqrt(nx * nx + ny * ny + nz * nz);
            }
            if (psl < 1.5 || nsl < 1.5) continue;
            double dot = (px * nx + py * ny + pz * nz) / (psl * nsl);
            if (dot > 0.62) continue;
            if (nearEchoMark(band, ECHO_TIP_X[tp], ECHO_TIP_Y[tp], ECHO_TIP_Z[tp])) continue;
            commitEchoMark(echo, band, tp, 0, 0, 0, 0, ECHO_EDGE_AZ[i], ECHO_EDGE_AZ[i]);
        }
    }

    private static boolean nearEchoMark(int band, double x, double y, double z) {
        for (int i = 0; i < echoMarks; i++) {
            if (ECHO_MARK_BAND[i] != band) continue;
            double dx = ECHO_MARK_X[i] - x;
            double dy = ECHO_MARK_Y[i] - y;
            double dz = ECHO_MARK_Z[i] - z;
            if (dx * dx + dy * dy + dz * dz < 1.44) return true;
        }
        return false;
    }

    /** 字放在这段路程中点所在的那条线上；中点落在挤成一点的采样上时，改放到这段里最长的线上。 */
    private static void placeEchoMark(com.yourname.radaraddon.radar.RadarSightEcho echo,
                                      int band, int n, int i0, int end, double target) {
        int bestP = -1;
        double bestSl = 0;
        double bestMid = 0;
        double walked = 0;
        int p = i0;
        for (int guard = 0; guard < n; guard++) {
            int p2 = (p + 1) % n;
            int tp = band * 36 + ECHO_EDGE_AZ[p];
            int tq = band * 36 + ECHO_EDGE_AZ[p2];
            double sx = ECHO_TIP_X[tq] - ECHO_TIP_X[tp];
            double sy = ECHO_TIP_Y[tq] - ECHO_TIP_Y[tp];
            double sz = ECHO_TIP_Z[tq] - ECHO_TIP_Z[tp];
            double sl = Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (sl > bestSl) {
                bestSl = sl;
                bestP = p;
                bestMid = walked + sl * 0.5;
            }
            if (sl >= 1.2 && walked + sl >= target && echoMarks < ECHO_MARK_CAP) {
                double u = (target - walked) / sl;
                if (u < 0.2) u = 0.2;
                if (u > 0.8) u = 0.8;
                commitEchoMark(echo, band, tp, sx, sy, sz, u, ECHO_EDGE_AZ[p], ECHO_EDGE_AZ[p2]);
                return;
            }
            walked += sl;
            if (p2 == end) break;
            p = p2;
        }
        if (bestP < 0 || bestSl < 1.2 || Math.abs(bestMid - target) > 8.0 || echoMarks >= ECHO_MARK_CAP) return;
        int p2 = (bestP + 1) % n;
        int tp = band * 36 + ECHO_EDGE_AZ[bestP];
        int tq = band * 36 + ECHO_EDGE_AZ[p2];
        double sx = ECHO_TIP_X[tq] - ECHO_TIP_X[tp];
        double sy = ECHO_TIP_Y[tq] - ECHO_TIP_Y[tp];
        double sz = ECHO_TIP_Z[tq] - ECHO_TIP_Z[tp];
        commitEchoMark(echo, band, tp, sx, sy, sz, 0.5, ECHO_EDGE_AZ[bestP], ECHO_EDGE_AZ[p2]);
    }

    private static void commitEchoMark(com.yourname.radaraddon.radar.RadarSightEcho echo, int band,
                                       int tp, double sx, double sy, double sz, double u,
                                       int az, int az2) {
        int meters = metersOf(echo, band, az);
        if (meters <= 0) meters = metersOf(echo, band, az2);
        if (meters <= 0 || echoMarks >= ECHO_MARK_CAP) return;
        ECHO_MARK_X[echoMarks] = ECHO_TIP_X[tp] + sx * u;
        ECHO_MARK_Y[echoMarks] = ECHO_TIP_Y[tp] + sy * u;
        ECHO_MARK_Z[echoMarks] = ECHO_TIP_Z[tp] + sz * u;
        ECHO_MARK_M[echoMarks] = meters;
        ECHO_MARK_BAND[echoMarks] = band;
        echoMarks++;
    }

    private static int metersOf(com.yourname.radaraddon.radar.RadarSightEcho echo, int band, int az) {
        int gi = band * 36 + az;
        if (echo.rangeM == null || gi < 0 || gi >= echo.rangeM.length) return 0;
        return echo.rangeM[gi];
    }

    /** 同一段上五条都标，字落在直段中点，不落在拐角上。 */
    private static void drawEchoRangeLabels(Minecraft mc, PoseStack pose, Vec3 cam,
                                            net.minecraft.client.renderer.MultiBufferSource buffers) {
        for (int i = 0; i < echoMarks; i++) {
            Vec3 p = new Vec3(ECHO_MARK_X[i], ECHO_MARK_Y[i], ECHO_MARK_Z[i]);
            if (p.distanceToSqr(cam) > 220.0 * 220.0) continue;
            int band = ECHO_MARK_BAND[i];
            int rgb = band >= 0 && band < ECHO_RGB.length ? ECHO_RGB[band] : 0xFFFFFF;
            float[] col = new float[]{
                    ((rgb >> 16) & 255) / 255f,
                    ((rgb >> 8) & 255) / 255f,
                    (rgb & 255) / 255f
            };
            String name = band >= 0 && band < ECHO_BAND.length ? ECHO_BAND[band] : "?";
            billboard(mc, pose, cam, buffers, p,
                    String.format(java.util.Locale.ROOT, "%s %dm", name, ECHO_MARK_M[i]), col, 0.022f);
        }
    }

    private static void billboard(Minecraft mc, PoseStack pose, Vec3 cam,
                                  net.minecraft.client.renderer.MultiBufferSource buffers,
                                  Vec3 world, String text, float[] rgb) {
        billboard(mc, pose, cam, buffers, world, text, rgb, 0.035f);
    }

    private static void billboard(Minecraft mc, PoseStack pose, Vec3 cam,
                                  net.minecraft.client.renderer.MultiBufferSource buffers,
                                  Vec3 world, String text, float[] rgb, float scale) {
        if (text == null || text.isEmpty()) return;
        pose.pushPose();
        pose.translate(world.x - cam.x, world.y - cam.y, world.z - cam.z);
        pose.mulPose(mc.gameRenderer.getMainCamera().rotation());
        pose.scale(-scale, -scale, scale);
        int col = 0xFF000000
                | ((int) (rgb[0] * 255) << 16)
                | ((int) (rgb[1] * 255) << 8)
                | (int) (rgb[2] * 255);
        mc.font.drawInBatch(text, -mc.font.width(text) / 2f, 0, col, false,
                pose.last().pose(), buffers,
                net.minecraft.client.gui.Font.DisplayMode.SEE_THROUGH, 0x66000000, 0xF000F0);
        pose.popPose();
    }

    private static float[] beamColor(RadarSightBeam b) {
        return beamColor(b, b == null ? 0f : b.freqGhz);
    }

    private static float[] beamColor(RadarSightBeam b, float ghz) {
        if (b == null) return new float[]{0.12f, 1f, 0.28f};
        if (b.kind == RadarSightBeam.KIND_JAM) return new float[]{1f, 0.18f, 0.72f};
        if (b.kind == RadarSightBeam.KIND_DECOY) return new float[]{0.35f, 0.95f, 1f};
        if (ghz >= 0.3f) {
            float[] rgb = new float[3];
            RadarFeedFx.bandRgb(RadarBand.fromGHz(ghz), rgb);
            if (b.kind == RadarSightBeam.KIND_STT) {
                rgb[0] = Math.min(1f, rgb[0] * 1.08f + 0.08f);
                rgb[1] = Math.max(0.05f, rgb[1] * 0.82f);
            }
            return rgb;
        }
        return switch (b.kind) {
            case RadarSightBeam.KIND_TWS -> new float[]{0.15f, 0.95f, 0.85f};
            case RadarSightBeam.KIND_AIR -> new float[]{0.35f, 1f, 0.45f};
            case RadarSightBeam.KIND_STT -> new float[]{1f, 0.32f, 0.1f};
            default -> b.lookDown ? new float[]{0.75f, 1f, 0.2f} : new float[]{0.12f, 1f, 0.28f};
        };
    }

    private static float[] contactColor(byte kind) {
        return switch (kind) {
            case RadarSightContact.COAST -> new float[]{1f, 0.86f, 0.18f};
            case RadarSightContact.LOCK -> new float[]{1f, 0.18f, 0.12f};
            case RadarSightContact.FRIEND -> new float[]{0.2f, 0.75f, 1f};
            case RadarSightContact.MASKED -> new float[]{1f, 0.45f, 0.1f};
            case RadarSightContact.FOLD -> new float[]{0.85f, 0.35f, 1f};
            case RadarSightContact.DECOY -> new float[]{0.45f, 1f, 0.95f};
            case RadarSightContact.JAM -> new float[]{1f, 0.2f, 0.7f};
            default -> new float[]{0.15f, 0.95f, 1f};
        };
    }

    private static void drawJamBeam(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightBeam b) {
        Vec3 o = new Vec3(b.ox, b.oy, b.oz);
        Vec3 mid = tip(o, b.headingDeg, b.range, b.pitchDeg);
        float[] col = beamColor(b);
        marker(buf, mat, cam, o, col[0], col[1], col[2], 1f, 1.6);
        marker(buf, mat, cam, mid, col[0], col[1], col[2], 1f, 2.2);
        int rays = 9;
        double from = b.headingDeg - b.halfDeg;
        double to = b.headingDeg + b.halfDeg;
        for (int i = 0; i < rays; i++) {
            double az = from + (to - from) * (i / (double) Math.max(1, rays - 1));
            Vec3 t = tip(o, az, b.range, b.pitchDeg + ((i & 1) == 0 ? 4 : -3));
            line(buf, mat, cam, o, t, col[0], col[1], col[2], i == rays / 2 ? 0.95f : 0.42f);
        }
        Vec3 prev = o;
        int segs = 8;
        for (int i = 1; i <= segs; i++) {
            double f = i / (double) segs;
            double jag = ((i & 1) == 0 ? 1.8 : -1.8);
            Vec3 p = tip(o, b.headingDeg + jag, b.range * f, b.pitchDeg);
            line(buf, mat, cam, prev, p, col[0], 0.35f, col[2], 0.7f);
            marker(buf, mat, cam, p, col[0], col[1], col[2], 0.55f, 0.7);
            prev = p;
        }
        line(buf, mat, cam, o, mid, col[0], col[1], col[2], 1f);
    }

    private static void drawDecoyBeam(BufferBuilder buf, Matrix4f mat, Vec3 cam, RadarSightBeam b) {
        Vec3 o = new Vec3(b.ox, b.oy, b.oz);
        Vec3 mid = tip(o, b.headingDeg, b.range, b.pitchDeg);
        float[] col = beamColor(b);
        marker(buf, mat, cam, o, col[0], col[1], col[2], 0.85f, 1.2);
        marker(buf, mat, cam, mid, col[0], col[1], col[2], 1f, 2.4);
        int n = 10;
        Vec3 prev = o;
        for (int i = 1; i <= n; i++) {
            double f = i / (double) n;
            Vec3 p = tip(o, b.headingDeg, b.range * f, b.pitchDeg);
            if ((i & 1) == 0) {
                line(buf, mat, cam, prev, p, col[0], col[1], col[2], 0.7f);
            }
            prev = p;
        }
        line(buf, mat, cam, o.add(0, 0.6, 0), mid.add(0, 2.2, 0), col[0], col[1], col[2], 0.4f);
    }

    private static void marker(BufferBuilder buf, Matrix4f mat, Vec3 cam, Vec3 p,
                               float r, float g, float bl, float a, double s) {
        line(buf, mat, cam, p.add(-s, 0, 0), p.add(s, 0, 0), r, g, bl, a);
        line(buf, mat, cam, p.add(0, -s, 0), p.add(0, s, 0), r, g, bl, a);
        line(buf, mat, cam, p.add(0, 0, -s), p.add(0, 0, s), r, g, bl, a);
    }

    private static double wrap(double d) {
        while (d > 180.0) d -= 360.0;
        while (d < -180.0) d += 360.0;
        return d;
    }

    private static boolean line(BufferBuilder buf, Matrix4f mat, Vec3 cam,
                                Vec3 a, Vec3 b, float r, float g, float bl, float alpha) {
        if (verts + 2 > MAX_VERTS) return false;
        verts += 2;
        float ax = (float) (a.x - cam.x), ay = (float) (a.y - cam.y), az = (float) (a.z - cam.z);
        float bx = (float) (b.x - cam.x), by = (float) (b.y - cam.y), bz = (float) (b.z - cam.z);
        buf.vertex(mat, ax, ay, az).color(r, g, bl, alpha).endVertex();
        buf.vertex(mat, bx, by, bz).color(r, g, bl, alpha).endVertex();
        return true;
    }

    private static int lodOf(Vec3 cam, Vec3 o) {
        double d2 = cam.distanceToSqr(o);
        if (d2 < 120 * 120) return 2;
        if (d2 < 320 * 320) return 1;
        return 0;
    }

    private static RadarSightClimate climateNear(RadarSightFramePacket f, float ox, float oz) {
        if (f == null || f.climates == null) return null;
        for (RadarSightClimate c : f.climates) {
            if (c == null) continue;
            double dx = c.ox - ox, dz = c.oz - oz;
            if (dx * dx + dz * dz < 16.0) return c;
        }
        return null;
    }

    private static RadarSightBeam nearestBeam(RadarSightFramePacket f, Vec3 eye) {
        if (f == null || eye == null) return null;
        RadarSightBeam best = null;
        double bestD = Double.MAX_VALUE;
        for (RadarSightBeam b : f.beams) {
            if (b == null || b.kind == RadarSightBeam.KIND_JAM || b.kind == RadarSightBeam.KIND_DECOY) continue;
            double d = eye.distanceToSqr(b.ox, b.oy, b.oz);
            if (d < bestD) {
                bestD = d;
                best = b;
            }
        }
        return best;
    }

    private static String kStr(RadarSightFramePacket f, RadarSightBeam b) {
        RadarSightClimate c = climateNear(f, b.ox, b.oz);
        return c == null ? "—" : String.format(java.util.Locale.ROOT, "%.2f", c.kFactor);
    }

    private static String ductStr(RadarSightFramePacket f, RadarSightBeam b) {
        RadarSightClimate c = climateNear(f, b.ox, b.oz);
        if (c == null) return "—";
        return switch (c.ductKind) {
            case EmClimateSlice.DUCT_EVAP -> "evap";
            case EmClimateSlice.DUCT_SURFACE -> "sfc";
            case EmClimateSlice.DUCT_ELEVATED -> "elev";
            case EmClimateSlice.DUCT_VALLEY -> "valley";
            default -> "off";
        };
    }

    private static String rainStr(RadarSightFramePacket f, RadarSightBeam b) {
        RadarSightClimate c = climateNear(f, b.ox, b.oz);
        if (c == null) return "—";
        return String.format(java.util.Locale.ROOT, "%.0f%%", c.rain01 * 100f);
    }
}
