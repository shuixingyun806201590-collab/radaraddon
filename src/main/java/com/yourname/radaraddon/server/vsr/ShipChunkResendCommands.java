package com.yourname.radaraddon.server.vsr;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yourname.radaraddon.RadarAddonLog;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.vsr.ShipChunkStats;
import com.yourname.radaraddon.vsr.ShipRenderHealPlan;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * VSR-1 server commands. {@code /radar_vsr resend [radius]} (any player, only to the caller, rate-limited):
 * re-sends nearby ships' non-empty shipyard chunks; the client's {@code /radar_client ship_redraw} issues it as a
 * vanilla command packet. {@code /radar_vsr probe [radius]} (OP): server-side chunk contents and VS watchers per
 * ship chunk, to compare with {@code /radar_client ship_probe}. {@code /radar_vsr auto on|off} (OP): the
 * automatic resend for new ships. Top-level class.
 */
@Mod.EventBusSubscriber(modid = "radaraddon", bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShipChunkResendCommands {
    public static final int DEFAULT_RADIUS = 128;
    public static final int MAX_RADIUS = 512;
    /** Manual resend: chunks per call and minimum ticks between calls per player. */
    static final int MAX_CHUNKS_PER_CALL = 256;
    static final int COOLDOWN_TICKS = 60;
    static final int PROBE_CHAT_LINES = 12;

    private static final Map<UUID, Long> LAST_RESEND = new HashMap<>();

    private ShipChunkResendCommands() {}

    static void clear() {
        LAST_RESEND.clear();
    }

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_vsr")
                .then(Commands.literal("resend")
                        .executes(c -> resend(c, DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(c -> resend(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("probe")
                        .requires(s -> s.hasPermission(2))
                        .executes(c -> probe(c, DEFAULT_RADIUS))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                                .executes(c -> probe(c, IntegerArgumentType.getInteger(c, "radius")))))
                .then(Commands.literal("auto")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.literal("on").executes(c -> auto(c, true)))
                        .then(Commands.literal("off").executes(c -> auto(c, false)))));
    }

    /** Ships in the caller's level whose world box lies within {@code radius} blocks of {@code from}. */
    static List<Object> shipsNear(ServerLevel level, Vec3 from, double radius) {
        List<Object> out = new ArrayList<>();
        for (Object ship : VsPhysics.allShips(level)) {
            if (!VsPhysics.isShipInDimension(level, ship)) continue;
            AABB box = VsPhysics.worldBounds(ship);
            if (box == null) {
                Vec3 c = VsPhysics.worldPos(ship);
                if (c == null) continue;
                box = new AABB(c, c);
            }
            if (ShipRenderHealPlan.withinRadius(from.x, from.y, from.z, box.minX, box.minY, box.minZ,
                    box.maxX, box.maxY, box.maxZ, radius)) out.add(ship);
        }
        return out;
    }

    private static int resend(CommandContext<CommandSourceStack> ctx, int radius) {
        CommandSourceStack src = ctx.getSource();
        ServerPlayer player = src.getPlayer();
        if (player == null) {
            src.sendFailure(Component.literal("[VSR] resend 只发给执行指令的玩家"));
            return 0;
        }
        ServerLevel level = player.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_RESEND.get(player.getUUID());
        if (last != null && now - last >= 0 && now - last < COOLDOWN_TICKS) {
            src.sendFailure(Component.literal("[VSR] resend 冷却中（3 秒）"));
            return 0;
        }
        LAST_RESEND.put(player.getUUID(), now);
        int ships = 0, chunks = 0;
        for (Object ship : shipsNear(level, player.position(), radius)) {
            int budget = MAX_CHUNKS_PER_CALL - chunks;
            if (budget <= 0) break;
            int[] sent = ShipChunkResendServer.resend(level, ship, player, Math.min(budget, ShipRenderHealPlan.MAX_CHUNKS_PER_SHIP));
            ships++;
            chunks += sent[0];
            ShipChunkResendServer.log(VsPhysics.shipId(ship), sent, 0);
        }
        final String msg = "[VSR] 已向你补发 " + ships + " 艘船的 " + chunks + " 个船坞区块（半径 " + radius + "）";
        src.sendSuccess(() -> Component.literal(msg), false);
        return Math.max(1, chunks);
    }

    private static int probe(CommandContext<CommandSourceStack> ctx, int radius) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        ServerPlayer caller = src.getPlayer();
        List<String> lines = new ArrayList<>();
        for (Object ship : shipsNear(level, src.getPosition(), radius)) {
            long id = VsPhysics.shipId(ship);
            long[] active = VsPhysics.activeChunks(ship);
            int nonEmpty = 0, unloaded = 0, callerWatching = 0;
            List<String> detail = new ArrayList<>();
            for (long key : active) {
                int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) {
                    unloaded++;
                    continue;
                }
                int[] stats = ShipChunkStats.of(chunk);
                int sections = stats[0], blocks = stats[1];
                if (sections == 0) continue;
                nonEmpty++;
                List<ServerPlayer> watchers = VsPhysics.playersWatchingShipChunk(level, cx, cz);
                boolean watched = caller != null && watchers.contains(caller);
                if (watched) callerWatching++;
                detail.add("  chunk " + cx + "," + cz + " sections=" + sections + " blocks=" + blocks
                        + " watchers=" + watchers.size() + (caller == null ? "" : watched ? " (含你)" : " (不含你)"));
            }
            lines.add("[VSR] 服务端 ship " + id + " " + VsPhysics.shipName(ship) + " active=" + active.length
                    + " nonEmpty=" + nonEmpty + " unloaded=" + unloaded
                    + (caller == null ? "" : " 你在看=" + callerWatching + "/" + nonEmpty));
            lines.addAll(detail);
        }
        if (lines.isEmpty()) lines.add("[VSR] 半径 " + radius + " 内没有船");
        for (String line : lines) RadarAddonLog.info(line);
        int shown = 0;
        for (String line : lines) {
            if (shown++ >= PROBE_CHAT_LINES) {
                final int more = lines.size() - PROBE_CHAT_LINES;
                src.sendSuccess(() -> Component.literal("[VSR] 其余 " + more + " 行见 latest.log"), false);
                break;
            }
            src.sendSuccess(() -> Component.literal(line), false);
        }
        return lines.size();
    }

    private static int auto(CommandContext<CommandSourceStack> ctx, boolean on) {
        ShipChunkResendServer.autoEnabled = on;
        ctx.getSource().sendSuccess(() -> Component.literal("[VSR] 新船自动补发区块：" + (on ? "开" : "关")), true);
        return 1;
    }
}
