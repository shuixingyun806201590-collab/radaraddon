package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.eo.EoTgpClientConfig;
import com.yourname.radaraddon.client.screen.HeadTrackRenderer;
import com.yourname.radaraddon.client.sonar.SonarHudController;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Weapon camera keys (user 10-22, War Thunder / World of Warships style): B follows your newest weapon in flight and
 * returns; Shift+B toggles following automatically right after launch. B also locks in the head-track HUD, sonar,
 * designator RTS and the drone-station pod, so it does nothing here while one of those (or any other view) is open.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WeaponCamKeys {
    /** Weapons without an owner on the client (bread-mod rounds) count as ours when they appear this close. */
    private static final double OWN_SPAWN_RANGE = 24.0;
    private static int pendingId = -1, pendingTicks;

    private WeaponCamKeys() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) { pendingId = -1; return; }
        while (KeyBindings.WEAPON_CAM.consumeClick()) press(mc);
        if (pendingId >= 0 && --pendingTicks <= 0) {   // auto-follow a launch once it has left the rail
            Entity w = mc.level.getEntity(pendingId);
            pendingId = -1;
            if (w != null && MissileChaseCamController.isChaseable(w) && !MissileChaseCamController.isActive() && free(mc)) {
                MissileChaseCamController.enter(w);
            }
        }
    }

    private static void press(Minecraft mc) {
        if (MissileChaseCamController.isFollowView()) { MissileChaseCamController.exit(); return; }
        if (MissileChaseCamController.isActive() || !free(mc)) return;   // MITL keeps V; other views keep B
        if (Screen.hasShiftDown()) {
            boolean on = !EoTgpClientConfig.weaponCamAuto();
            EoTgpClientConfig.setWeaponCamAuto(on);
            mc.player.displayClientMessage(Component.literal(on ? "§a发射后自动跟随：开" : "§7发射后自动跟随：关"), true);
            return;
        }
        MissileChaseCamController.enterLatestOwn();
    }

    /** No other camera or B-key view is in charge. */
    static boolean free(Minecraft mc) {
        return mc.screen == null
                && !LaserPodClientController.isActive()
                && HeadTrackRenderer.activeRadarPos == null && HeadTrackRenderer.activeFcrPos == null
                && !DesignatorRtsHudRenderer.rtsModeActive
                && !SonarHudController.isActive()
                && !PeriscopeClientController.isActive
                && !CannonScopeClientController.isActive
                && !CarrierTacticalController.active;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() || !EoTgpClientConfig.weaponCamAuto()) return;
        Minecraft mc = Minecraft.getInstance();
        Entity w = event.getEntity();
        if (mc.player == null || MissileChaseCamController.isActive() || !MissileChaseCamController.isChaseable(w)) return;
        boolean ownerKnown = w instanceof Projectile p && p.getOwner() != null;
        boolean mine = MitlFlightRoster.ownedByLocal(w) || (!ownerKnown && w.distanceToSqr(mc.player) < OWN_SPAWN_RANGE * OWN_SPAWN_RANGE);
        if (!mine) return;
        pendingId = w.getId();
        pendingTicks = 2;
    }
}
