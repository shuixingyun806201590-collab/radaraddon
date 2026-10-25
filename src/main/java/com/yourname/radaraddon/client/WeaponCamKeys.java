package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.client.eo.EoTgpClientConfig;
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
 * returns; Shift+B toggles following automatically right after launch. B is also the radar lock in the head-track HUD and
 * sonar (F locks too): there B follows only while one of your weapons is in flight, and the press is taken off the lock so
 * it does not lock as well. Other views (pod, periscope, designator RTS, screens) keep the key.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class WeaponCamKeys {
    /** Weapons without an owner on the client (rack and bread-mod rounds) count as ours when they appear this close. */
    private static final double OWN_SPAWN_RANGE = 32.0;
    private static int pendingId = -1, pendingTicks;
    /** Client entity ids of the weapons this player launched (owner = us, or ownerless and appeared close by). */
    private static final java.util.Set<Integer> LAUNCHED = new java.util.HashSet<>();

    private WeaponCamKeys() {}

    /** Runs before the head-track HUD / sonar tick (NORMAL priority) so a B used here can be taken off the radar lock. */
    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGH)
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) { pendingId = -1; LAUNCHED.clear(); return; }
        if (!LAUNCHED.isEmpty() && mc.level.getGameTime() % 20 == 0) LAUNCHED.removeIf(id -> { Entity w = mc.level.getEntity(id); return w == null || !w.isAlive(); });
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
        if (MissileChaseCamController.isFollowView()) { MissileChaseCamController.exit(); takeOffLock(); return; }
        if (MissileChaseCamController.isActive()) return;   // MITL keeps V
        if (!free(mc)) {   // other views keep B; say so instead of doing nothing (user 10-22: "按B键没反应")
            if (mc.screen == null) mc.player.displayClientMessage(Component.literal("§7当前视角占用 B，退出该视角后再按 B 跟随武器"), true);
            return;
        }
        if (Screen.hasShiftDown()) {
            boolean on = !EoTgpClientConfig.weaponCamAuto();
            EoTgpClientConfig.setWeaponCamAuto(on);
            mc.player.displayClientMessage(Component.literal(on ? "§a发射后自动跟随：开" : "§7发射后自动跟随：关"), true);
            takeOffLock();
            return;
        }
        // Flying with the radar HUD up: B is still the lock until something of yours is in the air.
        if (lockView() && !MissileChaseCamController.hasOwnInFlight()) return;
        MissileChaseCamController.enterLatestOwn();
        if (MissileChaseCamController.isActive()) takeOffLock();
    }

    /** Views where B is the radar / sonar lock. */
    private static boolean lockView() {
        return HeadTrackRenderer.activeRadarPos != null || HeadTrackRenderer.activeFcrPos != null || SonarHudController.isActive();
    }

    /** The same B press also queued a radar lock click: drop it so following does not lock as well. */
    private static void takeOffLock() {
        while (KeyBindings.HEADTRACK_LOCK.consumeClick()) {}
    }

    /**
     * A weapon this player launched. Rack-launched rounds carry no owner on the client, so ownership alone left B as the
     * radar lock while flying with the HUD and the press did nothing (user 10-22).
     */
    static boolean launchedByMe(Entity e) {
        return e != null && (MitlFlightRoster.ownedByLocal(e) || LAUNCHED.contains(e.getId()));
    }

    /** No other camera view is in charge (the head-track HUD and sonar are not cameras: flying needs them). */
    static boolean free(Minecraft mc) {
        return mc.screen == null
                && !com.yourname.radaraddon.client.observer.ObserverController.active()
                && !LaserPodClientController.isActive()
                && !DesignatorRtsHudRenderer.rtsModeActive
                && !PeriscopeClientController.isActive
                && !CannonScopeClientController.isActive
                && !CarrierTacticalController.active;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide()) return;
        Minecraft mc = Minecraft.getInstance();
        Entity w = event.getEntity();
        if (mc.player == null || !MissileChaseCamController.isChaseable(w)) return;
        boolean ownerKnown = w instanceof Projectile p && p.getOwner() != null;
        boolean mine = MitlFlightRoster.ownedByLocal(w) || (!ownerKnown && w.distanceToSqr(mc.player) < OWN_SPAWN_RANGE * OWN_SPAWN_RANGE);
        if (!mine) return;
        LAUNCHED.add(w.getId());
        if (!EoTgpClientConfig.weaponCamAuto() || MissileChaseCamController.isActive()) return;
        pendingId = w.getId();
        pendingTicks = 2;
    }
}
