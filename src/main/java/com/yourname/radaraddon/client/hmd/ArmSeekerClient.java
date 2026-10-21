package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.ArmSeekerActionPacket;
import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 飞行员反辐射导引头（10-21，参照战争雷霆）：选中反辐射挂架时，大圆 = 导引头视场（挂架光轴），
 * 菱形 = 视场里正在辐射的源（S 搜索 / T 火控 / A 机载 / J 干扰，没有距离），方框 = 已锁定（K 锁定 / 再按换下一个），
 * 关机记忆时方框停在最后测得的方向、显示 MEM。数据全由服务端 {@code ArmPilotLock} 给出。
 * 必须独立顶层类（HUD 每帧走到），禁止内部 record。
 */
public final class ArmSeekerClient {
    private static final int POLL_EVERY = 5;
    private static final int FRESH_TICKS = 20;
    private static final double PIN = 200.0;
    private static final String[] LETTERS = {"S", "T", "A", "J"};

    private static ArmSeekerHudPacket last;
    private static long lastTick = Long.MIN_VALUE / 4;
    private static long lastPollTick = Long.MIN_VALUE / 4;

    private ArmSeekerClient() {}

    public static void accept(ArmSeekerHudPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        last = pkt;
        lastTick = mc.level != null ? mc.level.getGameTime() : 0L;
    }

    /** K：选中的是已装弹的反辐射挂架就发锁定请求并返回 true，否则交回原来的"标记照射源"。 */
    public static boolean lockKey(BlockPos seat) {
        AirbornePylonSnap p = armPylon(seat);
        if (p == null) return false;
        ExtNetwork.sendToServer(new ArmSeekerActionPacket(seat, p.pos(), ArmSeekerActionPacket.LOCK));
        return true;
    }

    public static void tickAndDraw(GuiGraphics g, Font font, Minecraft mc, BlockPos seat,
                                   @Nullable SensorFeedCache.AirborneFeed feed, float alpha, boolean draw) {
        AirbornePylonSnap p = armPylon(seat);
        if (p == null || mc.level == null) return;
        long gt = mc.level.getGameTime();
        if (gt - lastPollTick >= POLL_EVERY || gt < lastPollTick) {
            lastPollTick = gt;
            ExtNetwork.sendToServer(new ArmSeekerActionPacket(seat, p.pos(), ArmSeekerActionPacket.POLL));
        }
        if (!draw) return;
        ArmSeekerHudPacket s = last;
        boolean fresh = s != null && gt - lastTick <= FRESH_TICKS && gt >= lastTick && s.rack.equals(p.pos());

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Vec3 own = ownPos(mc, seat, feed);
        int phos = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
        int amber = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
        int red = HmdSymbology.withAlpha(HmdSymbology.MISSILE, alpha);

        int rcx = sw / 2, rcy = sh / 2;
        if (fresh) {
            int[] c = HudWorldProjector.projectOnScreen(mc, own.add(new Vec3(s.ax, s.ay, s.az).scale(PIN)), sw, sh);
            if (c != null) {
                rcx = c[0];
                rcy = c[1];
            }
        }
        int r = coneRadiusPx(com.yourname.radaraddon.guidance.ArmSeeker.CUED_HALF_CONE_DEG, sh);
        HmdSymbology.drawHudRing(g, rcx, rcy, r, phos);

        String head;
        if (!fresh) {
            head = "ARM ---";
        } else {
            for (int i = 0; i < s.count(); i++) {
                Vec3 d = new Vec3(s.dirs[i * 3], s.dirs[i * 3 + 1], s.dirs[i * 3 + 2]);
                int[] at = HudWorldProjector.projectOnScreen(mc, own.add(d.scale(PIN)), sw, sh);
                if (at == null) continue;
                diamond(g, at[0], at[1], 4, phos);
                HmdSymbology.text(g, font, letter(s.kinds[i]), at[0] + 6, at[1] - 4, phos);
            }
            if (s.state != 0) {
                int col = s.state == 1 ? red : amber;
                Vec3 d = new Vec3(s.lx, s.ly, s.lz);
                int[] at = d.lengthSqr() > 1e-6 ? HudWorldProjector.projectOnScreen(mc, own.add(d.scale(PIN)), sw, sh) : null;
                if (at != null) {
                    diamond(g, at[0], at[1], 4, col);
                    box(g, at[0], at[1], 8, col);
                    HmdSymbology.textCentered(g, font, letter((byte) s.lockKind), at[0], at[1] - 18, col);
                }
                head = s.state == 1 ? "ARM LOCK " + letter((byte) s.lockKind) : "ARM MEM " + letter((byte) s.lockKind);
            } else {
                head = s.count() > 0 ? "ARM " + s.count() + " EMIT · K 锁定" : "ARM NO EMIT";
            }
        }
        int hc = fresh && s.state == 1 ? red : (fresh && s.state == 2 ? amber : phos);
        HmdSymbology.textCentered(g, font, head, rcx, rcy - r - 10, hc);
    }

    @Nullable
    private static AirbornePylonSnap armPylon(BlockPos seat) {
        if (seat == null) return null;
        AirbornePylonSnap p = HudRadarScope.selectedPylon(seat);
        if (p == null || !p.loaded() || p.pos() == null || !LaserPodRackScan.isArmKind(p.kind())) return null;
        return p;
    }

    private static String letter(byte kind) {
        return kind >= 0 && kind < LETTERS.length ? LETTERS[kind] : "?";
    }

    private static Vec3 ownPos(Minecraft mc, BlockPos seat, @Nullable SensorFeedCache.AirborneFeed feed) {
        if (feed != null && feed.radarPos != null && feed.radarPos.lengthSqr() > 1) return feed.radarPos;
        return AirborneHmdHud.radarWorldPos(mc.level, seat);
    }

    private static void diamond(GuiGraphics g, int x, int y, int r, int col) {
        HmdSymbology.line(g, x, y - r, x + r, y, col);
        HmdSymbology.line(g, x + r, y, x, y + r, col);
        HmdSymbology.line(g, x, y + r, x - r, y, col);
        HmdSymbology.line(g, x - r, y, x, y - r, col);
    }

    private static void box(GuiGraphics g, int x, int y, int r, int col) {
        HmdSymbology.line(g, x - r, y - r, x + r, y - r, col);
        HmdSymbology.line(g, x + r, y - r, x + r, y + r, col);
        HmdSymbology.line(g, x + r, y + r, x - r, y + r, col);
        HmdSymbology.line(g, x - r, y + r, x - r, y - r, col);
    }

    /** 与 AamWarmupClient 同一换算：半锥角 → 屏幕像素半径。 */
    private static int coneRadiusPx(double halfConeDeg, int sh) {
        double vfov = HudWorldProjector.worldFovDeg();
        if (vfov < 10.0) vfov = 70.0;
        double t = Math.tan(Math.toRadians(halfConeDeg)) / Math.tan(Math.toRadians(vfov * 0.5));
        int r = (int) Math.round(t * (sh * 0.5));
        return Mth.clamp(r, 18, Math.max(28, sh / 2 - 8));
    }
}
