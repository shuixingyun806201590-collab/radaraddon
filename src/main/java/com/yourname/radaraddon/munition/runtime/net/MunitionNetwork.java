package com.yourname.radaraddon.munition.runtime.net;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.destruction.BackfaceFxPayload;
import com.yourname.radaraddon.munition.runtime.MunitionMetrics;
import com.yourname.radaraddon.munition.runtime.MunitionRecord;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import java.util.*;

/** Independent versioned channel: never consumes an ID in the legacy main channel. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID)
public final class MunitionNetwork {
    // Layout bytes, motor state, and detached far-trail samples require the same build.
    private static final String VERSION = "11"; // ID 5 adds server-tick-stamped positions for native game models.
    public static String protocol() { return VERSION; }
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(RadarAddonMod.MOD_ID, "munition"), () -> VERSION, VERSION::equals, VERSION::equals);
    private static final Map<ServerLevel, MunitionAudience> WORLDS = new WeakHashMap<>();
    private static boolean ready;
    static final double BACKFACE_RANGE = 96;
    private MunitionNetwork() {}
    public static void register() {
        if (ready) return;
        CHANNEL.registerMessage(0, MunitionBatchPacket.class, MunitionBatchPacket::encode,
                MunitionBatchPacket::decode, MunitionBatchPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(1, BackfaceFxPacket.class, BackfaceFxPacket::encode,
                BackfaceFxPacket::decode, BackfaceFxPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(2, MunitionTrailPacket.class, MunitionTrailPacket::encode,
                MunitionTrailPacket::decode, MunitionTrailPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(3, MunitionEventPacket.class, MunitionEventPacket::encode,
                MunitionEventPacket::decode, MunitionEventPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(4, com.yourname.radaraddon.weaponecho.WeaponEchoPacket.class,
                com.yourname.radaraddon.weaponecho.WeaponEchoPacket::encode,
                com.yourname.radaraddon.weaponecho.WeaponEchoPacket::decode,
                com.yourname.radaraddon.weaponecho.WeaponEchoPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        CHANNEL.registerMessage(5, com.yourname.radaraddon.weaponecho.NativeFlightPacket.class,
                com.yourname.radaraddon.weaponecho.NativeFlightPacket::encode,
                com.yourname.radaraddon.weaponecho.NativeFlightPacket::decode,
                com.yourname.radaraddon.weaponecho.NativeFlightPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        ready = true;
    }

    /** Far exhaust samples. Independent of logical-munition admission. */
    public static void sendTrails(ServerPlayer player, ServerLevel level, java.util.List<MunitionTrailHint> hints) {
        if (!ready || player == null || level == null || hints == null || hints.isEmpty()) return;
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new MunitionTrailPacket(level.dimension().location(), level.getGameTime(), hints));
    }
    /** Backface effect (OP-01) to players within 96 blocks of the back point. */
    public static void sendBackface(ServerLevel level, Vec3 at, BackfaceFxPayload payload) {
        if (!ready || at == null || !payload.finite()) return;
        CHANNEL.send(PacketDistributor.NEAR.with(PacketDistributor.TargetPoint.p(at.x, at.y, at.z,
                BACKFACE_RANGE, level.dimension())), new BackfaceFxPacket(payload));
    }
    public static void sendEcho(ServerPlayer player, com.yourname.radaraddon.weaponecho.WeaponEchoPacket packet) {
        // Forge 47.x encodes into an owned byte buffer inside SimpleChannel.send, before
        // PacketTarget.send queues it. Server samples can be reused after this call returns.
        if (ready) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),packet);
    }
    public static void sendNativeFlight(ServerPlayer player, com.yourname.radaraddon.weaponecho.NativeFlightPacket packet) {
        if (ready) CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }
    public static void sendEvent(ServerLevel level, UUID owner, MunitionEventPacket event) {
        sendEvent(level,owner,0,event);
    }
    public static void sendEvent(ServerLevel level, UUID owner, long launchShip, MunitionEventPacket event) {
        if (!ready || !event.valid()) return;
        for (ServerPlayer player:level.players()) {
            boolean crew = launchShip > 0 && mountedShip(player)==launchShip;
            if (MunitionSyncPolicy.interval(com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(player).distanceToSqr(event.x(),event.y(),event.z()),
                    player.getUUID().equals(owner) || crew) != 0)
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),event);
        }
    }
    public static long mountedShip(ServerPlayer player) {
        return player.isPassenger() ? com.yourname.radaraddon.vs2.VsPhysics.shipId(com.yourname.radaraddon.vs2.VsPhysics.entityShip(player)) : 0;
    }
    public static void sync(ServerLevel level, Collection<MunitionRecord> records, MunitionMetrics metrics) {
        if (!ready) return;
        if (records.isEmpty()) {
            MunitionAudience existing=WORLDS.get(level);
            if (existing==null || !existing.hasKnown) return;
        }
        MunitionAudience audience = WORLDS.computeIfAbsent(level, l -> new MunitionAudience());
        long tick = level.getGameTime();
        if (audience.lastTick == tick) return;
        audience.lastTick = tick;
        Set<UUID> presentPlayers = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            presentPlayers.add(player.getUUID());
            Map<UUID, MunitionInterest> known = audience.players.computeIfAbsent(player.getUUID(), k -> new HashMap<>());
            Set<UUID> wanted = new HashSet<>();
            List<MunitionSnapshot> updates = new ArrayList<>();
            List<MunitionRemoval> removed = new ArrayList<>();
            var viewer = com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(player);
            long mount = mountedShip(player);
            for (MunitionRecord record : records) {
                if (record.terminated) continue;
                var state = record.state;
                double distance = viewer.distanceToSqr(state.positionX, state.positionY, state.positionZ);
                boolean owner = player.getUUID().equals(record.owner) || (mount > 0 &&
                        mount == com.yourname.radaraddon.BreadMissileVsSafety.launchShipId(record.representation));
                int interval = MunitionSyncPolicy.interval(distance, owner);
                if (interval == 0) continue;
                wanted.add(record.id);
                int entityId = record.representation == null ? -1 : record.representation.getId();
                MunitionInterest sent = known.get(record.id);
                boolean changed = sent == null || sent.generation != record.generation
                        || sent.virtual != record.virtual || sent.entityId != entityId
                        || sent.powered != MunitionSnapshot.powered(record);
                if (!changed && tick - sent.tick < interval) continue;
                MunitionSnapshot snapshot = MunitionSnapshot.of(record);
                if (!snapshot.valid()) continue;
                updates.add(snapshot);
                if (sent == null) { sent = new MunitionInterest(); known.put(record.id, sent); }
                sent.tick = tick; sent.generation = record.generation;
                sent.virtual = record.virtual; sent.entityId = entityId; sent.powered=snapshot.powered();
            }
            Iterator<Map.Entry<UUID, MunitionInterest>> iterator = known.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (wanted.contains(entry.getKey())) continue;
                removed.add(new MunitionRemoval(entry.getKey(), entry.getValue().generation));
                iterator.remove();
            }
            // Full interest joins and lifecycle changes bypass the normal rate interval.
            int n = Math.max(updates.size(), removed.size());
            for (int from=0; from<n; from+=MunitionBatchPacket.MAX_BATCH) {
                int ue=Math.min(updates.size(), from+MunitionBatchPacket.MAX_BATCH);
                int re=Math.min(removed.size(), from+MunitionBatchPacket.MAX_BATCH);
                List<MunitionSnapshot> u = from < updates.size() ? updates.subList(from, ue) : List.of();
                List<MunitionRemoval> r = from < removed.size() ? removed.subList(from, re) : List.of();
                CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                        new MunitionBatchPacket(audience.session, level.dimension().location(), tick, u, r));
                metrics.sentBatches++;
                metrics.sentSnapshots += u.size();
            }
        }
        audience.players.keySet().retainAll(presentPlayers);
        audience.hasKnown=false;
        for(var known:audience.players.values())if(!known.isEmpty()){audience.hasKnown=true;break;}
    }
    public static void clear(ServerLevel level) { WORLDS.remove(level); }
    @SubscribeEvent public static void onUnload(LevelEvent.Unload event) {
        if (event.getLevel() instanceof ServerLevel level) clear(level);
    }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        for (MunitionAudience audience : WORLDS.values()) audience.players.remove(id);
    }
    @SubscribeEvent public static void onStop(ServerStoppedEvent event) { WORLDS.clear(); }
}
