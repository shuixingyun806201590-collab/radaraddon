package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundLandscapePacket;
import com.yourname.radaraddon.worldgen.continent.TrunkBridgeSpan;
import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

/** Borrowed read-only arrays. A single login catalogue survives dimension changes and is dropped at logout. */
public final class DhGroundLandmarks {
    private static final TrunkBridgeSpan[] NO_BRIDGES = new TrunkBridgeSpan[0];
    private static final WonderLandmark[] NO_SITES = new WonderLandmark[0];
    static DhGroundLandscapePacket packet;

    private DhGroundLandmarks() {}

    private static boolean visible() {
        var world = Minecraft.getInstance().level;
        return packet != null && world != null && world.dimension() == Level.OVERWORLD;
    }

    public static WonderLandmark[] all() { return visible() ? packet.sites() : NO_SITES; }
    public static long fingerprint() { return visible() ? packet.fingerprint() : 0; }
    static TrunkBridgeSpan[] bridges() { return visible() ? packet.spans() : NO_BRIDGES; }
}
