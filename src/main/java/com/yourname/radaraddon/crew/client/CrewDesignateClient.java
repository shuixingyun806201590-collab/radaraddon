package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.CrewDesignatePacket;
import com.yourname.radaraddon.crew.CrewDesignateRules;
import com.yourname.radaraddon.crew.CrewNetwork;
import com.yourname.radaraddon.crew.CrewSeatAssign;
import com.yourname.radaraddon.crew.CrewSeatEntity;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

/**
 * CREW-DES-1 (card 3, user 11-24 GHPC-style commander designation): in the commander's seat the designate key ({@link
 * CrewGunKeys#DESIGNATE}, G) sends the point on his line - the orbit camera's ({@link CrewGunnerCam#commanderLook}) from the
 * camera, else his own view from the eye - against blocks, other ships and entities off the own vehicle, its far end
 * ({@link CrewSightRules#THIRD_RAY}) when nothing is hit. The server checks everything ({@code CrewGun.onDesignate}). Client only.
 * Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewDesignateClient {
    private CrewDesignateClient() {}

    private static int seq;
    /** Last point sent (bench / debug). */
    @Nullable
    public static volatile Vec3 lastSent;

    /** User 11-24 ("车长可以长按右键呼出瞄准圈，让炮塔指向瞄准圈处"): the commander holds the use key (right button) now. */
    private static volatile boolean override;
    private static int heldTicks;

    /** The commander's override is held this tick (his aim circle is drawn; the turret follows it). */
    public static boolean overriding() {
        return override && !CrewOpticalClient.inputOwned();
    }

    /** The player sits in a commander's seat on a ship. */
    static boolean commander(Minecraft mc) {
        return mc.player != null && mc.player.getVehicle() instanceof CrewSeatEntity se && se.seatRole() == CrewSeatAssign.ROLE_COMMANDER
                && CrewGunnerCam.seatShip(mc) != null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        boolean press = false;
        while (CrewGunKeys.DESIGNATE.consumeClick()) press = true;
        boolean cmd = mc.level != null && mc.screen == null && commander(mc);
        boolean optical=CrewOpticalClient.inputOwned();
        boolean hold = cmd && !optical && mc.options.keyUse.isDown();
        if (hold != override) RadarAddonMod.LOGGER.info("[CREW] commander override {}", hold ? "held" : "released");
        if (override && !hold && cmd) {                          // user 11-24: letting go of the override ends it (the gun goes back)
            CrewNetwork.sendToServer(new CrewDesignatePacket(++seq, 0, 0, 0, true));
        }
        override = hold;
        heldTicks = hold ? heldTicks + 1 : 0;
        // the override sends its point at once and then every OVERRIDE_EVERY ticks while held; G sends one
        boolean send = cmd && !optical && (press || hold && (heldTicks == 1 || heldTicks % CrewDesignateRules.OVERRIDE_EVERY == 0));
        if (!send) return;
        Object ship = CrewGunnerCam.seatShip(mc);
        Vec3 p = point(mc, VsPhysics.shipId(ship));
        if (p == null) return;
        lastSent = p;
        CrewNetwork.sendToServer(new CrewDesignatePacket(++seq, p.x, p.y, p.z, false));
        if (press || heldTicks == 1) RadarAddonMod.LOGGER.info("[CREW] designate sent {} {} {}{}", Math.round(p.x), Math.round(p.y), Math.round(p.z),
                hold ? " (override)" : "");
    }

    /** The commander's right button is his override, not vanilla's use / place (on a crew vehicle's commander seat only). */
    @SubscribeEvent
    public static void noUse(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
        if (e.isUseItem() && commander(Minecraft.getInstance())) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    /** The point on the commander's line: blocks / other ships (own ship skipped), entities off the own vehicle; else the far end. */
    @Nullable
    static Vec3 point(Minecraft mc, long ownShip) {
        Vec3 look = CrewGunnerCam.commanderLook(), from;
        if (look != null) {
            from = mc.gameRenderer.getMainCamera().getPosition();
        } else {
            from = mc.player.getEyePosition(1f);
            look = mc.player.getViewVector(1f);
        }
        if (look == null || look.lengthSqr() < 1e-8) return null;
        Vec3 to = from.add(look.normalize().scale(CrewSightRules.THIRD_RAY)), hit = to;
        try {
            BlockHitResult b = org.valkyrienskies.mod.common.world.RaycastUtilsKt.clipIncludeShips(mc.level,
                    new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player), true, ownShip);
            if (b != null && b.getType() != HitResult.Type.MISS) hit = b.getLocation();
        } catch (RuntimeException | LinkageError ex) {
            RadarAddonMod.LOGGER.warn("[CREW] designate: VS ship-aware ray unavailable, using the line's far end", ex);
        }
        EntityHitResult eh = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(mc.player, from, hit,
                new AABB(from, hit).inflate(1), en -> en.isPickable() && !en.isSpectator() && !CrewGunView.ownVehicle(mc, en, ownShip),
                from.distanceToSqr(hit));
        return eh != null ? eh.getLocation() : hit;
    }
}
