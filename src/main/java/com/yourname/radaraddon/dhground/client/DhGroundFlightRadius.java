package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundRadiusPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The server's terrain coverage for this world; options, fog and entity distances are unchanged. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundFlightRadius {
    private static ClientLevel world;
    private static int radius = 32;
    private DhGroundFlightRadius() {}
    public static void received(DhGroundRadiusPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        world = level; radius = packet.radius();
    }
    static int effective() {
        Minecraft mc = Minecraft.getInstance();
        int normal = mc.options.getEffectiveRenderDistance();
        return mc.level != null && mc.level == world ? Math.min(normal, radius) : normal;
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { world = null; radius = 32; }
}
