package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** One immutable, bounded overworld catalogue per connection. No guide seed or chunk data on the wire. */
public record DhGroundLandscapePacket(long fingerprint, TrunkBridgeSpan[] spans, WonderLandmark[] sites) {
    public static final int MAX_SPANS = 8192, MAX_SITES = 64;

    public DhGroundLandscapePacket {
        if (spans.length > MAX_SPANS || sites.length > MAX_SITES)
            throw new IllegalArgumentException("FarMesh catalogue too large");
        for (var s : sites) if (s.id() < 0 || s.id() >= MAX_SITES)
            throw new IllegalArgumentException("Invalid landmark id " + s.id());
        for (var s : spans) if (s.kind() < TrunkBridgeSpan.H1 || s.kind() > TrunkBridgeSpan.R3)
            throw new IllegalArgumentException("Invalid bridge kind " + s.kind());
    }

    public static void encode(DhGroundLandscapePacket p, FriendlyByteBuf b) {
        b.writeByte(DhGroundNetwork.FORMAT);
        b.writeLong(p.fingerprint);
        b.writeShort(p.spans.length);
        for (var s : p.spans) {
            b.writeInt(s.x0()); b.writeInt(s.z0()); b.writeInt(s.x1()); b.writeInt(s.z1());
            b.writeShort(s.deckY()); b.writeShort(s.depth()); b.writeByte(s.kind());
        }
        b.writeByte(p.sites.length);
        for (var s : p.sites) {
            b.writeInt(s.id()); b.writeInt(s.x()); b.writeInt(s.y()); b.writeInt(s.z());
            b.writeInt(s.radius()); b.writeInt(s.height());
            b.writeInt(s.beaconX()); b.writeInt(s.beaconY()); b.writeInt(s.beaconZ());
            b.writeInt(s.effectX()); b.writeInt(s.effectY()); b.writeInt(s.effectZ());
        }
    }

    public static DhGroundLandscapePacket decode(FriendlyByteBuf b) {
        int format = b.readUnsignedByte();
        if (format != DhGroundNetwork.FORMAT && !DhGroundNetwork.sameFormat(format, "landscape")) {
            b.skipBytes(b.readableBytes());
            return new DhGroundLandscapePacket(0, new TrunkBridgeSpan[0], new WonderLandmark[0]);
        }
        long fingerprint = b.readLong();
        int n = b.readUnsignedShort();
        if (n > MAX_SPANS) throw new IllegalArgumentException("FarMesh bridge count " + n);
        TrunkBridgeSpan[] spans = new TrunkBridgeSpan[n];
        for (int i = 0; i < n; i++)
            spans[i] = new TrunkBridgeSpan(b.readInt(), b.readInt(), b.readInt(), b.readInt(),
                    b.readShort(), b.readUnsignedShort(), b.readUnsignedByte());
        n = b.readUnsignedByte();
        if (n > MAX_SITES) throw new IllegalArgumentException("FarMesh site count " + n);
        WonderLandmark[] sites = new WonderLandmark[n];
        for (int i = 0; i < n; i++)
            sites[i] = new WonderLandmark(b.readInt(), b.readInt(), b.readInt(), b.readInt(),
                    b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt(), b.readInt());
        return new DhGroundLandscapePacket(fingerprint, spans, sites);
    }

    public static void handle(DhGroundLandscapePacket p, Supplier<NetworkEvent.Context> ctx) {
        var context = ctx.get();
        var connection = context.getNetworkManager();
        context.enqueueWork(() -> {
            if (connection.isConnected()) SafeClientDispatch.run(DhGroundNetwork.CLIENT_HOOKS,
                    "landscape", DhGroundLandscapePacket.class, p);
        });
        context.setPacketHandled(true);
    }
}
