package com.yourname.radaraddon.cannon.seat;

import com.yourname.radaraddon.bread.entity.Seat2Entity;
import com.yourname.radaraddon.client.CameraOwnership;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.eo.EoKeys;
import com.yourname.radaraddon.client.observer.ObserverController;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class SeatCannonClient {
    private static final SeatInput INPUT = new SeatInput();

    private SeatCannonClient() {}

    private static int seat(Minecraft mc) {
        var player = mc.player;
        if (com.yourname.radaraddon.testflight.craft.client.CraftClient.coldSeat()
                || player == null || !(player.getVehicle() instanceof Seat2Entity seat) || !seat.isAlive()
                || !player.isAlive() || player.isSpectator() || mc.getConnection() == null
                || mc.screen != null || mc.getOverlay() != null || mc.isPaused() || !mc.isWindowActive()
                || LaserPodClientController.isWsoSession() || CameraOwnership.observerBlockedExceptPod()
                || ObserverController.active() || HeadTrackRenderer.altInteractionWanted()
                || VsPhysics.seatedShip(player) == null) return -1;
        return seat.getId();
    }

    /** The pod cancels mouse callbacks and drains keyAttack. It yields only the pilot's attack binding. */
    public static boolean claimsMouse(int button) {
        var mc = Minecraft.getInstance();
        return mc.options.keyAttack.matchesMouse(button) && seat(mc) >= 0;
    }

    private static void send(SeatTriggerPacket packet) {
        if (packet == null) return;
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.getConnection().isConnected()) SeatCannonNetwork.CHANNEL.sendToServer(packet);
    }

    public static void cancel() { send(INPUT.cancel()); }

    private static boolean edge(int action) {
        int seat = seat(Minecraft.getInstance());
        if (action == GLFW.GLFW_RELEASE) {
            if (seat < 0) cancel();
            send(INPUT.release());
        } else if (action == GLFW.GLFW_PRESS && seat >= 0) {
            com.yourname.radaraddon.cannon.client.TurretSight.syncLens(Minecraft.getInstance());
            send(INPUT.press(seat));
        }
        return seat >= 0;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void mouse(InputEvent.MouseButton.Pre event) {
        // Let releases reach vanilla too, including an attack held before boarding.
        if (Minecraft.getInstance().options.keyAttack.matchesMouse(event.getButton()) && edge(event.getAction())
                && event.getAction() == GLFW.GLFW_PRESS)
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void key(InputEvent.Key event) {
        if (Minecraft.getInstance().options.keyAttack.matches(event.getKey(), event.getScanCode())) edge(event.getAction());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || seat(Minecraft.getInstance()) < 0) return;
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !INPUT.watching()) return;
        var mc = Minecraft.getInstance();
        send(INPUT.tick(seat(mc), EoKeys.down(mc.options.keyAttack)));
    }

    @SubscribeEvent public static void screen(ScreenEvent.Opening event) {
        if (event.getScreen() != null) cancel();
    }

    @SubscribeEvent public static void dismount(EntityMountEvent event) {
        if (event.getLevel().isClientSide() && event.isDismounting()
                && event.getEntityMounting() == Minecraft.getInstance().player) cancel();
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { INPUT.cancel(); }
}
