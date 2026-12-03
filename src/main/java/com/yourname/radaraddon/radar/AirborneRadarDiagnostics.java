package com.yourname.radaraddon.radar;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
import com.yourname.radaraddon.menu.AirborneRadarMenu;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.sensor.RadarDetectionTrace;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;
import java.util.UUID;

/**
 * One opt-in, short-lived server diagnostic. Observes the normal query and packet paths;
 * it never scans, loads a chunk, changes a radar, or sends a radar-data packet itself.
 */
public final class AirborneRadarDiagnostics {
    private static final int DURATION_TICKS = 20 * 20;
    private static AirborneRadarBlockEntity radar;
    private static ServerLevel level;
    private static MinecraftServer server;
    private static UUID owner;
    private static RadarDetectionTrace trace;
    private static long expiresAt;
    private static long nextReportAt;
    private static long packetTick = -1L;
    private static int trackAge = -1;
    private static int trackState = -1;
    private static float trackQuality;

    private AirborneRadarDiagnostics() {}

    public static int start(CommandSourceStack source, long targetId) throws CommandSyntaxException {
        if (!source.hasPermission(2)) return 0;
        ServerPlayer player = source.getPlayerOrException();
        if (targetId == 0L) {
            source.sendFailure(Component.literal("[RADAR] 目标 ID 0 是干扰背景，不是可追踪目标。"));
            return 0;
        }
        AirborneRadarBlockEntity selected = resolve(player);
        if (selected == null || !(selected.getLevel() instanceof ServerLevel selectedLevel)
                || !VS2ReflectionHelper.isLiveMinecraftLevel(selectedLevel) || selectedLevel.getServer() == null) {
            source.sendFailure(Component.literal("[RADAR] 请先打开机载雷达控制台，或保持该机的头显雷达画面。"));
            return 0;
        }
        if (owner != null) tellOwner("[RADAR] trace 已被新的主动诊断替换。");
        clear();
        radar = selected;
        level = selectedLevel;
        server = selectedLevel.getServer();
        owner = player.getUUID();
        trace = new RadarDetectionTrace(targetId);
        trace.reset(level.getGameTime());
        trace.reason = "waitingForNormalQuery";
        expiresAt = level.getGameTime() + DURATION_TICKS;
        nextReportAt = level.getGameTime() + 20L;
        source.sendSuccess(() -> Component.literal("[RADAR] trace #" + targetId + " 已开启，持续 20 秒；"
                + "每秒反馈，可用 /radar_airborne status 或 /radar_airborne off。"
                + " console=" + selected.getBlockPos().toShortString()), false);
        return 1;
    }

    /** The held object is the actual loaded shipyard console, not a guessed world coordinate. */
    private static AirborneRadarBlockEntity resolve(ServerPlayer player) {
        AirborneRadarBlockEntity held = AirborneRadarBlockEntity.heldFor(player.getUUID());
        if (held != null && !held.isRemoved() && held.getLevel() instanceof ServerLevel) return held;
        if (player.containerMenu instanceof AirborneRadarMenu menu
                && ExistingBlockEntities.get(player.serverLevel(), menu.getBlockPos()) instanceof AirborneRadarBlockEntity found
                && !found.isRemoved()) return found;
        return null;
    }

    /** Called only while building the radar's existing normal query. Disabled cost is one comparison. */
    public static RadarDetectionTrace beginQuery(AirborneRadarBlockEntity be, ServerLevel sl) {
        if (!active(be, sl)) return null;
        trace.reset(sl.getGameTime());
        trackAge = trackState = -1;
        trackQuality = 0f;
        return trace;
    }

    /** Called after normal contact memory/type filtering, never by a second diagnostic scan. */
    public static void afterScan(AirborneRadarBlockEntity be, ServerLevel sl) {
        if (!active(be, sl)) return;
        trace.tracked = false;
        trackAge = trackState = -1;
        trackQuality = 0f;
        for (AirborneRadarTarget target : be.getSearchResults()) {
            if (target == null || target.shipId() != trace.targetId) continue;
            trace.tracked = true;
            trackAge = target.memoryAge();
            trackState = target.trackState();
            trackQuality = target.quality();
            break;
        }
        trace.stage = "track";
    }

    /**
     * Observe the packet actually selected for sending (including scope/slim fallbacks).
     * "sent" means it occurs in an encoded payload, not a client receipt acknowledgement.
     */
    public static void afterPacket(AirborneRadarBlockEntity be, ServerLevel sl, AirborneRadarDataPacket packet) {
        if (!active(be, sl) || packet == null) return;
        long now = sl.getGameTime();
        if (packetTick != now) trace.sent = false;
        packetTick = now;
        int written = 0;
        if (packet.targets != null) for (AirborneRadarTarget target : packet.targets) {
            if (target == null || target.pos() == null || target.vel() == null) continue;
            if (written++ >= 96) break;
            if (target.shipId() == trace.targetId) {
                trace.sent = true;
                break;
            }
        }
        trace.stage = "packet";
    }

    private static boolean active(AirborneRadarBlockEntity be, ServerLevel sl) {
        if (radar != be || trace == null || level != sl) return false;
        if (be.isRemoved() || be.getLevel() != sl || sl.getGameTime() >= expiresAt) {
            clear();
            return false;
        }
        return true;
    }

    /** Runs once at END server tick. An inactive diagnostic has no player/world lookups. */
    public static void tick() {
        if (owner == null || trace == null) return;
        ServerPlayer player = server != null ? server.getPlayerList().getPlayer(owner) : null;
        if (player == null || !player.hasPermissions(2) || radar == null || radar.isRemoved()
                || level == null || radar.getLevel() != level) {
            clear();
            return;
        }
        long now = level.getGameTime();
        if (now >= expiresAt) {
            player.sendSystemMessage(Component.literal("[RADAR] trace 20 秒已结束。"));
            clear();
        } else if (now >= nextReportAt) {
            player.sendSystemMessage(Component.literal(summary()));
            nextReportAt = now + 20L;
        }
    }

    public static int status(CommandSourceStack source) {
        if (!source.hasPermission(2)) return 0;
        tick();
        String text = trace == null ? "[RADAR] trace 未开启。" : summary();
        source.sendSuccess(() -> Component.literal(text), false);
        return trace == null ? 0 : 1;
    }

    public static int stop(CommandSourceStack source) {
        if (!source.hasPermission(2)) return 0;
        if (trace != null) tellOwner("[RADAR] trace 已关闭。");
        clear();
        source.sendSuccess(() -> Component.literal("[RADAR] trace 已关闭。"), false);
        return 1;
    }

    public static void logout(UUID id) {
        if (owner != null && owner.equals(id)) clear();
    }

    public static void clear() {
        radar = null;
        level = null;
        server = null;
        owner = null;
        trace = null;
        expiresAt = nextReportAt = 0L;
        packetTick = -1L;
        trackAge = trackState = -1;
        trackQuality = 0f;
    }

    private static void tellOwner(String text) {
        if (server == null || owner == null) return;
        ServerPlayer player = server.getPlayerList().getPlayer(owner);
        if (player != null) player.sendSystemMessage(Component.literal(text));
    }

    private static String summary() {
        long now = level.getGameTime();
        return String.format(Locale.ROOT,
                "[RADAR] %s power=%s RF=%s mode=%s queryAge=%dt packetAge=%dt state=%d age=%d q=%.2f %s",
                radar.getRadarProfile().name, radar.isPowered(), radar.isRfReady(), radar.getMode(),
                Math.max(0L, now - trace.worldTick), packetTick < 0L ? -1L : Math.max(0L, now - packetTick),
                trackState, trackAge, trackQuality, trace.summary());
    }
}
