package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.CrewDesignatePacket;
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

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        boolean press = false;
        while (CrewGunKeys.DESIGNATE.consumeClick()) press = true;
        if (!press || mc.player == null || mc.level == null || mc.screen != null) return;
        if (!(mc.player.getVehicle() instanceof CrewSeatEntity se) || se.seatRole() != CrewSeatAssign.ROLE_COMMANDER) return;
        Object ship = CrewGunnerCam.seatShip(mc);
        if (ship == null) return;
        Vec3 p = point(mc, VsPhysics.shipId(ship));
        if (p == null) return;
        lastSent = p;
        CrewNetwork.sendToServer(new CrewDesignatePacket(++seq, p.x, p.y, p.z, false));
        RadarAddonMod.LOGGER.info("[CREW] designate sent {} {} {}", Math.round(p.x), Math.round(p.y), Math.round(p.z));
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
