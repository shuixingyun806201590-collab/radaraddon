package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.CrewSightRules;
import com.yourname.radaraddon.crew.backend.TurretEye;
import com.yourname.radaraddon.turret.TurretRingBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

/**
 * User 11-19 (the grey barrel filled the lower 40% of the M1 sight): while this client's crew sight is open it does not draw
 * its own gun (the gun entity), its own turret's turning part (ring, plates and the live blocks' stand-ins) or the block
 * entity models of the turret's live blocks / the CBC mount ({@link CrewSightRules#hides}); asked by two client mixins
 * (Create's contraption render check, the block-entity render dispatcher). What to hide is read once a client tick. Other
 * players see everything as before. Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewSightHide {
    private CrewSightHide() {}

    private static final int NONE = Integer.MIN_VALUE;
    private static volatile int gunId = NONE, partId = NONE;
    @Nullable
    private static volatile TurretRingBlockEntity ring;
    @Nullable
    private static volatile BlockPos mount;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        PitchOrientedContraptionEntity poce = CrewGunView.active() ? CrewGunView.gunEntity(mc) : null;
        if (poce == null) {
            gunId = NONE;
            partId = NONE;
            ring = null;
            mount = null;
            return;
        }
        gunId = poce.getId();
        TurretRingBlockEntity r = TurretEye.ringOf(poce);
        ring = r;
        var part = r == null ? null : r.part();
        partId = part == null ? NONE : part.getId();
        mount = r == null && poce.getController() instanceof BlockEntity be ? be.getBlockPos().immutable() : null;
    }

    /** A contraption entity this client does not draw now (its own gun / turret part in an open sight). */
    public static boolean hidesEntity(Entity e) {
        if (e != null && com.yourname.radaraddon.dhground.client.VesselRenderer.replacesPart(e.getId())) return true;
        if (e == null || gunId == NONE || !CrewGunView.active()) return false;
        int id = e.getId();
        return CrewSightRules.hides(true, id == gunId, id == partId, false);
    }

    /** A block entity whose model this client does not draw now (the turret's live blocks, the CBC mount, in an open sight). */
    public static boolean hidesBlockEntity(BlockEntity be) {
        if (be != null && com.yourname.radaraddon.dhground.client.VesselRenderer.replacesBlock(be)) return true;
        if (be == null || gunId == NONE || !CrewGunView.active()) return false;
        TurretRingBlockEntity r = ring;
        BlockPos p = be.getBlockPos();
        return CrewSightRules.hides(true, false, false, r != null && r.isLive(p) || p.equals(mount));
    }
}
