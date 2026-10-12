package com.yourname.radaraddon.client;

import com.yourname.radaraddon.airstrike.Squadron;
import com.yourname.radaraddon.airstrike.Waypoint;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.network.TakeoffPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

import java.util.*;

/**
 * RTS模式HUD覆盖层——雷达图+航点连线+中队UI
 *
 * 借鉴MC RTS Carrier：
 * - 航点连线：选中中队的航点用虚线连接
 * - 航点标记：黄色小方块+序号
 * - 雷达图：飞机方块+方向线+航点
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/client/RtsHudRenderer.java
 */
@OnlyIn(Dist.CLIENT)
public class RtsHudRenderer {

    private static final Minecraft mc = Minecraft.getInstance();

    // ── 状态 ──
    public static boolean rtsModeActive = false;
    public static net.minecraft.world.phys.Vec3 cameraPos = net.minecraft.world.phys.Vec3.ZERO;
    public static float cameraYaw = 0;

    public static final List<long[]> scannedTargets = new ArrayList<>();
    public static final List<ClientSquadronData> clientSquadrons = new ArrayList<>();
    public static UUID selectedSquadronId = null;

    // ── 雷达图常量 ──
    private static final int RADAR_SIZE = 400;
    private static final int RADAR_CENTER = RADAR_SIZE / 2;
    private static final int RADAR_X = 20;
    private static final int RADAR_Y = 40;
    private static final float RADAR_RANGE = 500f;

    // 颜色
    private static final int C_BG = 0x88002200;
    private static final int C_GRID = 0x4400AA00;
    private static final int C_BORDER = 0xFF00CC00;
    private static final int C_ENEMY = 0xFFFF3333;
    private static final int C_PLANE = 0xFFFFFFFF;
    private static final int C_PLANE_SEL = 0xFFFFFF00;
    private static final int C_DIR = 0xFF000000;
    private static final int C_WAYPOINT = 0xFFFFD700; // 金色航点
    private static final int C_WAYPOINT_LINE = 0x99FFD700;

    // ── 客户端中队数据 ──

    public static class ClientSquadronData {
        public UUID id;
        public String callsign;
        public Squadron.State state;
        public double centerX, centerY, centerZ;
        public double holdX, holdZ;
        public double orbitAngle;
        public final List<net.minecraft.world.phys.Vec3> planePositions = new ArrayList<>();
        public final List<Float> planeYaws = new ArrayList<>();
        public final List<Boolean> planeVisible = new ArrayList<>();
        public final List<Waypoint> waypoints = new ArrayList<>();

        public boolean isReady() {
            return state == Squadron.State.CRUISING || state == Squadron.State.FORMING_UP;
        }
    }

    // ── 主渲染 ──

    @SubscribeEvent
    public static void onRenderOverlay(RenderGuiOverlayEvent.Post event) {
        if (!rtsModeActive) return;
        if (mc.screen != null && !(mc.screen instanceof net.minecraft.client.gui.screens.ChatScreen)) return;

        GuiGraphics gui = event.getGuiGraphics();
        int screenW = mc.getWindow().getGuiScaledWidth();
        int screenH = mc.getWindow().getGuiScaledHeight();

        drawRadar(gui);
        drawWorldPlanes(gui, screenW, screenH);
        drawPanel(gui, screenW, screenH);
        drawTopBar(gui, screenW);
    }

    // ── 雷达图 ──

    private static void drawRadar(GuiGraphics gui) {
        int x = RADAR_X, y = RADAR_Y;
        gui.fill(x, y, x + RADAR_SIZE, y + RADAR_SIZE, C_BG);

        // 同心圆
        for (int r = 1; r <= 4; r++) {
            int rad = (RADAR_CENTER * r) / 4;
            for (int a = 0; a < 360; a += 5) {
                double rad_ = Math.toRadians(a);
                int px = x + RADAR_CENTER + (int)(Math.cos(rad_)*rad);
                int py = y + RADAR_CENTER + (int)(Math.sin(rad_)*rad);
                gui.fill(px, py, px+1, py+1, C_GRID);
            }
        }
        gui.hLine(x, x + RADAR_SIZE, y + RADAR_CENTER, C_GRID);
        gui.vLine(x + RADAR_CENTER, y, y + RADAR_SIZE, C_GRID);
        gui.renderOutline(x, y, RADAR_SIZE, RADAR_SIZE, C_BORDER);
        gui.drawString(mc.font, "500m", x + RADAR_SIZE - 35, y + 2, 0xFF00CC00, false);

        if (cameraPos == null) return;
        int cx = x + RADAR_CENTER, cy = y + RADAR_CENTER;

        // 敌方Ship
        synchronized (scannedTargets) {
            for (long[] t : scannedTargets) {
                int[] p = toRadar(t[1]/100.0, t[3]/100.0);
                if (p != null) gui.fill(p[0]-3, p[1]-3, p[0]+3, p[1]+3, C_ENEMY);
            }
        }

        // 中队（飞机+航点）
        synchronized (clientSquadrons) {
            for (ClientSquadronData sq : clientSquadrons) {
                boolean sel = sq.id.equals(selectedSquadronId);

                // 航点连线和标记
                if (!sq.waypoints.isEmpty()) {
                    int[] prev = toRadar(sel ? sq.centerX : sq.planePositions.get(0).x,
                            sel ? sq.centerZ : sq.planePositions.get(0).z);
                    int wpIdx = 1;
                    for (Waypoint wp : sq.waypoints) {
                        int[] wpP = toRadar(wp.x, wp.z);
                        if (wpP != null && prev != null) {
                            // 虚线连接
                            drawDashedLine(gui, prev[0], prev[1], wpP[0], wpP[1],
                                    sel ? C_WAYPOINT_LINE : 0x55888888, 4);
                        }
                        if (wpP != null) {
                            // 航点标记（金色方块+序号）
                            int wc = sel ? C_WAYPOINT : 0xFF888888;
                            gui.fill(wpP[0]-4, wpP[1]-4, wpP[0]+4, wpP[1]+4, wc);
                            gui.renderOutline(wpP[0]-4, wpP[1]-4, 8, 8, 0xFFFFFFFF);
                            if (sel) gui.drawString(mc.font, String.valueOf(wpIdx), wpP[0]+5, wpP[1]-8, 0xFFFFFF);
                        }
                        prev = wpP;
                        wpIdx++;
                    }
                }

                // 飞机
                for (int i = 0; i < sq.planePositions.size(); i++) {
                    if (!sq.planeVisible.get(i)) continue;
                    var pos = sq.planePositions.get(i);
                    int[] p = toRadar(pos.x, pos.z);
                    if (p == null) continue;

                    int color = sel ? C_PLANE_SEL : C_PLANE;
                    int s = sel ? 8 : 6;
                    gui.fill(p[0]-s/2, p[1]-s/2, p[0]+s/2, p[1]+s/2, color);

                    // 方向线
                    float yaw = sq.planeYaws.size() > i ? sq.planeYaws.get(i) : 0;
                    double yr = Math.toRadians(yaw);
                    int dx = (int)(Math.cos(yr) * 10);
                    int dy = (int)(Math.sin(yr) * 10);
                    drawLine(gui, p[0], p[1], p[0]+dx, p[1]+dy, C_DIR);
                }

                // 盘旋圈（选中时显示）
                if (sel && sq.state == Squadron.State.CRUISING && sq.waypoints.isEmpty()) {
                    int[] hp = toRadar(sq.holdX, sq.holdZ);
                    if (hp != null) {
                        int r = (int)((Squadron.ORBIT_RADIUS / RADAR_RANGE) * RADAR_CENTER);
                        drawCircle(gui, hp[0], hp[1], r, 0x44FFD700);
                    }
                }
            }
        }
    }

    // ── 世界空间飞机 ──

    private static void drawWorldPlanes(GuiGraphics gui, int screenW, int screenH) {
        if (mc.player == null || cameraPos == null) return;
        synchronized (clientSquadrons) {
            for (ClientSquadronData sq : clientSquadrons) {
                boolean sel = sq.id.equals(selectedSquadronId);

                // 航点线（选中时世界空间也显示）
                if (sel && !sq.waypoints.isEmpty()) {
                    var prev = new net.minecraft.world.phys.Vec3(sq.centerX, sq.centerY, sq.centerZ);
                    for (Waypoint wp : sq.waypoints) {
                        var wpPos = new net.minecraft.world.phys.Vec3(wp.x, wp.y, wp.z);
                        var sp1 = worldToScreen(prev, screenW, screenH);
                        var sp2 = worldToScreen(wpPos, screenW, screenH);
                        if (sp1.z > 0 && sp2.z > 0) {
                            drawDashedLine(gui, (int)sp1.x, (int)sp1.y, (int)sp2.x, (int)sp2.y, C_WAYPOINT_LINE, 6);
                        }
                        // 航点标记
                        if (sp2.z > 0) {
                            gui.fill((int)sp2.x-5, (int)sp2.y-5, (int)sp2.x+5, (int)sp2.y+5, C_WAYPOINT);
                        }
                        prev = wpPos;
                    }
                }

                // 飞机
                for (int i = 0; i < sq.planePositions.size(); i++) {
                    if (!sq.planeVisible.get(i)) continue;
                    var sp = worldToScreen(sq.planePositions.get(i), screenW, screenH);
                    if (sp.z < 0) continue;
                    int sx = (int)sp.x, sy = (int)sp.y;
                    if (sx < -20 || sx > screenW+20 || sy < -20 || sy > screenH+20) continue;

                    int color = sel ? C_PLANE_SEL : C_PLANE;
                    int s = sel ? 10 : 7;
                    gui.fill(sx-s/2, sy-s/2, sx+s/2, sy+s/2, color);
                    if (sel) gui.drawCenteredString(mc.font, sq.callsign+"-"+(i+1), sx, sy-12, C_PLANE_SEL);
                }

                // 标签
                if (!sq.planePositions.isEmpty() && sq.planeVisible.get(0)) {
                    var sp = worldToScreen(
                            new net.minecraft.world.phys.Vec3(sq.centerX, sq.centerY+5, sq.centerZ), screenW, screenH);
                    if (sp.z >= 0) {
                        int c = switch(sq.state){
                            case STANDBY -> 0xFFAAAAAA; case TAKING_OFF -> 0xFFFFAA00;
                            case FORMING_UP -> 0xFF00CCFF; case CRUISING -> 0xFF00FF00;
                            case RETURNING,LANDING -> 0xFF8888FF; default -> 0xFF555555;};
                        String label = sq.callsign + " [" + sq.state.toString().substring(0,3) + "]";
                        if (!sq.waypoints.isEmpty()) label += " WP:" + sq.waypoints.size();
                        gui.drawCenteredString(mc.font, label, (int)sp.x, (int)sp.y-20, c);
                    }
                }
            }
        }
    }

    // ── 右侧面板 ──

    private static final List<TakeoffButton> takeoffButtons = new ArrayList<>();
    private record TakeoffButton(int x, int y, int w, int h, UUID squadronId) {}

    private static void drawPanel(GuiGraphics gui, int screenW, int screenH) {
        int px = screenW - 180, py = 40, pw = 170, ph = screenH - 80;
        gui.fill(px, py, px+pw, py+ph, 0xCC111111);
        gui.renderOutline(px, py, pw, ph, 0xFF666666);
        gui.drawCenteredString(mc.font, "§l中队管理", px+pw/2, py+5, 0xFFFFFF);

        int y = py + 20;
        takeoffButtons.clear();
        synchronized (clientSquadrons) {
            for (ClientSquadronData sq : clientSquadrons) {
                boolean sel = sq.id.equals(selectedSquadronId);
                gui.fill(px+5, y, px+pw-5, y+60, sel ? 0x66333300 : 0x66222222);
                gui.drawString(mc.font, (sel?"§e▶ ":"§7")+sq.callsign, px+10, y+3, 0xFFFFFF);

                String st = switch(sq.state){case STANDBY->"§7待命";case TAKING_OFF->"§6起飞中";
                    case FORMING_UP->"§b编队中";case CRUISING->"§2巡航";
                    case RETURNING->"§9返航";case LANDING->"§5降落";case LOST->"§8失联";};
                if (sq.state == Squadron.State.CRUISING && !sq.waypoints.isEmpty()) {
                    st += " §eWP:" + sq.waypoints.size();
                }
                gui.drawString(mc.font, st, px+10, y+15, 0xFFFFFF);

                int vis=0; for(boolean v:sq.planeVisible) if(v) vis++;
                gui.drawString(mc.font, String.format("飞机:%d/10", vis), px+10, y+28, 0xAAAAAA);
                if (sq.isReady()) gui.drawString(mc.font, "§a✔就绪", px+pw-55, y+3, 0xFFFFFF);

                if (sq.state == Squadron.State.STANDBY) {
                    int bx=px+pw-60, by=y+42;
                    gui.fill(bx, by, bx+50, by+14, 0xFF228822);
                    gui.renderOutline(bx, by, 50, 14, 0xFF44FF44);
                    gui.drawCenteredString(mc.font, "§a起飞", bx+25, by+3, 0xFFFFFF);
                    takeoffButtons.add(new TakeoffButton(bx, by, 50, 14, sq.id));
                }
                y += 65;
            }
        }

        y = Math.max(y, py+ph-70);
        gui.fill(px+5, y, px+pw-5, py+ph-5, 0x66111111);
        gui.drawString(mc.font, "§7操作:", px+10, y+3, 0xFFFFFF);
        gui.drawString(mc.font, "§7左键:选中/起飞", px+10, y+15, 0xCCCCCC);
        gui.drawString(mc.font, "§7右键雷达图:加航点", px+10, y+27, 0xCCCCCC);
        gui.drawString(mc.font, "§7Shift+右键:清除航点", px+10, y+39, 0xCCCCCC);
    }

    // ── 顶部栏 ──

    private static void drawTopBar(GuiGraphics gui, int screenW) {
        gui.fill(0, 0, screenW, 25, 0xCC000000);
        gui.drawCenteredString(mc.font, "§l§aRTS 空袭指挥系统", screenW/2, 6, 0xFFFFFF);
        if (cameraPos != null) gui.drawString(mc.font,
                String.format("§7高度:%.0f|WASD|滚轮|ESC", cameraPos.y), 10, 6, 0xCCCCCC);
        gui.drawString(mc.font, String.format("§7中队:%d/6", clientSquadrons.size()), screenW-80, 6, 0xCCCCCC);
    }

    // ── 点击检测 ──

    public static boolean handleTakeoffClick(int mx, int my) {
        for (TakeoffButton b : takeoffButtons) {
            if (mx>=b.x && mx<=b.x+b.w && my>=b.y && my<=b.y+b.h) {
                RadarAddonNetwork.sendToServer(new TakeoffPacket(b.squadronId));
                return true;
            }
        } return false;
    }

    // ── 数据管理 ──

    public static void updateSquadronData(UUID id, String callsign, Squadron.State state,
                                          double cx, double cy, double cz, double holdX, double holdZ, double orbitAngle,
                                          List<net.minecraft.world.phys.Vec3> positions, List<Float> yaws, List<Boolean> visible,
                                          List<Waypoint> waypoints) {
        synchronized (clientSquadrons) {
            ClientSquadronData d = null;
            for (ClientSquadronData c : clientSquadrons) if (c.id.equals(id)) { d=c; break; }
            if (d == null) { d = new ClientSquadronData(); d.id = id; clientSquadrons.add(d); }
            d.callsign = callsign; d.state = state;
            d.centerX = cx; d.centerY = cy; d.centerZ = cz;
            d.holdX = holdX; d.holdZ = holdZ; d.orbitAngle = orbitAngle;
            d.planePositions.clear(); d.planePositions.addAll(positions);
            d.planeYaws.clear(); d.planeYaws.addAll(yaws);
            d.planeVisible.clear(); d.planeVisible.addAll(visible);
            d.waypoints.clear(); d.waypoints.addAll(waypoints);
        }
    }

    public static void clearSquadronData() {
        synchronized (clientSquadrons) { clientSquadrons.clear(); }
        synchronized (scannedTargets) { scannedTargets.clear(); }
        selectedSquadronId = null;
        takeoffButtons.clear();
    }

    public static void updateScannedTargets(List<long[]> targets) {
        synchronized (scannedTargets) { scannedTargets.clear(); scannedTargets.addAll(targets); }
    }

    public static void selectSquadron(UUID id) {
        selectedSquadronId = id;
        synchronized (clientSquadrons) {
            for (ClientSquadronData c : clientSquadrons) c.id.equals(id);
        }
    }

    // ── 辅助 ──

    private static int[] toRadar(double wx, double wz) {
        float rx = (float)(wx - cameraPos.x), rz = (float)(wz - cameraPos.z);
        float yr = (float)Math.toRadians(-cameraYaw);
        float fx = rx*(float)Math.cos(yr) - rz*(float)Math.sin(yr);
        float fz = rx*(float)Math.sin(yr) + rz*(float)Math.cos(yr);
        if (Math.abs(fx)>RADAR_RANGE || Math.abs(fz)>RADAR_RANGE) return null;
        return new int[]{RADAR_X+RADAR_CENTER-(int)((fx/RADAR_RANGE)*RADAR_CENTER),
                RADAR_Y+RADAR_CENTER-(int)((fz/RADAR_RANGE)*RADAR_CENTER)};
    }

    private static net.minecraft.world.phys.Vec3 worldToScreen(net.minecraft.world.phys.Vec3 wp, int sw, int sh) {
        if (mc.gameRenderer==null) return new net.minecraft.world.phys.Vec3(-999,-999,-1);
        var cam = mc.gameRenderer.getMainCamera();
        var cp = cam.getPosition();
        double dx=wp.x-cp.x, dy=wp.y-cp.y, dz=wp.z-cp.z;
        double yr=Math.toRadians(-cam.getYRot()), pr=Math.toRadians(cam.getXRot());
        double rx=dx*Math.cos(yr)-dz*Math.sin(yr), rz=dx*Math.sin(yr)+dz*Math.cos(yr);
        double ry=dy*Math.cos(pr)+rz*Math.sin(pr), rz2=-dy*Math.sin(pr)+rz*Math.cos(pr);
        if (rz2<=0.1) return new net.minecraft.world.phys.Vec3(-999,-999,-1);
        double fs=Math.tan(Math.toRadians((float)mc.options.fov().get())/2);
        return new net.minecraft.world.phys.Vec3(
                sw/2.0+(rx/(rz2*fs))*(sw/2.0),
                sh/2.0-(ry/(rz2*fs*((double)sw/sh)))*(sh/2.0), rz2);
    }

    private static void drawLine(GuiGraphics gui, int x1, int y1, int x2, int y2, int c) {
        int dx=Math.abs(x2-x1), dy=Math.abs(y2-y1), sx=x1<x2?1:-1, sy=y1<y2?1:-1, err=dx-dy;
        while (true) {
            gui.fill(x1,y1,x1+1,y1+1,c);
            if (x1==x2 && y1==y2) break;
            int e2=2*err; if (e2>-dy) {err-=dy; x1+=sx;} if (e2<dx) {err+=dx; y1+=sy;}
        }
    }

    private static void drawDashedLine(GuiGraphics gui, int x1, int y1, int x2, int y2, int c, int dash) {
        int dx=Math.abs(x2-x1), dy=Math.abs(y2-y1), sx=x1<x2?1:-1, sy=y1<y2?1:-1, err=dx-dy;
        int cnt = 0;
        while (true) {
            if ((cnt / dash) % 2 == 0) gui.fill(x1,y1,x1+1,y1+1,c);
            cnt++;
            if (x1==x2 && y1==y2) break;
            int e2=2*err; if (e2>-dy) {err-=dy; x1+=sx;} if (e2<dx) {err+=dx; y1+=sy;}
        }
    }

    private static void drawCircle(GuiGraphics gui, int cx, int cy, int r, int c) {
        for (int a = 0; a < 360; a += 5) {
            double rad = Math.toRadians(a);
            gui.fill(cx+(int)(Math.cos(rad)*r), cy+(int)(Math.sin(rad)*r),
                    cx+(int)(Math.cos(rad)*r)+1, cy+(int)(Math.sin(rad)*r)+1, c);
        }
    }
}
