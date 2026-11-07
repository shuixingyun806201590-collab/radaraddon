package com.yourname.radaraddon.observer.net;

import com.yourname.radaraddon.observer.ObserverFeedShip;
import com.yourname.radaraddon.observer.ObserverFeedShot;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Server -> recording observer, 10 per second while it records (OBS-05, channel v3): the hulls, munitions and decoys around the
 * observer's anchor that its client has not necessarily loaded (VS ship and entity tracking end a few hundred blocks out; the
 * countermeasure clouds have no entity at all). Bounded: MAX_SHIPS hulls, MAX_SHOTS rounds, a kind palette of MAX_KINDS.
 */
public record ObserverFeedPacket(List<ObserverFeedShip> ships, List<ObserverFeedShot> shots) {
    public static final int MAX_SHIPS = 128, MAX_SHOTS = 256, MAX_KINDS = 64;

    public ObserverFeedPacket {
        if (ships == null || shots == null || ships.size() > MAX_SHIPS || shots.size() > MAX_SHOTS) throw new IllegalArgumentException("Invalid observer feed");
        ships = List.copyOf(ships);
        shots = List.copyOf(shots);
        HashSet<Long> ids = new HashSet<>();
        for (ObserverFeedShip s : ships) if (s == null || !s.valid() || !ids.add(s.shipId())) throw new IllegalArgumentException("Invalid feed hull");
        HashSet<UUID> rounds = new HashSet<>();
        HashSet<String> kinds = new HashSet<>();
        for (ObserverFeedShot s : shots) {
            if (s == null || !s.valid() || !rounds.add(s.id())) throw new IllegalArgumentException("Invalid feed round");
            kinds.add(s.kind());
        }
        if (kinds.size() > MAX_KINDS) throw new IllegalArgumentException("Too many feed kinds");
    }

    public static void encode(ObserverFeedPacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.ships.size());
        for (ObserverFeedShip s : p.ships) {
            b.writeLong(s.shipId());
            b.writeDouble(s.minX()); b.writeDouble(s.minY()); b.writeDouble(s.minZ());
            b.writeDouble(s.maxX()); b.writeDouble(s.maxY()); b.writeDouble(s.maxZ());
            b.writeDouble(s.cx()); b.writeDouble(s.cy()); b.writeDouble(s.cz());
            b.writeFloat(s.xx()); b.writeFloat(s.xy()); b.writeFloat(s.xz());
            b.writeFloat(s.yx()); b.writeFloat(s.yy()); b.writeFloat(s.yz());
            b.writeFloat(s.zx()); b.writeFloat(s.zy()); b.writeFloat(s.zz());
            b.writeLong(s.airframeId());
        }
        List<String> kinds = new ArrayList<>();
        for (ObserverFeedShot s : p.shots) if (!kinds.contains(s.kind())) kinds.add(s.kind());
        b.writeVarInt(kinds.size());
        for (String k : kinds) b.writeUtf(k, ObserverFeedShot.MAX_KIND);
        b.writeVarInt(p.shots.size());
        for (ObserverFeedShot s : p.shots) {
            b.writeLong(s.id().getMostSignificantBits()); b.writeLong(s.id().getLeastSignificantBits());
            b.writeVarInt(kinds.indexOf(s.kind()));
            b.writeDouble(s.x()); b.writeDouble(s.y()); b.writeDouble(s.z());
            b.writeFloat(s.vx()); b.writeFloat(s.vy()); b.writeFloat(s.vz());
        }
    }

    public static ObserverFeedPacket decode(FriendlyByteBuf b) {
        try {
            int n = b.readVarInt();
            if (n < 0 || n > MAX_SHIPS) throw new DecoderException("Observer feed hulls exceed limit");
            List<ObserverFeedShip> ships = new ArrayList<>(n);
            for (int i = 0; i < n; i++) ships.add(new ObserverFeedShip(b.readLong(),
                    b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(),
                    b.readDouble(), b.readDouble(), b.readDouble(),
                    b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(),
                    b.readFloat(), b.readFloat(), b.readFloat(),b.readLong()));
            int k = b.readVarInt();
            if (k < 0 || k > MAX_KINDS) throw new DecoderException("Observer feed kinds exceed limit");
            List<String> kinds = new ArrayList<>(k);
            for (int i = 0; i < k; i++) kinds.add(b.readUtf(ObserverFeedShot.MAX_KIND));
            int m = b.readVarInt();
            if (m < 0 || m > MAX_SHOTS) throw new DecoderException("Observer feed rounds exceed limit");
            List<ObserverFeedShot> shots = new ArrayList<>(m);
            for (int i = 0; i < m; i++) {
                UUID id = new UUID(b.readLong(), b.readLong());
                int kind = b.readVarInt();
                if (kind < 0 || kind >= kinds.size()) throw new DecoderException("Observer feed kind index out of range");
                shots.add(new ObserverFeedShot(id, kinds.get(kind), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat()));
            }
            if (b.readableBytes() != 0) throw new DecoderException("Trailing observer feed data");
            return new ObserverFeedPacket(ships, shots);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed observer feed", ex);
        }
    }

    public static void handle(ObserverFeedPacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> ObserverClientBridge.acceptFeed(p));
        c.setPacketHandled(true);
    }
}
