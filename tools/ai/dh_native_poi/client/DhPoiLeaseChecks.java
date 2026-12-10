package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundChannelVersion;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhPoiDemandPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

public final class DhPoiLeaseChecks {
    private static int checks;
    private static void require(boolean value, String message) { checks++; if (!value) throw new AssertionError(message); }
    private static void packet(DhPoiDemandPacket p, boolean enabled, int radius, String message) {
        require(p != null && p.enabled() == enabled && p.radius() == radius, message);
    }
    private static void quiet(DhPoiDemandPacket p, String message) { require(p == null, message); }

    public static void main(String[] args) {
        require("native".equals(DhGroundConfig.terrainMode()) && DhGroundConfig.nativeTerrain(), "native must be the default");
        require(!DhGroundConfig.legacyTerrain() && DhGroundConfig.poiRadius() == 4096, "default must stop the old pipeline");
        boolean clouds = DhGroundConfig.cloudsEnabled();
        DhGroundConfig.setTerrainMode("legacy");
        require(DhGroundConfig.legacyTerrain() && DhGroundConfig.mesh(), "legacy must be an explicit working opt-in");
        DhGroundConfig.setTerrainMode("off");
        require(!DhGroundConfig.legacyTerrain() && !DhGroundConfig.nativeTerrain(), "off must stop both extension paths");
        require(DhGroundConfig.cloudsEnabled() == clouds, "terrain modes changed independent clouds");
        ForgeConfigSpec.UNLOADED = true;
        require("native".equals(DhGroundConfig.terrainMode()) && DhGroundConfig.poiRadius() == 4096, "preload fallback must be bounded/native");
        ForgeConfigSpec.UNLOADED = false;
        DhGroundConfig.setTerrainMode("native");

        Object connection = new Object(), world = new Object();
        DhPoiClientLease lease = new DhPoiClientLease();
        packet(lease.tick(connection, world, true, true, 4096), true, 4096, "initial subscribe");
        for (int i = 1; i < 40; i++) quiet(lease.tick(connection, world, true, true, 4096), "early heartbeat " + i);
        packet(lease.tick(connection, world, true, true, 4096), true, 4096, "40-tick renewal");
        packet(lease.tick(connection, world, true, false, 4096), false, 4096, "off must unsubscribe immediately");
        for (int i = 0; i < 120; i++) quiet(lease.tick(connection, world, true, false, 4096), "disabled sends repeatedly");
        packet(lease.tick(connection, world, true, true, 4096), true, 4096, "re-enable");
        packet(lease.tick(connection, world, true, true, 8192), true, 8192, "radius change renews immediately");
        world = new Object();
        packet(lease.tick(connection, world, true, true, 8192), true, 8192, "dimension transition renews");
        packet(lease.tick(connection, null, true, true, 8192), false, 8192, "world exit disables");
        packet(lease.tick(connection, world, true, true, 512), true, 512, "min radius");
        packet(lease.tick(new Object(), world, true, true, 16384), true, 16384, "reconnect must subscribe, not disable the new peer");
        quiet(lease.tick(null, null, false, false, 4096), "disconnected must not send");
        require(!lease.advertised(), "disconnect must clear subscription state");
        quiet(lease.tick(connection, world, false, true, 4096), "absent remote channel");
        quiet(lease.tick(connection, world, true, false, 4096), "no-DH/disabled request");
        quiet(lease.tick(connection, world, true, true, Integer.MAX_VALUE), "invalid request range");
        packet(lease.tick(connection, world, true, true, 4096), true, 4096, "restored connection");
        lease.clear();
        require(!lease.advertised(), "explicit logout clear");

        DhGroundNetwork.init();
        require("15".equals(DhGroundNetwork.VERSION) && DhGroundNetwork.FORMAT == 15, "channel/layout version");
        require(DhGroundChannelVersion.accepts("15") && !DhGroundChannelVersion.accepts("14")
                && !DhGroundChannelVersion.accepts("ABSENT"), "exact handshake");
        require(DhGroundNetwork.CHANNEL.types.size() == 8 && DhGroundNetwork.CHANNEL.types.get(7) == DhPoiDemandPacket.class
                && DhGroundNetwork.CHANNEL.directions.get(7) == NetworkDirection.PLAY_TO_SERVER, "new independent packet ID/direction");
        for (boolean enabled : new boolean[] {false, true}) for (int radius : new int[] {512,4096,16384}) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                DhPoiDemandPacket.encode(new DhPoiDemandPacket(enabled, radius), buffer);
                require(buffer.readableBytes() == 6, "wire length must be six bytes");
                packet(DhPoiDemandPacket.decode(buffer), enabled, radius, "real FriendlyByteBuf roundtrip");
                require(buffer.readableBytes() == 0, "decoder must consume the whole valid packet");
            } finally { buffer.release(); }
        }
        for (int length : new int[] {0,1,2,5,7,20}) {
            FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
            try {
                buffer.writeZero(length);
                DhPoiDemandPacket invalid = DhPoiDemandPacket.decode(buffer);
                require(buffer.readableBytes() == 0, "malformed bytes must be consumed");
                reject(invalid, "malformed length " + length);
            } finally { buffer.release(); }
        }
        FriendlyByteBuf old = new FriendlyByteBuf(Unpooled.buffer());
        try { old.writeByte(14).writeBoolean(true).writeInt(4096); reject(DhPoiDemandPacket.decode(old), "old packet format"); }
        finally { old.release(); }
        for (int radius : new int[] {Integer.MIN_VALUE,0,511,16385,Integer.MAX_VALUE}) {
            reject(new DhPoiDemandPacket(true,radius), "invalid enable range");
            reject(new DhPoiDemandPacket(false,radius), "invalid disable must not cancel a lease");
        }
        NetworkEvent.Context valid = new NetworkEvent.Context();
        DhPoiDemandPacket.handle(new DhPoiDemandPacket(true,4096), () -> valid);
        require(valid.handled && valid.queued.size() == 1 && valid.senderReads == 0, "handler must enqueue before resolving sender");
        valid.queued.get(0).run();
        require(valid.senderReads == 1, "sender resolved on main-thread work; absent sender safely ignored");
        System.out.println("Native config + lease + real 1.20.1 FriendlyByteBuf: " + checks + " assertions; Forge/server dispatch are explicit fixtures");
    }

    private static void reject(DhPoiDemandPacket packet, String message) {
        NetworkEvent.Context context = new NetworkEvent.Context();
        DhPoiDemandPacket.handle(packet, () -> context);
        require(context.handled && context.queued.isEmpty(), message);
    }
}
