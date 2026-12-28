package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.client.display.SensorFeedCache;
import com.yourname.radaraddon.network.AirbornePylonSnap;
import com.yourname.radaraddon.network.ArmSeekerActionPacket;
import com.yourname.radaraddon.network.ArmSeekerHudPacket;
import com.yourname.radaraddon.network.ExtNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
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
@Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ArmSeekerClient {
    private static final ArmSeekerHudPacket[] flights = new ArmSeekerHudPacket[ArmSeekerHudPacket.MAX_FLIGHTS];
    private static final long[] received = new long[flights.length];
    private static long lastAlert = Long.MIN_VALUE / 4;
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
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        if ((pkt.flags & ArmSeekerHudPacket.ALERT) != 0 && (now < lastAlert || now - lastAlert >= 8)) {
            lastAlert = now;
            var tone = SoundEvents.NOTE_BLOCK_BIT.value();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(tone, 1.40f, 0.48f));
            mc.getSoundManager().playDelayed(SimpleSoundInstance.forUI(tone, 0.78f, 0.40f), 3);
        }
        if (pkt.flight == 0) {
            last = pkt;
            lastTick = now;
            return;
        }
        int slot = -1;
        for (int i = 0; i < flights.length; ++i) {
            if (flights[i] != null && flights[i].flight == pkt.flight) {
                slot = i;
                break;
            }
            if (flights[i] == null && slot < 0) slot = i;
        }
        if (slot < 0) {
            slot = 0;
            for (int i = 1; i < received.length; ++i) if (received[i] < received[slot]) slot = i;
        }
        if ((pkt.flags & ArmSeekerHudPacket.ENDED) != 0) {
            if (flights[slot] != null && flights[slot].flight == pkt.flight) flights[slot] = null;
            return;
        }
        flights[slot] = pkt;
        received[slot] = now;
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { reset(); }

    @SubscribeEvent
    public static void worldGone(net.minecraftforge.event.level.LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) reset();
    }

    private static void reset() {
        last = null;
        java.util.Arrays.fill(flights, null);
        lastTick = lastPollTick = lastAlert = Long.MIN_VALUE / 4;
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
        if (seat == null || mc.level == null) return;
        long gt = mc.level.getGameTime();
        if (p != null && (gt - lastPollTick >= POLL_EVERY || gt < lastPollTick)) {
            lastPollTick = gt;
            ExtNetwork.sendToServer(new ArmSeekerActionPacket(seat, p.pos(), ArmSeekerActionPacket.POLL));
        }
        if (!draw) return;
        ArmSeekerHudPacket s = last;
        boolean fresh = p != null && s != null && gt - lastTick <= FRESH_TICKS && gt >= lastTick
                && seat.equals(s.seat) && s.rack.equals(p.pos());
        boolean flying = false;
        for (int i = 0; i < flights.length; i++) {
            if (flights[i] == null) continue;
            if (gt < received[i] || gt - received[i] > FRESH_TICKS) flights[i] = null;
            else if (seat.equals(flights[i].seat)) flying = true;
        }
        if (p == null && !flying) return;

        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        Vec3 own = ownPos(mc, seat, feed);
        int phos = HmdSymbology.withAlpha(HmdSymbology.PHOS, alpha);
        int amber = HmdSymbology.withAlpha(HmdSymbology.AMBER, alpha);
        int red = HmdSymbology.withAlpha(HmdSymbology.MISSILE, alpha);

        int grey = HmdSymbology.withAlpha((gt / 5) % 2 == 0 ? 0xFF91979B : 0xFF555C60, alpha);
        int row = 0;
        for (int i = 0; flying && i < flights.length; ++i) {
            ArmSeekerHudPacket f = flights[i];
            if (f == null || !seat.equals(f.seat)) continue;
            boolean silent = (f.flags & ArmSeekerHudPacket.SILENT) != 0;
            int col = f.state == 1 ? phos : f.state == 3 ? red : amber;
            String label = "ARM " + (i + 1) + "  " + status(f, gt - received[i]);
            HmdSymbology.text(g, font, label, Math.max(2, Math.min(sw * 2 / 3, sw - font.width(label) - 4)),
                    Math.max(3, Math.min(sh / 3, sh - flights.length * 11 - 3)) + 11 * row++, col);
            Vec3 d = new Vec3(f.lx, f.ly, f.lz);
            if (d.lengthSqr() < 1e-6) continue;
            int[] at = HudWorldProjector.projectOnScreen(mc, own.add(d.scale(PIN)), sw, sh);
            if (at != null) {
                diamond(g, at[0], at[1], 7, silent ? grey : col);
                if (silent) HmdSymbology.text(g, font, "OFF", at[0] + 10, at[1] - 4, grey);
            }
        }
        if (p == null) return;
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
            int live = 0;
            for (int i = 0; i < s.count(); i++) {
                boolean off = (s.kinds[i] & ArmSeekerHudPacket.OFF_KIND) != 0;
                if (!off) live++;
                Vec3 d = new Vec3(s.dirs[i * 3], s.dirs[i * 3 + 1], s.dirs[i * 3 + 2]);
                int[] at = HudWorldProjector.projectOnScreen(mc, own.add(d.scale(PIN)), sw, sh);
                if (at == null) continue;
                diamond(g, at[0], at[1], off ? 7 : 4, off ? grey : phos);
                HmdSymbology.text(g, font, off ? "OFF" : letter(s.kinds[i]), at[0] + (off ? 10 : 6),
                        at[1] - 4, off ? grey : phos);
            }
            if (s.state != 0) {
                boolean off = (s.flags & ArmSeekerHudPacket.SILENT) != 0;
                int col = off ? grey : s.state == 1 ? red : amber;
                Vec3 d = new Vec3(s.lx, s.ly, s.lz);
                int[] at = d.lengthSqr() > 1e-6 ? HudWorldProjector.projectOnScreen(mc, own.add(d.scale(PIN)), sw, sh) : null;
                if (at != null) {
                    diamond(g, at[0], at[1], off ? 7 : 4, col);
                    if (off) HmdSymbology.text(g, font, "OFF", at[0] + 10, at[1] - 4, col);
                    else box(g, at[0], at[1], 8, col);
                    HmdSymbology.textCentered(g, font, letter((byte) s.lockKind), at[0], at[1] - 18, col);
                }
                head = "ARM " + status(s, gt - lastTick) + " " + letter((byte) s.lockKind);
            } else {
                head = live > 0 ? "ARM AUTO · " + live + " EMIT" : "ARM NO EMIT";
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

    static String status(ArmSeekerHudPacket s, long elapsed) {
        if (s.state == 3) return "LOST";
        if (s.state == 1) return (s.flags & ArmSeekerHudPacket.RELOCK) != 0 ? "RE-LOCK" : "LOCK";
        if (s.state == 0) return "AUTO";
        String state = (s.flags & ArmSeekerHudPacket.COMMIT) != 0 ? "COMMIT"
                : "MEM " + ((Math.max(0, s.remaining - elapsed) + 19) / 20) + "s";
        return (s.flags & ArmSeekerHudPacket.SILENT) != 0 ? state + " OFF" : state;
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
