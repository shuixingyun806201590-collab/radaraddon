package com.yourname.radaraddon.server.vsr;

import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.HashSet;
import java.util.List;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.server.ServerLifecycleHooks;

/** Uses the production event loop with a one-chunk-per-tick pressure budget. */
public final class ClearResendChecks {
    static ServerLevel level;
    static ServerPlayer player;
    static int checks;

    static void check(boolean ok, String label) {
        checks++;
        if (!ok) throw new AssertionError(label);
    }

    static void ticks(int n) {
        for (int i = 0; i < n; i++) ShipChunkGrowthResend.onServerTick(new TickEvent.ServerTickEvent());
    }

    static void update(int x, boolean empty) {
        level.chunks.put(x, new LevelChunk(new ChunkPos(x), new LevelChunkSection[]{
                new LevelChunkSection(true), new LevelChunkSection(empty)}));
    }

    static void setup(int count, boolean empty) {
        ShipChunkGrowthResend.onStopped(null);
        ShipChunkResendServer.autoEnabled = true;
        ServerLifecycleHooks.current = new MinecraftServer();
        level = ServerLifecycleHooks.current.level;
        player = new ServerPlayer(level);
        ClientboundLevelChunkWithLightPacket.created = 0;
        VsPhysics.claim = VsPhysics.loaded = VsPhysics.dimension = true;
        VsPhysics.active = new long[count];
        for (int i = 0; i < count; i++) {
            VsPhysics.active[i] = i;
            level.watching.put(i, List.of(player));
            update(i, empty);
        }
        ticks(10);
        check(player.packets.isEmpty(), "no baseline resend");
    }

    static void delayed(String reason, Runnable change) {
        setup(2, false);
        update(0, true);
        update(1, true);
        ticks(10);
        check(player.packets.equals(List.of(level.chunks.get(0))), "first send only");
        change.run();
        ticks(1);
        check(player.packets.size() == 1 && ClientboundLevelChunkWithLightPacket.created == 1,
                "skip stale or unobserved clear: " + reason);
        check(level.tickets == 0, "no tickets: " + reason);
    }

    public static void main(String[] args) {
        setup(1, true);
        ticks(30);
        check(player.packets.isEmpty(), "ordinary empty halo");
        update(0, false);
        ticks(10);
        update(0, true);
        ticks(10);
        check(player.packets.equals(List.of(level.chunks.get(0))), "send actual empty chunk");
        level.chunks.clear();
        ticks(210);
        check(player.packets.size() == 1 && level.tickets == 0, "stale growth retries never load cleared chunk");

        delayed("refilled", () -> update(1, false));
        delayed("no chunk", () -> level.chunks.remove(1));
        delayed("wrong chunk", () -> level.chunks.put(1, level.chunks.get(0)));
        delayed("unknown section", () -> level.chunks.get(1).getSections()[0] = null);
        delayed("ship unloaded", () -> VsPhysics.loaded = false);
        delayed("claim unknown", () -> VsPhysics.claim = false);
        delayed("dimension mismatch", () -> VsPhysics.dimension = false);
        delayed("not active", () -> VsPhysics.active = new long[]{0});
        delayed("peer watchers only", () -> level.watching.remove(1));
        delayed("fake player", () -> level.watching.put(1, List.of(new FakePlayer(level))));
        delayed("not on server", () -> level.server.users.clear());
        delayed("disconnected", () -> player.gone = true);
        delayed("removed", () -> player.removed = true);
        delayed("no connection", () -> player.connection = null);
        delayed("wrong player level", () -> player.level = new ServerLevel(level.server));
        delayed("auto disabled", () -> ShipChunkResendServer.autoEnabled = false);

        setup(2, false);
        VsPhysics.claim = false;
        update(1, true);
        ticks(10);
        VsPhysics.claim = true;
        ticks(20);
        check(player.packets.isEmpty(), "no retroactive send for unknown ownership");
        setup(1, false);
        ServerPlayer second = new ServerPlayer(level);
        level.watching.put(0, List.of(player, player, second, new FakePlayer(level)));
        update(0, true);
        ticks(30);
        check(player.packets.size() == 1 && second.packets.size() == 1
                && ClientboundLevelChunkWithLightPacket.created == 1, "one packet for current real observers");

        setup(160, false);
        for (int i = 0; i < 160; i++) update(i, true);
        ticks(10);
        check(ShipChunkGrowthResend.state().contains("queued 127,"), "128 pending limit before drain");
        for (int i = 1; i < 160; i++) {
            ticks(1);
            check(player.packets.size() == i + 1, "shared pressure budget");
        }
        ticks(30);
        check(new HashSet<>(player.packets).size() == 160 && player.packets.size() == 160,
                "all transitions sent once");
        check(level.tickets == 0, "no forced loads");
        setup(1, true);
        update(0, false);
        ticks(211);
        check(player.packets.size() == 3, "unchanged growth retries");
        System.out.println("PASS " + checks + " server clear checks");
    }
}
