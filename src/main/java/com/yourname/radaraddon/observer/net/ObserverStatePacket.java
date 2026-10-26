package com.yourname.radaraddon.observer.net;

import com.yourname.radaraddon.observer.ObserverMunition;
import com.yourname.radaraddon.observer.ObserverTarget;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Supplier;

/**
 * Bounded snapshot, never a stream of arbitrary shipyard coordinates. followEntityId is the munition the server anchor
 * follows (0 = the vehicle); munitions lists followable rounds in flight near the vehicle, newest first.
 */
public record ObserverStatePacket(boolean active, String message, long selectedId, List<ObserverTarget> targets, boolean stopAck,
                                  int followEntityId, List<ObserverMunition> munitions) {
    public static final int MAX_TARGETS = 128, MAX_MESSAGE = 160, MAX_MUNITIONS = 32;

    public ObserverStatePacket(boolean active, String message, long selectedId, List<ObserverTarget> targets) {
        this(active, message, selectedId, targets, false);
    }

    public ObserverStatePacket(boolean active, String message, long selectedId, List<ObserverTarget> targets, boolean stopAck) {
        this(active, message, selectedId, targets, stopAck, 0, List.of());
    }

    public ObserverStatePacket {
        if (message == null || message.length() > MAX_MESSAGE || selectedId < 0
                || targets == null || targets.size() > MAX_TARGETS) throw new IllegalArgumentException("Invalid observer state");
        targets = List.copyOf(targets);
        HashSet<Long> ids = new HashSet<>();
        for (ObserverTarget t : targets) if (t == null || !t.valid() || !ids.add(t.shipId()))
            throw new IllegalArgumentException("Invalid observer roster entry");
        if (active && (selectedId <= 0 || !ids.contains(selectedId)))
            throw new IllegalArgumentException("Active observer target is absent from roster");
        if (!active && selectedId != 0) throw new IllegalArgumentException("Inactive observer has a selected target");
        if (stopAck && (active || !targets.isEmpty())) throw new IllegalArgumentException("Invalid observer STOP acknowledgement");
        if (followEntityId < 0 || munitions == null || munitions.size() > MAX_MUNITIONS)
            throw new IllegalArgumentException("Invalid observer munition state");
        munitions = List.copyOf(munitions);
        HashSet<Integer> rounds = new HashSet<>();
        for (ObserverMunition m : munitions) if (m == null || !m.valid() || !rounds.add(m.entityId()))
            throw new IllegalArgumentException("Invalid observer munition entry");
        if (!active && (followEntityId != 0 || !munitions.isEmpty()))
            throw new IllegalArgumentException("Inactive observer follows a munition");
    }

    public static void encode(ObserverStatePacket p, FriendlyByteBuf b) {
        b.writeBoolean(p.active); b.writeBoolean(p.stopAck); b.writeUtf(p.message, MAX_MESSAGE); b.writeLong(p.selectedId);
        b.writeVarInt(p.targets.size());
        for (ObserverTarget t : p.targets) {
            b.writeLong(t.shipId()); b.writeUtf(t.name(), ObserverTarget.MAX_NAME);
            b.writeDouble(t.x()); b.writeDouble(t.y()); b.writeDouble(t.z());
            b.writeDouble(t.halfWidth()); b.writeDouble(t.halfHeight()); b.writeDouble(t.halfLength());
            b.writeByte(t.facing());
        }
        b.writeVarInt(p.followEntityId); b.writeVarInt(p.munitions.size());
        for (ObserverMunition m : p.munitions) {
            b.writeVarInt(m.entityId()); b.writeUtf(m.label(), ObserverMunition.MAX_LABEL); b.writeLong(m.launcherShipId());
        }
    }

    public static ObserverStatePacket decode(FriendlyByteBuf b) {
        try {
            boolean active = b.readBoolean(), stopAck = b.readBoolean(); String message = b.readUtf(MAX_MESSAGE); long selected = b.readLong();
            int n = b.readVarInt();
            if (n < 0 || n > MAX_TARGETS) throw new DecoderException("Observer roster exceeds limit");
            List<ObserverTarget> targets = new ArrayList<>(n);
            for (int i = 0; i < n; i++) targets.add(new ObserverTarget(b.readLong(), b.readUtf(ObserverTarget.MAX_NAME),
                    b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readDouble(), b.readUnsignedByte()));
            int follow = b.readVarInt(), rounds = b.readVarInt();
            if (rounds < 0 || rounds > MAX_MUNITIONS) throw new DecoderException("Observer munition list exceeds limit");
            List<ObserverMunition> munitions = new ArrayList<>(rounds);
            for (int i = 0; i < rounds; i++) munitions.add(new ObserverMunition(b.readVarInt(), b.readUtf(ObserverMunition.MAX_LABEL), b.readLong()));
            if (b.readableBytes() != 0) throw new DecoderException("Trailing observer state data");
            return new ObserverStatePacket(active, message, selected, targets, stopAck, follow, munitions);
        } catch (IllegalArgumentException | IndexOutOfBoundsException ex) {
            throw new DecoderException("Malformed observer state", ex);
        }
    }

    public static void handle(ObserverStatePacket p, Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context c = context.get();
        c.enqueueWork(() -> ObserverClientBridge.accept(p)); c.setPacketHandled(true);
    }
}
