package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundRadiusPacket;
import com.yourname.radaraddon.dhground.DhGroundNetwork;
import com.yourname.radaraddon.dhground.DhGroundFlightPreferencePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The server's terrain coverage for this world; options, fog and entity distances are unchanged. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class DhGroundFlightRadius {
    private static ClientLevel world;
    private static int radius = 32;
    private static int original = 32;
    private static boolean flight;
    private static ClientLevel preferenceWorld;
    private static net.minecraft.client.player.LocalPlayer preferencePlayer;
    private static boolean coveredBefore;
    private DhGroundFlightRadius() {}
    public static void received(DhGroundRadiusPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        world = level; radius = packet.radius(); original = packet.original(); flight = packet.flight();
        // Also answers a server enabling adaptive mode after the first preference was sent while it was disabled.
        preferenceWorld = null;
    }
    /** On a steep dive the horizontal velocity can vanish while the nose is still moving fast. */
    static double diveScale(double vx, double vz) {
        var camera = Minecraft.getInstance().getCameraEntity();
        if (camera == null || camera.getXRot() < 18) return 1;
        double speed = Math.hypot(vx, vz), descent = -20 * camera.getDeltaMovement().y;
        if (speed < 1 || descent < 12 || Math.hypot(speed, descent) < 32) return 1;
        return Math.max(1, 33 / speed);
    }

    static int effective() {
        Minecraft mc = Minecraft.getInstance();
        int normal = mc.options.getEffectiveRenderDistance();
        return mc.level != null && mc.level == world ? Math.min(normal, radius) : normal;
    }
    public static boolean suspended() { return radius == 0 && active(); }
    static boolean active() { return flight && Minecraft.getInstance().level == world; }
    static int original() { return Math.min(original, Minecraft.getInstance().options.getEffectiveRenderDistance()); }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.getConnection() == null) return;
        boolean covered = DhGroundMesh.on() && DhGroundMesh.groundWorld(mc.level) && DhGroundFlightEntities.healthy();
        if (mc.level != preferenceWorld || mc.player != preferencePlayer || covered != coveredBefore) {
            DhGroundNetwork.CHANNEL.sendToServer(new DhGroundFlightPreferencePacket(mc.level.dimension().location(), covered));
            preferenceWorld = mc.level; preferencePlayer = mc.player; coveredBefore = covered;
        }
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        DhGroundLandmarks.packet = null;
        world = preferenceWorld = null; preferencePlayer = null; radius = original = 32; flight = false;
    }
}
