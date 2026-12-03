package com.yourname.radaraddon.client;

import com.yourname.radaraddon.carrier.CarrierGhostPlane;
import com.yourname.radaraddon.carrier.CarrierConfig;
import com.yourname.radaraddon.carrier.CarrierPlaneState;
import com.yourname.radaraddon.carrier.CarrierSquadron;
import com.yourname.radaraddon.network.CarrierSquadronCommandPacket;
import com.yourname.radaraddon.network.CarrierTacticalStatusPacket;
import com.yourname.radaraddon.network.EnterCarrierTacticalPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WoWS 风格航母战术 HUD：底栏中队槽 + 世界标（绑渲染投影缓存）。
 */
@OnlyIn(Dist.CLIENT)
public final class CarrierTacticalHud {

    private static final Minecraft mc = Minecraft.getInstance();

    public static Vec3 cameraPos = Vec3.ZERO;
    public static float cameraYaw;

    public static int bombStock;
    public static int waveSize = 2;
    public static int strikeSrc;
    public static int deck, air, attack, landing, ready, cooling;
    public static boolean radarLock;
    public static int slotMask;

    /** 当前选中中队 1..4；0=无 */
    public static int selectedSquad = 1;
    public static final List<CarrierSquadron> squadrons = new ArrayList<>();
    public static int visibleSquads = 1;
    public static int assembleTarget = 4;
    public static int assemblePending;
    public static int fleetTotal;
    /** 并入：已点「并入」后等待再点目标中队槽 */
    public static boolean mergePickMode;

    /** 由 CarrierVisualRenderer 每帧写入：planeId → 屏幕坐标 */
    public static final Map<Integer, ScreenPos> renderScreenPos = new ConcurrentHashMap<>();
    /** 中队质心屏幕坐标 */
    public static final Map<Integer, ScreenPos> squadScreenPos = new ConcurrentHashMap<>();

    /** RTS 内操作提示（替代被遮挡的聊天框） */
    private static final List<ToastLine> TOASTS = new ArrayList<>();
    private static final long TOAST_MS = 5200L;
    private static final int TOAST_MAX = 7;

    private static int barY;
    private static final int BAR_H = 96;
    private static final int SLOT_W = 64;
    private static final int SLOT_H = 72;
    private static final int ACT_BTN_W = 36;
    private static final int ACT_BTN_H = 32;
    /** 底栏右侧指令按钮命中区（每帧重算） */
    private static final List<ActionHit> ACTION_HITS = new ArrayList<>();

    private CarrierTacticalHud() {}

    public static void onEnter(EnterCarrierTacticalPacket pkt) {
        bombStock = pkt.bombStock;
        waveSize = pkt.waveSize;
        strikeSrc = pkt.strikeSrc;
        selectedSquad = 1;
        mergePickMode = false;
        squadrons.clear();
        cameraPos = new Vec3(pkt.x, pkt.y + 180, pkt.z);
        renderScreenPos.clear();
        squadScreenPos.clear();
        TOASTS.clear();
    }

    public static void onExit() {
        selectedSquad = 1;
        mergePickMode = false;
        renderScreenPos.clear();
        squadScreenPos.clear();
        TOASTS.clear();
    }

    /** 服务端指令反馈 → RTS 左下提示 */
    public static void pushToast(String raw) {
        if (raw == null || raw.isEmpty()) return;
        long until = System.currentTimeMillis() + TOAST_MS;
        for (String part : raw.split("\n")) {
            String line = part.trim();
            if (line.isEmpty()) continue;
            TOASTS.add(0, new ToastLine(line, until));
        }
        while (TOASTS.size() > TOAST_MAX) {
            TOASTS.remove(TOASTS.size() - 1);
        }
    }

    public static void applyStatus(CarrierTacticalStatusPacket pkt) {
        bombStock = pkt.bombStock;
        waveSize = pkt.waveSize;
        strikeSrc = pkt.strikeSrc;
        deck = pkt.deck;
        air = pkt.air;
        attack = pkt.attack;
        landing = pkt.landing;
        ready = pkt.ready;
        cooling = pkt.cooling;
        radarLock = pkt.radarLock;
        slotMask = pkt.slotMask;
        squadrons.clear();
        squadrons.addAll(pkt.squadrons);
        visibleSquads = pkt.visibleSquads;
        assembleTarget = pkt.assembleTarget;
        assemblePending = pkt.assemblePending;
        fleetTotal = pkt.fleetTotal;
        if (selectedSquad < 1 || selectedSquad > visibleSquads) selectedSquad = 1;
    }

    public static void selectSquad(int id) {
        int max = Math.max(1, Math.min(CarrierSquadron.MAX, visibleSquads));
        if (id < 1 || id > max) return;
        if (mergePickMode) {
            tryMergeInto(id);
            return;
        }
        selectedSquad = id;
    }

    /** 并入模式：把当前选中队并入目标槽 */
    public static void tryMergeInto(int targetId) {
        mergePickMode = false;
        BlockPos pos = CarrierTacticalController.carrierPos;
        if (pos == null) return;
        if (targetId < 1 || targetId > CarrierSquadron.MAX || targetId == selectedSquad) {
            return;
        }
        RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                pos, CarrierSquadronCommandPacket.Action.MERGE, selectedSquad,
                0, 0, 0, 0, targetId));
        selectedSquad = targetId;
    }

    public static CarrierSquadron selected() {
        for (CarrierSquadron s : squadrons) {
            if (s.id == selectedSquad) return s;
        }
        return null;
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiEvent.Post event) {
        // One complete HUD per GUI pass; the controller cancels most vanilla overlays.
        if (!CarrierTacticalController.active) return;
        if (mc.screen != null) return;

        GuiGraphics g = event.getGuiGraphics();
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        barY = sh - BAR_H;

        drawWorldMarkers(g, sw, sh);
        drawFlightPaths(g, sw, sh);
        drawCrosshair(g, sw, sh);
        drawSquadBar(g, sw, sh);
        drawHelp(g);
        drawToasts(g, sw, sh);
    }

    private static void drawToasts(GuiGraphics g, int sw, int sh) {
        long now = System.currentTimeMillis();
        Iterator<ToastLine> it = TOASTS.iterator();
        while (it.hasNext()) {
            if (it.next().until < now) it.remove();
        }
        if (TOASTS.isEmpty()) return;
        int baseY = barY - 14;
        int i = 0;
        for (ToastLine t : TOASTS) {
            float life = (t.until - now) / (float) TOAST_MS;
            int alpha = life < 0.2f ? Math.max(40, (int) (255 * life / 0.2f)) : 230;
            String plain = stripSection(t.text);
            int color = (toastColor(t.text) & 0x00FFFFFF) | (alpha << 24);
            int tw = mc.font.width(plain);
            int x = 10;
            int y = baseY - i * 12;
            g.fill(x - 3, y - 2, x + tw + 5, y + 10, (Math.min(180, alpha) << 24) | 0x101820);
            g.drawString(mc.font, plain, x, y, color, false);
            i++;
            if (i >= TOAST_MAX) break;
        }
    }

    private static String stripSection(String s) {
        return s.replaceAll("§[0-9a-fk-orA-FK-OR]", "");
    }

    private static int toastColor(String raw) {
        if (raw.contains("§c") || raw.contains("§4")) return 0xFFFF9090;
        if (raw.contains("§a") || raw.contains("§2")) return 0xFF90E8A0;
        if (raw.contains("§e") || raw.contains("§6")) return 0xFFE8D080;
        if (raw.contains("§b") || raw.contains("§3")) return 0xFF90D8F0;
        if (raw.contains("§7")) return 0xFFB0B8C0;
        return 0xFFE8F0F8;
    }

    private static void drawCrosshair(GuiGraphics g, int sw, int sh) {
        int cx = sw / 2, cy = sh / 2;
        // 战术准星：细十字 + 外环
        g.fill(cx - 10, cy - 1, cx + 10, cy + 1, 0xCCE8F4FF);
        g.fill(cx - 1, cy - 10, cx + 1, cy + 10, 0xCCE8F4FF);
        g.renderOutline(cx - 14, cy - 14, 28, 28, 0x66A0C8E0);
        g.drawCenteredString(mc.font, "出击准星", cx, cy + 18, 0x88C0D8E8);
    }

    /**
     * 断箭式可见航线：选中中队的盘旋圆 + 改航切线（exit→entry）+ 机→进场点。
     */
    private static void drawFlightPaths(GuiGraphics g, int sw, int sh) {
        if (selectedSquad <= 0) return;
        double pathY = CarrierTacticalController.deckY > 0
                ? CarrierTacticalController.deckY + 2.0
                : 70.0;
        // 同圆心只画一次圆
        java.util.HashSet<Long> drawnOrbits = new java.util.HashSet<>();
        for (CarrierGhostPlane p : CarrierClientGhosts.sample(mc.getFrameTime())) {
            if (p.squadronId != selectedSquad) continue;
            CarrierPlaneState st = CarrierPlaneState.byId(p.state);
            if (st == CarrierPlaneState.DECK) continue;

            if (p.hasOrbit()) {
                long key = (((long) Float.floatToIntBits((float) p.orbitCx)) << 32)
                        ^ Float.floatToIntBits((float) p.orbitCz)
                        ^ Float.floatToIntBits(p.orbitRadius);
                if (drawnOrbits.add(key)) {
                    int col = p.hasXfer() ? 0x88FFD060 : 0x8830C8F0;
                    drawWorldCircle(g, sw, sh, p.orbitCx, pathY, p.orbitCz, p.orbitRadius, col, 48);
                    // 圆心十字
                    ScreenPos c = worldToScreen(p.orbitCx, pathY, p.orbitCz, sw, sh);
                    if (c != null) {
                        g.fill(c.x - 3, c.y, c.x + 4, c.y + 1, 0xAAE8F8FF);
                        g.fill(c.x, c.y - 3, c.x + 1, c.y + 4, 0xAAE8F8FF);
                    }
                }
            }

            if (p.hasXfer()) {
                // 航渡腿 exit → entry（虚线）
                drawWorldDashed(g, sw, sh,
                        p.xferExitX, pathY, p.xferExitZ,
                        p.xferEntryX, pathY, p.xferEntryZ,
                        0xCCFF9040, 5);
                // 当前机 → 进场点（实线）
                drawWorldLine(g, sw, sh,
                        p.x, p.y, p.z,
                        p.xferEntryX, pathY, p.xferEntryZ,
                        0xEE50E090);
                ScreenPos ex = worldToScreen(p.xferExitX, pathY, p.xferExitZ, sw, sh);
                ScreenPos en = worldToScreen(p.xferEntryX, pathY, p.xferEntryZ, sw, sh);
                if (ex != null) {
                    g.fill(ex.x - 2, ex.y - 2, ex.x + 2, ex.y + 2, 0xFFFFB040);
                }
                if (en != null) {
                    g.fill(en.x - 2, en.y - 2, en.x + 2, en.y + 2, 0xFF40FF70);
                }
            }
        }
    }

    private static void drawWorldCircle(GuiGraphics g, int sw, int sh,
                                        double cx, double cy, double cz, double radius,
                                        int color, int segments) {
        ScreenPos prev = null;
        for (int i = 0; i <= segments; i++) {
            double a = (Math.PI * 2.0 * i) / segments;
            double wx = cx + Math.cos(a) * radius;
            double wz = cz + Math.sin(a) * radius;
            ScreenPos sp = worldToScreen(wx, cy, wz, sw, sh);
            if (sp != null && prev != null) {
                drawGuiLine(g, prev.x, prev.y, sp.x, sp.y, color);
            }
            if (sp != null) prev = sp;
            else prev = null;
        }
    }

    private static void drawWorldLine(GuiGraphics g, int sw, int sh,
                                      double x1, double y1, double z1,
                                      double x2, double y2, double z2, int color) {
        ScreenPos a = worldToScreen(x1, y1, z1, sw, sh);
        ScreenPos b = worldToScreen(x2, y2, z2, sw, sh);
        if (a != null && b != null) drawGuiLine(g, a.x, a.y, b.x, b.y, color);
    }

    private static void drawWorldDashed(GuiGraphics g, int sw, int sh,
                                        double x1, double y1, double z1,
                                        double x2, double y2, double z2,
                                        int color, int dash) {
        ScreenPos a = worldToScreen(x1, y1, z1, sw, sh);
        ScreenPos b = worldToScreen(x2, y2, z2, sw, sh);
        if (a == null || b == null) return;
        int dx = Math.abs(b.x - a.x), dy = Math.abs(b.y - a.y);
        int sx = a.x < b.x ? 1 : -1, sy = a.y < b.y ? 1 : -1;
        int err = dx - dy, x = a.x, y = a.y, cnt = 0;
        while (true) {
            if ((cnt / Math.max(1, dash)) % 2 == 0) g.fill(x, y, x + 1, y + 1, color);
            cnt++;
            if (x == b.x && y == b.y) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }
    }

    private static void drawGuiLine(GuiGraphics g, int x1, int y1, int x2, int y2, int c) {
        int dx = Math.abs(x2 - x1), dy = Math.abs(y2 - y1);
        int sx = x1 < x2 ? 1 : -1, sy = y1 < y2 ? 1 : -1;
        int err = dx - dy;
        int x = x1, y = y1;
        while (true) {
            g.fill(x, y, x + 1, y + 1, c);
            if (x == x2 && y == y2) break;
            int e2 = 2 * err;
            if (e2 > -dy) { err -= dy; x += sx; }
            if (e2 < dx) { err += dx; y += sy; }
        }
    }

    private static void drawWorldMarkers(GuiGraphics g, int sw, int sh) {
        // 优先用渲染帧缓存；没有则回退投影
        Map<Integer, List<CarrierGhostPlane>> bySquad = new java.util.HashMap<>();
        for (CarrierGhostPlane p : CarrierClientGhosts.sample(mc.getFrameTime())) {
            if (Double.isNaN(p.x)) continue;
            int sid = p.squadronId > 0 ? p.squadronId : 0;
            bySquad.computeIfAbsent(sid, k -> new ArrayList<>()).add(p);

            ScreenPos sp = renderScreenPos.get(p.id);
            if (sp == null) sp = worldToScreen(p.x, p.y + 0.35, p.z, sw, sh);
            if (sp == null) continue;

            boolean sel = p.squadronId == selectedSquad && selectedSquad > 0;
            CarrierPlaneState st = CarrierPlaneState.byId(p.state);
            int color = switch (st) {
                case DECK -> 0xFF3CB86A;
                case LAUNCH -> 0xFF70D090;
                case CRUISE -> 0xFF3AA0D8;
                case ATTACK -> 0xFFE05040;
                case RETURN, APPROACH, RECOVER -> 0xFFE0B040;
            };
            int s = sel ? 4 : 2;
            g.fill(sp.x - s, sp.y - s, sp.x + s, sp.y + s, color);
            if (sel) g.renderOutline(sp.x - s - 2, sp.y - s - 2, s * 2 + 4, s * 2 + 4, 0xFFE8FF70);
        }

        // 中队标：质心
        for (var e : bySquad.entrySet()) {
            int sid = e.getKey();
            if (sid <= 0) continue;
            List<CarrierGhostPlane> list = e.getValue();
            double sx = 0, sy = 0, sz = 0;
            int n = 0;
            for (CarrierGhostPlane p : list) {
                if (Double.isNaN(p.x)) continue;
                sx += p.x; sy += p.y; sz += p.z; n++;
            }
            if (n == 0) continue;
            sx /= n; sy /= n; sz /= n;
            ScreenPos sp = squadScreenPos.get(sid);
            if (sp == null) sp = worldToScreen(sx, sy + 1.2, sz, sw, sh);
            if (sp == null) continue;
            boolean sel = sid == selectedSquad;
            int bg = sel ? 0xEE1A6A6A : 0xCC1A2834;
            int border = sel ? 0xFF40E0C0 : 0xFF5A7A90;
            g.fill(sp.x - 10, sp.y - 22, sp.x + 10, sp.y - 6, bg);
            g.renderOutline(sp.x - 10, sp.y - 22, 20, 16, border);
            g.drawCenteredString(mc.font, String.valueOf(sid), sp.x, sp.y - 19, sel ? 0xFFE0FFF0 : 0xFFC0D8E8);
            // 距离
            double dist = cameraPos != null
                    ? Math.sqrt((sx - cameraPos.x) * (sx - cameraPos.x)
                    + (sz - cameraPos.z) * (sz - cameraPos.z)) : 0;
            String dtxt = String.format("%.0fm", dist);
            g.drawCenteredString(mc.font, dtxt, sp.x, sp.y - 4, 0x99A0C0D0);
        }
    }

    /** 渲染阶段调用：把世界点投成 GUI 像素并缓存 */
    public static void cachePlaneScreen(int planeId, int squadronId, double wx, double wy, double wz,
                                        Matrix4f pose, Matrix4f proj, Vec3 cam, float pt) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        ScreenPos sp = projectWithMatrices(wx, wy, wz, cam, pose, proj, sw, sh);
        if (sp != null) renderScreenPos.put(planeId, sp);
    }

    public static void beginFrameMarkers() {
        renderScreenPos.clear();
        squadScreenPos.clear();
    }

    public static void finishSquadCentroids(Map<Integer, double[]> centroids) {
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        for (var e : centroids.entrySet()) {
            double[] c = e.getValue();
            ScreenPos sp = worldToScreen(c[0], c[1], c[2], sw, sh);
            if (sp != null) squadScreenPos.put(e.getKey(), sp);
        }
    }

    private static ScreenPos projectWithMatrices(double wx, double wy, double wz, Vec3 cam,
                                                 Matrix4f modelView, Matrix4f proj, int sw, int sh) {
        return worldToScreen(wx, wy, wz, sw, sh);
    }

    private static ScreenPos worldToScreen(double wx, double wy, double wz, int sw, int sh) {
        if (CarrierTacticalController.active) {
            int[] gui = CarrierTacticalController.projectWorldToGui(wx, wy, wz);
            if (gui == null) return null;
            if (gui[0] < -60 || gui[1] < -60 || gui[0] > sw + 60 || gui[1] > sh + 60) return null;
            return new ScreenPos(gui[0], gui[1]);
        }
        if (mc.gameRenderer == null || mc.level == null) return null;
        var camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();
        var window = mc.getWindow();
        if (window.getWidth() < 1 || window.getHeight() < 1) return null;

        float fovDeg = mc.options.fov().get().floatValue();
        float aspect = (float) window.getWidth() / (float) window.getHeight();
        Matrix4f proj = new Matrix4f().perspective(
                (float) Math.toRadians(fovDeg), aspect, 0.05f, 8192f);
        Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new org.joml.Quaternionf()));

        Vector4f v = new Vector4f(
                (float) (wx - camPos.x),
                (float) (wy - camPos.y),
                (float) (wz - camPos.z),
                1.0f
        );
        v.mul(view);
        v.mul(proj);
        if (v.w <= 0.01f) return null;

        float ndcX = v.x / v.w;
        float ndcY = v.y / v.w;
        double guiScale = window.getGuiScale();
        int guiX = (int) (((ndcX * 0.5f + 0.5f) * window.getWidth()) / guiScale);
        int guiY = (int) (((1.0f - (ndcY * 0.5f + 0.5f)) * window.getHeight()) / guiScale);
        if (guiX < -40 || guiY < -40 || guiX > sw + 40 || guiY > sh + 40) return null;
        return new ScreenPos(guiX, guiY);
    }

    private static void drawSquadBar(GuiGraphics g, int sw, int sh) {
        g.fill(0, barY, sw, sh, 0xF0121A22);
        g.fill(0, barY, sw, barY + 1, 0xFF3A8A9A);

        HudAction[] acts = visibleActions();
        BarLayout layout = computeBarLayout(sw, acts);

        int slots = Math.max(1, Math.min(CarrierSquadron.MAX, visibleSquads));
        for (int i = 0; i < slots; i++) {
            int id = i + 1;
            CarrierSquadron sq = null;
            for (CarrierSquadron s : squadrons) {
                if (s.id == id) { sq = s; break; }
            }
            int x = layout.slotStartX + i * (SLOT_W + 6);
            int y = barY + 14;
            boolean sel = selectedSquad == id;
            drawSquadSlot(g, x, y, id, sq, sel);
        }

        String stockLabel = CarrierConfig.BOMB_STOCK_INFINITE ? "∞" : String.valueOf(bombStock);
        String stock = String.format("弹库 %s · 舰队 %d/%d%s",
                stockLabel, fleetTotal, assembleTarget,
                assemblePending > 0 ? (" · 组装+" + assemblePending) : "");
        if (CarrierTacticalController.carrierPos != null) {
            int planeAmmo = 0, planeAmmoMax = 0;
            for (CarrierSquadron s : squadrons) {
                if (s.liveCount <= 0 && s.ammoLoaded <= 0) continue;
                planeAmmo += Math.max(0, s.ammoLoaded);
                planeAmmoMax += Math.max(0, s.ammoMax);
            }
            stock = String.format("弹库 %s · 机弹 %d/%d · 舰队 %d/%d%s",
                    stockLabel, planeAmmo, planeAmmoMax, fleetTotal, assembleTarget,
                    assemblePending > 0 ? (" · 组装+" + assemblePending) : "");
        }
        g.drawString(mc.font, stock, 8, barY + 3, 0xFFD0E8A0, false);
        if (radarLock) {
            g.drawString(mc.font, "火控锁", Math.max(8, layout.actLeft - 44), barY + 3, 0xFF60E080, false);
        }

        drawActionPanel(g, layout, acts);
    }

    private static int btnWidth(HudAction act) {
        return Math.max(40, mc.font.width(act.shortLabel) + 12);
    }

    /** 右侧指令区：两行自适应宽度，避免长文案被裁切 */
    private static BarLayout computeBarLayout(int sw, HudAction[] acts) {
        int gap = 3;
        int n = acts.length;
        int split = n <= 5 ? n : (n + 1) / 2;
        int row0 = 0;
        int row1 = 0;
        for (int i = 0; i < split; i++) {
            if (i > 0) row0 += gap;
            row0 += btnWidth(acts[i]);
        }
        for (int i = split; i < n; i++) {
            if (i > split) row1 += gap;
            row1 += btnWidth(acts[i]);
        }
        int actPanelW = Math.max(row0, row1);
        int actLeft = sw - actPanelW - 10;
        int slots = Math.max(1, Math.min(CarrierSquadron.MAX, visibleSquads));
        int totalW = slots * (SLOT_W + 6) - 6;
        int startX = 10;
        int maxSlotRight = actLeft - 12;
        if (startX + totalW > maxSlotRight) {
            startX = Math.max(8, maxSlotRight - totalW);
        }
        return new BarLayout(startX, actLeft, split, actPanelW);
    }

    /**
     * WoWS 风格中队槽：顶部分段状态条 + 挂载图标（有弹彩色 / 空弹灰黑）+ 机群剪影 + 机数。
     */
    private static void drawSquadSlot(GuiGraphics g, int x, int y, int id, CarrierSquadron sq, boolean sel) {
        int bg = sel ? 0xFF152838 : 0xFF101820;
        int border = sel ? 0xFF40D0C0 : 0xFF2A4050;
        g.fill(x, y, x + SLOT_W, y + SLOT_H, bg);
        g.renderOutline(x, y, SLOT_W, SLOT_H, border);
        if (sel) {
            // 角括号提示选中
            g.fill(x + 1, y + 1, x + 8, y + 2, 0xFF50E8C8);
            g.fill(x + 1, y + 1, x + 2, y + 8, 0xFF50E8C8);
            g.fill(x + SLOT_W - 8, y + 1, x + SLOT_W - 1, y + 2, 0xFF50E8C8);
            g.fill(x + SLOT_W - 2, y + 1, x + SLOT_W - 1, y + 8, 0xFF50E8C8);
        }

        int st = sq != null ? sq.status : CarrierSquadron.ST_READY;
        int size = sq != null ? sq.size : waveSize;
        int live = sq != null && sq.liveCount > 0 ? sq.liveCount : size;
        int ammoL = sq != null ? Math.max(0, sq.ammoLoaded) : 0;
        int per = sq != null ? CarrierConfig.ammoPerPlane(sq.bombKind) : 2;
        int ammoM = sq != null ? Math.max(sq.ammoMax, size * per) : size * per;
        boolean armed = ammoL > 0;
        boolean gun = sq != null && sq.isGun();
        boolean torp = sq != null && sq.isTorpedo();
        boolean aphe = sq != null && sq.isAphe();

        // 顶部分段条：机数段；颜色随状态，空弹时整体压灰
        int segs = Math.max(1, Math.min(8, live));
        int barX0 = x + 4;
        int barY0 = y + 4;
        int barW = SLOT_W - 8;
        int segGap = 1;
        int segW = Math.max(2, (barW - (segs - 1) * segGap) / segs);
        int barColor = switch (st) {
            case CarrierSquadron.ST_ATTACK -> 0xFFE05040;
            case CarrierSquadron.ST_AIR -> 0xFF48C8E8;
            case CarrierSquadron.ST_RECALL -> 0xFFE0B040;
            case CarrierSquadron.ST_COOL -> 0xFF606868;
            default -> 0xFF48C8E8;
        };
        if (!armed) barColor = 0xFF3A4548;
        g.fill(barX0, barY0, barX0 + barW, barY0 + 4, 0xFF0A1014);
        for (int i = 0; i < segs; i++) {
            int sx = barX0 + i * (segW + segGap);
            g.fill(sx, barY0, sx + segW, barY0 + 4, barColor);
        }

        // 选中三角（挂载图标上方）
        if (sel) {
            int tx = x + 10;
            int ty = y + 10;
            g.fill(tx, ty, tx + 7, ty + 1, 0xFF50E8C8);
            g.fill(tx + 1, ty + 1, tx + 6, ty + 2, 0xFF50E8C8);
            g.fill(tx + 2, ty + 2, tx + 5, ty + 3, 0xFF50E8C8);
            g.fill(tx + 3, ty + 3, tx + 4, ty + 4, 0xFF50E8C8);
        }

        // 左：挂载图标（按单机剩余挂弹点亮/变黑）；右：机群 + 机数
        int iconX = x + 4;
        int iconY = y + 15;
        int perPlaneLeft = remainingPerPlane(ammoL, live, per);
        if (gun) {
            drawGunLoadoutIcon(g, iconX, iconY, ammoL, ammoM);
        } else if (torp) {
            drawTorpedoLoadoutIcon(g, iconX + 4, iconY, perPlaneLeft >= 1);
        } else {
            drawBombLoadoutIcons(g, iconX, iconY, per, perPlaneLeft, aphe);
        }

        int planeX = x + 30;
        int planeY = y + 17;
        int planeColor = statusPlaneColor(st, armed);
        drawHoiFighter(g, planeX, planeY, planeColor);
        String countTxt = String.valueOf(live);
        g.drawString(mc.font, countTxt, planeX + 18, planeY + 4,
                armed ? 0xFFF0F4F8 : 0xFF707880, false);

        // 底栏：状态 + 弹量 + 热键
        String stLabel = switch (st) {
            case CarrierSquadron.ST_ATTACK -> (gun ? "扫射" : (torp ? "雷击" : "轰炸"));
            case CarrierSquadron.ST_AIR -> "空中";
            case CarrierSquadron.ST_RECALL -> "召回";
            case CarrierSquadron.ST_COOL -> "周转";
            default -> "待命";
        };
        String ammoTxt = armed ? (ammoL + "/" + ammoM) : "空弹";
        int ammoCol = armed ? 0xFFE8D080 : 0xFF606870;
        g.drawCenteredString(mc.font, stLabel, x + SLOT_W / 2, y + 50, 0xFF90A8B8);
        g.drawCenteredString(mc.font, ammoTxt, x + SLOT_W / 2, y + 59, ammoCol);
        g.drawString(mc.font, String.valueOf(id), x + 3, y + SLOT_H - 10, sel ? 0xFFE0FFF8 : 0xFF607080, false);
    }

    /** 单机剩余挂弹次数（向下取整；有弹至少显示逻辑由调用方处理） */
    private static int remainingPerPlane(int ammoL, int live, int perPlane) {
        if (ammoL <= 0) return 0;
        int denom = Math.max(1, live);
        return Math.min(perPlane, ammoL / denom);
    }

    /** 机炮：按弹药比例点亮弹排；空弹全灰 */
    private static void drawGunLoadoutIcon(GuiGraphics g, int x, int y, int ammoL, int ammoM) {
        int lit = ammoM > 0 ? Math.min(5, (int) Math.ceil(5.0 * ammoL / ammoM)) : 0;
        for (int i = 0; i < 5; i++) {
            boolean on = i < lit;
            int body = on ? 0xFFE8C040 : 0xFF2A2E32;
            int tip = on ? 0xFFF0E090 : 0xFF3A3E42;
            int bx = x + i * 3;
            g.fill(bx, y + 2, bx + 2, y + 14, body);
            g.fill(bx, y + 1, bx + 2, y + 3, tip);
        }
        boolean any = lit > 0;
        int ring = any ? 0xFFD0C050 : 0xFF3A4044;
        int cx = x + 17;
        int cy = y + 8;
        g.renderOutline(cx - 4, cy - 4, 8, 8, ring);
        g.fill(cx - 1, cy - 5, cx + 1, cy + 5, ring);
        g.fill(cx - 5, cy - 1, cx + 5, cy + 1, ring);
    }

    /**
     * 航弹：画 per 颗（通常 2）；亮 = 单机剩余次数，灭 = 灰黑。
     * HE 黄带；穿甲 红带。
     */
    private static void drawBombLoadoutIcons(GuiGraphics g, int x, int y, int slots, int lit, boolean aphe) {
        int n = Math.max(1, Math.min(3, slots));
        for (int i = 0; i < n; i++) {
            drawOneBomb(g, x + i * 11, y, i < lit, aphe);
        }
    }

    private static void drawOneBomb(GuiGraphics g, int x, int y, boolean armed, boolean aphe) {
        int body = armed ? 0xFF5A6840 : 0xFF2A2E30;
        int band = armed ? (aphe ? 0xFFE02020 : 0xFFE8D040) : 0xFF3A3E40;
        int fin = armed ? 0xFF3A4830 : 0xFF222628;
        int nose = armed ? 0xFF708050 : 0xFF343838;
        int bx = x + 1;
        // 弹头（无白描边）
        g.fill(bx + 3, y + 1, bx + 7, y + 3, nose);
        g.fill(bx + 2, y + 3, bx + 8, y + 5, body);
        // 弹体
        g.fill(bx + 2, y + 5, bx + 8, y + 14, body);
        // 色带（穿甲红 / HE 黄）
        g.fill(bx + 2, y + 7, bx + 8, y + 9, band);
        // 尾翼
        g.fill(bx, y + 13, bx + 10, y + 15, fin);
        g.fill(bx + 1, y + 12, bx + 3, y + 16, fin);
        g.fill(bx + 7, y + 12, bx + 9, y + 16, fin);
        g.fill(bx + 4, y + 14, bx + 6, y + 17, fin);
    }

    /** 鱼雷：上一版竖雷（红头银身），无白边 */
    private static void drawTorpedoLoadoutIcon(GuiGraphics g, int x, int y, boolean armed) {
        int body = armed ? 0xFFB8C4D0 : 0xFF2C3034;
        int hi = armed ? 0xFFD8E0E8 : 0xFF3A4044;
        int tip = armed ? 0xFFE02828 : 0xFF3A3A3A;
        int ring = armed ? 0xFF708090 : 0xFF2A2E32;
        int prop = armed ? 0xFF506070 : 0xFF242828;
        int bx = x + 6;
        g.fill(bx + 2, y, bx + 6, y + 2, tip);
        g.fill(bx + 1, y + 2, bx + 7, y + 4, tip);
        g.fill(bx + 1, y + 4, bx + 7, y + 15, body);
        g.fill(bx + 2, y + 5, bx + 6, y + 14, hi);
        g.fill(bx + 1, y + 8, bx + 7, y + 10, ring);
        g.fill(bx, y + 15, bx + 8, y + 17, prop);
        g.fill(bx + 3, y + 14, bx + 5, y + 18, prop);
    }

    /** 双机剪影叠放（WoWS 机群感）——保留兼容；槽位改用 HOI 侧视 */
    private static void drawPlaneCluster(GuiGraphics g, int x, int y, int color) {
        drawHoiFighter(g, x, y, color);
    }

    /** 状态色：出击红 / 空中青 / 召回琥珀 / 待命绿 / 空弹灰 */
    private static int statusPlaneColor(int st, boolean armed) {
        if (!armed) return 0xFF3A4248;
        return switch (st) {
            case CarrierSquadron.ST_ATTACK -> 0xFFE04040;
            case CarrierSquadron.ST_AIR -> 0xFF40C8E8;
            case CarrierSquadron.ST_RECALL -> 0xFFE0A030;
            case CarrierSquadron.ST_COOL -> 0xFF707878;
            default -> 0xFF48C870;
        };
    }

    /**
     * 中队槽飞机：状态色实心剪影（不再画白描边，避免脏边）。
     */
    private static void drawHoiFighter(GuiGraphics g, int x, int y, int fill) {
        drawHoiFighterShape(g, x, y, fill);
        g.fill(x + 9, y + 2, x + 12, y + 4, brighter(fill, 0x35));
    }

    private static void drawHoiFighterShape(GuiGraphics g, int x, int y, int c) {
        // 螺旋桨盘
        g.fill(x + 16, y + 3, x + 19, y + 8, c);
        g.fill(x + 17, y + 2, x + 18, y + 9, c);
        // 机头 / 发动机
        g.fill(x + 13, y + 3, x + 17, y + 7, c);
        // 机身
        g.fill(x + 3, y + 4, x + 14, y + 7, c);
        // 座舱鼓包
        g.fill(x + 8, y + 2, x + 12, y + 5, c);
        // 主翼（下）
        g.fill(x + 5, y + 6, x + 13, y + 8, c);
        g.fill(x + 4, y + 7, x + 14, y + 9, c);
        // 垂尾
        g.fill(x, y + 1, x + 3, y + 6, c);
        g.fill(x + 1, y, x + 3, y + 3, c);
        // 平尾
        g.fill(x + 1, y + 5, x + 5, y + 7, c);
    }

    private static int brighter(int argb, int add) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, ((argb >>> 16) & 0xFF) + add);
        int gg = Math.min(255, ((argb >>> 8) & 0xFF) + add);
        int b = Math.min(255, (argb & 0xFF) + add);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }

    private static int dimmer(int argb, int sub) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.max(0, ((argb >>> 16) & 0xFF) - sub);
        int gg = Math.max(0, ((argb >>> 8) & 0xFF) - sub);
        int b = Math.max(0, (argb & 0xFF) - sub);
        return (a << 24) | (r << 16) | (gg << 8) | b;
    }

    /** 选中中队是否已起飞（空中盘旋/出击/召回） */
    private static boolean selectedAirborne() {
        CarrierSquadron s = selected();
        if (s == null) return false;
        int st = s.status;
        return st == CarrierSquadron.ST_AIR
                || st == CarrierSquadron.ST_ATTACK
                || st == CarrierSquadron.ST_RECALL;
    }

    /** 当前选中中队可用的行动按钮（空中精简为作战指令） */
    private static HudAction[] visibleActions() {
        if (selectedAirborne()) {
            return new HudAction[]{
                    HudAction.STRIKE, HudAction.RECALL, HudAction.ABORT,
                    HudAction.MERGE, HudAction.EXIT
            };
        }
        return new HudAction[]{
                HudAction.LAUNCH, HudAction.STRIKE, HudAction.RECALL, HudAction.ABORT,
                HudAction.DISBAND, HudAction.MERGE,
                HudAction.BOMB, HudAction.FUZE,
                HudAction.SIZE_DEC, HudAction.SIZE_INC,
                HudAction.FLEET_DEC, HudAction.FLEET_INC, HudAction.ASSEMBLE, HudAction.EXIT
        };
    }

    private static void drawActionPanel(GuiGraphics g, BarLayout layout, HudAction[] acts) {
        ACTION_HITS.clear();
        boolean air = selectedAirborne();
        int gap = 3;
        int top = barY + 14;
        int x0 = layout.actLeft;
        int x1 = layout.actLeft;
        for (int i = 0; i < acts.length; i++) {
            HudAction act = acts[i];
            int w = btnWidth(act);
            boolean row1 = i >= layout.split;
            int bx = row1 ? x1 : x0;
            int by = top + (row1 ? (ACT_BTN_H + gap) : 0);
            boolean mergeHi = act == HudAction.MERGE && mergePickMode;
            boolean strikeHi = air && act == HudAction.STRIKE;
            int bg = mergeHi ? 0xDD6A4030 : (strikeHi ? 0xDD5A2830 : 0xDD1A2834);
            int border = mergeHi ? 0xFFE0A060 : (strikeHi ? 0xFFE05040 : 0xFF3A6880);
            g.fill(bx, by, bx + w, by + ACT_BTN_H, bg);
            g.renderOutline(bx, by, w, ACT_BTN_H, border);
            drawActionGlyph(g, bx + w / 2, by + 8, act, strikeHi || mergeHi);
            String label = act.shortLabel;
            int tw = mc.font.width(label);
            g.drawString(mc.font, label, bx + (w - tw) / 2, by + ACT_BTN_H - 11,
                    strikeHi ? 0xFFFFE0D0 : 0xFFD0E4F0, false);
            ACTION_HITS.add(new ActionHit(act, bx, by, w, ACT_BTN_H));
            if (row1) x1 += w + gap;
            else x0 += w + gap;
        }
    }

    /** 指令按钮可视化图标 */
    private static void drawActionGlyph(GuiGraphics g, int cx, int cy, HudAction act, boolean hi) {
        int c = hi ? 0xFFFFC090 : 0xFFB8D0E0;
        int accent = hi ? 0xFFE05040 : 0xFF50C8E0;
        switch (act) {
            case LAUNCH -> {
                g.fill(cx - 1, cy - 5, cx + 1, cy + 4, accent);
                g.fill(cx - 3, cy - 3, cx + 3, cy - 1, accent);
                g.fill(cx - 4, cy - 1, cx + 4, cy, accent);
                drawHoiFighterShape(g, cx - 8, cy + 1, accent);
            }
            case STRIKE -> {
                g.renderOutline(cx - 5, cy - 5, 10, 10, accent);
                g.fill(cx - 1, cy - 6, cx + 1, cy + 6, c);
                g.fill(cx - 6, cy - 1, cx + 6, cy + 1, c);
            }
            case RECALL -> {
                g.fill(cx - 1, cy - 4, cx + 1, cy + 5, accent);
                g.fill(cx - 3, cy + 2, cx + 3, cy + 4, accent);
                g.fill(cx - 4, cy + 3, cx + 4, cy + 5, accent);
                g.fill(cx - 6, cy + 5, cx + 6, cy + 7, 0xFF608090);
            }
            case ABORT -> {
                // 简洁 X
                g.fill(cx - 4, cy - 4, cx - 2, cy - 2, accent);
                g.fill(cx + 2, cy - 4, cx + 4, cy - 2, accent);
                g.fill(cx - 3, cy - 3, cx + 3, cy + 3, accent);
                g.fill(cx - 4, cy + 2, cx - 2, cy + 4, accent);
                g.fill(cx + 2, cy + 2, cx + 4, cy + 4, accent);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, 0xFF101820);
            }
            case DISBAND -> {
                g.fill(cx - 5, cy - 2, cx - 1, cy + 2, c);
                g.fill(cx + 1, cy - 2, cx + 5, cy + 2, c);
                g.fill(cx - 1, cy - 1, cx + 1, cy + 1, accent);
            }
            case MERGE -> {
                g.fill(cx - 5, cy - 4, cx - 2, cy - 2, c);
                g.fill(cx + 2, cy - 4, cx + 5, cy - 2, c);
                g.fill(cx - 3, cy - 2, cx + 3, cy, accent);
                g.fill(cx - 1, cy, cx + 1, cy + 5, accent);
            }
            case BOMB -> drawOneBomb(g, cx - 5, cy - 7, true, false);
            case FUZE -> {
                g.renderOutline(cx - 4, cy - 4, 8, 8, accent);
                g.fill(cx - 1, cy - 2, cx + 1, cy + 2, c);
                g.fill(cx, cy - 5, cx + 2, cy - 3, c);
            }
            case SIZE_DEC, FLEET_DEC -> g.fill(cx - 5, cy - 1, cx + 5, cy + 1, c);
            case SIZE_INC, FLEET_INC -> {
                g.fill(cx - 5, cy - 1, cx + 5, cy + 1, c);
                g.fill(cx - 1, cy - 5, cx + 1, cy + 5, c);
            }
            case ASSEMBLE -> {
                drawHoiFighterShape(g, cx - 9, cy - 2, accent);
                g.fill(cx + 4, cy - 1, cx + 8, cy + 3, c);
            }
            case EXIT -> {
                g.renderOutline(cx - 5, cy - 4, 8, 9, c);
                g.fill(cx + 1, cy - 1, cx + 6, cy + 1, accent);
                g.fill(cx + 3, cy - 3, cx + 5, cy + 3, accent);
            }
            default -> {}
        }
    }

    private static void drawHelp(GuiGraphics g) {
        String help;
        if (mergePickMode) {
            help = "并入：再点目标中队槽 · ESC取消";
        } else if (selectedAirborne()) {
            CarrierSquadron s = selected();
            String kind = s == null ? "" : CarrierConfig.bombKindLabel(s.bombKind);
            help = "空中 · " + kind + " · 青圆=盘旋 橙虚线=改航 · 右下攻击准心 · ESC退出";
        } else {
            help = "底栏选中队 · 右侧指令（切换挂载/组装飞机等）· ESC退出";
        }
        g.drawString(mc.font, help, 8, 6, 0x90A8B8C0, false);
    }

    public static boolean isOverHud(int mx, int my) {
        return my >= barY;
    }

    public static boolean handleHudClick(int mx, int my) {
        if (my >= barY) {
            for (ActionHit hit : ACTION_HITS) {
                if (mx >= hit.x && mx <= hit.x + hit.w && my >= hit.y && my <= hit.y + hit.h) {
                    onAction(hit.act);
                    return true;
                }
            }
            int slots = Math.max(1, Math.min(CarrierSquadron.MAX, visibleSquads));
            int sw = mc.getWindow().getGuiScaledWidth();
            BarLayout layout = computeBarLayout(sw, visibleActions());
            for (int i = 0; i < slots; i++) {
                int x = layout.slotStartX + i * (SLOT_W + 6);
                int y = barY + 14;
                if (mx >= x && mx <= x + SLOT_W && my >= y && my <= y + SLOT_H) {
                    selectSquad(i + 1);
                    return true;
                }
            }
            return true;
        }
        return false;
    }

    public static int findSquadAtScreen(int mx, int my) {
        int best = -1;
        double bestD = 22 * 22;
        for (var e : squadScreenPos.entrySet()) {
            ScreenPos sp = e.getValue();
            double d = (sp.x - mx) * (sp.x - mx) + (sp.y - 14 - my) * (sp.y - 14 - my);
            if (d < bestD) {
                bestD = d;
                best = e.getKey();
            }
        }
        // 也点单机标 → 选其所属中队
        for (CarrierGhostPlane p : CarrierClientGhosts.sample(0f)) {
            if (p.squadronId <= 0) continue;
            ScreenPos sp = renderScreenPos.get(p.id);
            if (sp == null) continue;
            double d = (sp.x - mx) * (sp.x - mx) + (sp.y - my) * (sp.y - my);
            if (d < bestD) {
                bestD = d;
                best = p.squadronId;
            }
        }
        return best;
    }

    private static void onAction(HudAction act) {
        // 退出不依赖 carrierPos（exit 会清空它）
        if (act == HudAction.EXIT) {
            CarrierTacticalController.exit();
            return;
        }
        BlockPos pos = CarrierTacticalController.carrierPos;
        if (pos == null) return;
        int sq = selectedSquad;
        switch (act) {
            case LAUNCH -> send(pos, CarrierSquadronCommandPacket.Action.LAUNCH, sq);
            case STRIKE -> CarrierTacticalController.fireStrikeAtCrosshair();
            case RECALL -> send(pos, CarrierSquadronCommandPacket.Action.RECALL, sq);
            case ABORT -> send(pos, CarrierSquadronCommandPacket.Action.ABORT, sq);
            case DISBAND -> {
                mergePickMode = false;
                send(pos, CarrierSquadronCommandPacket.Action.DISBAND, sq);
            }
            case MERGE -> mergePickMode = !mergePickMode;
            case BOMB -> {
                mergePickMode = false;
                // value=-1 → 服务端轮换 HE→AP→雷→炮→HE
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_BOMB, sq, 0, 0, 0, 0, -1));
            }
            case FUZE -> {
                mergePickMode = false;
                CarrierSquadron s = selected();
                int next = (s != null && s.isTimedFuze()) ? 0 : 1;
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_FUZE, sq, 0, 0, 0, 0, next));
            }
            case SIZE_DEC -> {
                mergePickMode = false;
                CarrierSquadron s = selected();
                int sz = s != null ? Math.max(1, s.size - 1) : Math.max(1, waveSize - 1);
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_SIZE, sq, 0, 0, 0, 0, sz));
            }
            case SIZE_INC -> {
                mergePickMode = false;
                CarrierSquadron s = selected();
                int sz = s != null ? Math.min(8, s.size + 1) : Math.min(8, waveSize + 1);
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_SIZE, sq, 0, 0, 0, 0, sz));
            }
            case FLEET_DEC -> {
                mergePickMode = false;
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_ASSEMBLE, 1, 0, 0, 0, 0,
                        Math.max(1, assembleTarget - 1)));
            }
            case FLEET_INC -> {
                mergePickMode = false;
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.SET_ASSEMBLE, 1, 0, 0, 0, 0,
                        Math.min(8, assembleTarget + 1)));
            }
            case ASSEMBLE -> {
                mergePickMode = false;
                RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(
                        pos, CarrierSquadronCommandPacket.Action.START_ASSEMBLE, 1));
            }
            default -> {}
        }
    }

    private static void send(BlockPos pos, CarrierSquadronCommandPacket.Action action, int sq) {
        RadarAddonNetwork.INSTANCE.sendToServer(new CarrierSquadronCommandPacket(pos, action, sq));
    }

    private enum HudAction {
        LAUNCH("起飞", "起飞"),
        STRIKE("攻击准心目标点", "攻击准心"),
        RECALL("召回", "召回返航"),
        ABORT("中止", "中止攻击"),
        DISBAND("解散", "解散中队"),
        MERGE("并入", "并入中队"),
        BOMB("切换挂载", "切换挂载"),
        FUZE("切换引信", "切换引信"),
        SIZE_DEC("减少中队内飞机数量", "减少中队内飞机数量"),
        SIZE_INC("增加中队内飞机数量", "增加中队内飞机数量"),
        FLEET_DEC("减少组装目标架数", "减少组装目标"),
        FLEET_INC("增加组装目标架数", "增加组装目标"),
        ASSEMBLE("组装飞机", "组装飞机"),
        EXIT("退出", "退出俯视");

        final String label;
        final String shortLabel;

        HudAction(String label, String shortLabel) {
            this.label = label;
            this.shortLabel = shortLabel;
        }
    }

    public record ScreenPos(int x, int y) {}

    private record ToastLine(String text, long until) {}

    private record ActionHit(HudAction act, int x, int y, int w, int h) {}

    private record BarLayout(int slotStartX, int actLeft, int split, int actPanelW) {}
}
