package com.yourname.radaraddon.client.console;

import com.yourname.radaraddon.console.ConsoleCable;
import com.yourname.radaraddon.console.ConsoleCableEnd;
import com.yourname.radaraddon.console.ConsoleCablePath;
import com.yourname.radaraddon.console.ConsoleCables;
import com.yourname.radaraddon.console.ConsoleCoreBlockEntity;
import com.yourname.radaraddon.console.ConsoleCorePorts;
import com.yourname.radaraddon.console.ConsoleFeedbackPacket;
import com.yourname.radaraddon.console.ConsolePanelBlockEntity;
import com.yourname.radaraddon.console.ConsolePart;
import com.yourname.radaraddon.console.ConsolePartsContent;
import com.yourname.radaraddon.console.ConsolePort;
import com.yourname.radaraddon.console.ConsolePortLookup;
import com.yourname.radaraddon.console.ConsoleSignal;
import com.yourname.radaraddon.console.ConsoleWorld;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 接线的客户端状态（TK-007 §3.4 "端口高亮 + HUD 显示 名称 · 方向 · 类型 · 当前值"）：
 * 已选端口 A 以服务端反馈为准（{@code SELECTED} 才记下，其余反馈清掉）；悬停端口每 tick 从准星算；
 * 剪线钳悬停线缆按客户端自己的射线求交高亮（只是提示，服务端自己再算一次）。客户端不求值。
 */
public final class ConsoleClientCable {

    private record Pending(BlockPos core, ConsoleCableEnd end, long expiresMs) {}

    @Nullable private static Pending pending;
    @Nullable private static ConsolePortLookup.Hit hover;
    @Nullable private static BlockPos lastClickCore;
    @Nullable private static ConsoleCableEnd lastClickEnd;
    @Nullable private static ConsoleCable hoverCable;
    @Nullable private static BlockPos hoverCableCore;
    private static int feedbackCode = -1;
    private static long feedbackUntilMs;
    private static String feedbackArg = "";
    /** 收到过包 3 的核心（剪线钳射线用），BE 没了就剔除 */
    private static final Set<BlockPos> CORES = new LinkedHashSet<>();

    private ConsoleClientCable() {}

    public static void reset() {
        pending = null;
        hover = null;
        lastClickCore = null;
        lastClickEnd = null;
        hoverCable = null;
        hoverCableCore = null;
        feedbackCode = -1;
        CORES.clear();
        ConsoleCableRenderer.clearCache();
        ConsoleFcDisplayCache.clear();
    }

    public static void noteCore(BlockPos core) {
        CORES.add(core.immutable());
    }

    // ------------------------------------------------------------------ 点击 / 反馈

    /** 线缆物品在客户端点到面板/核心：记下候选端口，等服务端 SELECTED 确认。 */
    public static void noteClick(Level level, BlockPos pos, @Nullable Direction side, Vec3 loc) {
        ConsolePortLookup.Hit h = ConsolePortLookup.hit(level, pos, side,
                loc.x - pos.getX(), loc.y - pos.getY(), loc.z - pos.getZ());
        if (h == null || h.core() == null) {
            lastClickCore = null;
            lastClickEnd = null;
            return;
        }
        lastClickCore = h.core();
        lastClickEnd = h.port().end();
    }

    public static void onFeedback(ConsoleFeedbackPacket p) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        if (p.code() == ConsoleFeedbackPacket.SELECTED) {
            pending = lastClickCore == null || lastClickEnd == null ? null
                    : new Pending(lastClickCore, lastClickEnd, now + ConsoleCables.SELECT_TIMEOUT_MS);
        } else {
            pending = null;
        }
        feedbackCode = p.code();
        feedbackArg = p.arg();
        feedbackUntilMs = now + 2500L;
        if (mc.player != null) {
            Component msg = message(p.code(), p.arg());
            mc.player.displayClientMessage(msg, true);
            if (ConsoleFeedbackPacket.isError(p.code())) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0f, 0.5f));
            } else if (p.code() == ConsoleFeedbackPacket.CUT) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SHEEP_SHEAR, 1.2f, 0.6f));
            } else {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.ITEM_PICKUP,
                        p.code() == ConsoleFeedbackPacket.CONNECTED ? 1.3f : 1.0f, 0.5f));
            }
        }
    }

    static Component message(int code, String arg) {
        String key = ConsoleFeedbackPacket.langKey(code);
        switch (code) {
            case ConsoleFeedbackPacket.SELECTED:
                return Component.translatable(key, Component.translatable(arg));
            case ConsoleFeedbackPacket.CONNECTED:
            case ConsoleFeedbackPacket.CUT:
            case ConsoleFeedbackPacket.TEMPLATE_SPACE:
                return Component.translatable(key, arg);
            case ConsoleFeedbackPacket.BUILT:
            case ConsoleFeedbackPacket.WIRED:
            case ConsoleFeedbackPacket.REPAIRED:
            case ConsoleFeedbackPacket.PASTED:
            case ConsoleFeedbackPacket.RECORDED:
            case ConsoleFeedbackPacket.LAYOUT_SAVED: {
                // D6：arg = 方块,部件,线,跳过（记录：方块,部件,线,椅子）
                String[] n = arg.split(",", -1);
                Object[] a = new Object[4];
                for (int i = 0; i < 4; i++) a[i] = i < n.length ? n[i] : "0";
                return Component.translatable(key, a);
            }
            default:
                return Component.translatable(key);
        }
    }

    // ------------------------------------------------------------------ 每 tick：悬停

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        hover = null;
        hoverCable = null;
        hoverCableCore = null;
        if (mc.player == null || mc.level == null) {
            pending = null;
            return;
        }
        long now = System.currentTimeMillis();
        if (pending != null && pending.expiresMs < now) pending = null;
        boolean cable = mc.player.getMainHandItem().is(ConsolePartsContent.CABLE);
        boolean cutter = mc.player.getMainHandItem().is(ConsolePartsContent.CUTTER);
        if (!cable && !cutter) return;
        if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK) {
            Vec3 loc = bhr.getLocation();
            BlockPos p = bhr.getBlockPos();
            hover = ConsolePortLookup.hit(mc.level, p, bhr.getDirection(), loc.x - p.getX(), loc.y - p.getY(), loc.z - p.getZ());
        }
        if (cutter && hover == null) hoverCableRay(mc);
    }

    /** 剪线钳：相机视线与附近核心的线缆求交（只做高亮）。 */
    private static void hoverCableRay(Minecraft mc) {
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 look = mc.player.getViewVector(1f);
        double best = Double.NaN;
        for (Iterator<BlockPos> it = CORES.iterator(); it.hasNext(); ) {
            BlockPos cp = it.next();
            ConsoleCoreBlockEntity core = ConsoleWorld.core(mc.level, cp);
            if (core == null) {
                it.remove();
                continue;
            }
            ConsoleCableRenderer.Cached cached = ConsoleCableRenderer.cached(cp);
            if (cached == null) continue;
            if (eye.distanceToSqr(com.yourname.radaraddon.client.display.SensorDisplayRenderer.blockWorldCenter(mc.level, cp))
                    > (ConsoleCables.MAX_REACH + 64) * (ConsoleCables.MAX_REACH + 64)) continue;
            for (int i = 0; i < cached.cables.size(); i++) {
                // A3：背面走线与正面接线示意都能点中（与服务端 ConsoleCables.cutRay 同规）
                double t = rayHit(mc, cp, cached.paths.get(i), eye, look);
                double tg = rayHit(mc, cp, cached.ghosts.get(i), eye, look);
                if (Double.isNaN(t) || (!Double.isNaN(tg) && tg < t)) t = tg;
                if (!Double.isNaN(t) && (Double.isNaN(best) || t < best)) {
                    best = t;
                    hoverCable = cached.cables.get(i);
                    hoverCableCore = cp;
                }
            }
        }
    }

    private static double rayHit(Minecraft mc, BlockPos core, double[] local, Vec3 eye, Vec3 look) {
        double[] world = ConsoleCableRenderer.toWorld(mc.level, core, local);
        if (world == null) return Double.NaN;
        return ConsoleCablePath.rayHit(world, eye.x, eye.y, eye.z, look.x, look.y, look.z, ConsoleCables.MAX_REACH);
    }

    // ------------------------------------------------------------------ 查询（渲染用）

    /** 接线模式（正面显示半透明接线示意）：任一只手拿着线缆或剪线钳；坐在席位上接线同样以手持为准。 */
    public static boolean wiringMode() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        return holdsTool(mc.player.getMainHandItem()) || holdsTool(mc.player.getOffhandItem());
    }

    private static boolean holdsTool(net.minecraft.world.item.ItemStack s) {
        return s.is(ConsolePartsContent.CABLE) || s.is(ConsolePartsContent.CUTTER);
    }

    public static boolean isPending(BlockPos core, ConsoleCableEnd end) {
        return pending != null && pending.core.equals(core) && pending.end.equals(end);
    }

    @Nullable
    public static ConsoleCableEnd pendingEnd(BlockPos core) {
        return pending != null && pending.core.equals(core) ? pending.end : null;
    }

    @Nullable
    public static ConsoleCableEnd hoverEnd(BlockPos core) {
        return hover != null && core.equals(hover.core()) ? hover.port().end() : null;
    }

    @Nullable
    public static ConsoleCable hoverCable(BlockPos core) {
        return hoverCable != null && core.equals(hoverCableCore) ? hoverCable : null;
    }

    // ------------------------------------------------------------------ HUD

    public static void drawHud(GuiGraphics g, int w, int h) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;
        int y = h / 2 + 10;
        if (hover != null) {
            ConsolePort p = hover.port();
            String line1 = Component.translatable(p.labelKey()).getString();
            String line2 = (p.output() ? "OUT" : "IN") + " · " + p.type().code + " · " + value(mc.level, hover);
            g.drawCenteredString(mc.font, line1, w / 2, y, 0xFFE8E4D0);
            g.drawCenteredString(mc.font, line2, w / 2, y + 10, hover.core() == null ? 0xFFC4392C : colour(p.type()));
            if (hover.core() == null) {
                g.drawCenteredString(mc.font, Component.translatable("console.err.no_core").getString(), w / 2, y + 20, 0xFFC4392C);
            }
            y += 32;
        } else if (hoverCable != null) {
            g.drawCenteredString(mc.font, Component.translatable("console.radaraddon.hud_cut",
                    hoverCable.type().code).getString(), w / 2, y, colour(hoverCable.type()));
            y += 12;
        }
        if (pending != null) {
            g.drawCenteredString(mc.font, Component.translatable("console.radaraddon.hud_pending",
                    pendingLabel(mc.level)).getString(), w / 2, y, 0xFFFFAA30);
        }
    }

    private static String pendingLabel(Level level) {
        if (pending == null) return "";
        ConsolePort p = ConsolePortLookup.resolve(level, pending.core, pending.end);
        return p == null ? pending.end.port() : Component.translatable(p.labelKey()).getString();
    }

    /** 当前值：部件读同步状态；核心端口第一期没有同步值（D3b）→ "—"。 */
    static String value(Level level, ConsolePortLookup.Hit h) {
        ConsolePort p = h.port();
        if (p.end().core()) return "—";
        ConsolePanelBlockEntity panel = ConsoleWorld.panel(level, h.block());
        ConsolePart part = panel == null ? null : panel.parts().anchored(p.end().code());
        if (part == null) return "—";
        float v = part.type.read(part.state, p.id());
        switch (p.type()) {
            case B: return v != 0 ? "ON" : "OFF";
            case N: return String.format(Locale.ROOT, Math.abs(v) >= 100 ? "%.0f" : "%.2f", v);
            case E: return "·";
            case V: {
                int k = Math.round(v);
                return k == ConsoleCorePorts.VIDEO_PPI ? "PPI" : k == ConsoleCorePorts.VIDEO_A ? "A" : k == ConsoleCorePorts.VIDEO_B ? "B" : k == ConsoleCorePorts.VIDEO_E ? "E" : k == ConsoleCorePorts.VIDEO_FC ? "FC" : "—";
            }
            default: return "—";
        }
    }

    static int colour(ConsoleSignal s) {
        return s == ConsoleSignal.V ? 0xFFE0902A : (0xFF000000 | brighten(s.body));
    }

    private static int brighten(int argb) {
        int r = Math.min(255, ((argb >> 16) & 255) + 60), g = Math.min(255, ((argb >> 8) & 255) + 60), b = Math.min(255, (argb & 255) + 60);
        return (r << 16) | (g << 8) | b;
    }

    public static int lastFeedbackCode() {
        return System.currentTimeMillis() < feedbackUntilMs ? feedbackCode : -1;
    }

    public static String lastFeedbackArg() {
        return feedbackArg;
    }
}
