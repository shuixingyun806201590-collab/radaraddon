package com.yourname.radaraddon.eventplatform.air;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ExplosionEvent;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Defend only configured emplacements, including the physical launcher cells. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class AirProtection {
    private AirProtection() {}

    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent e) {
        if (e.getLevel() instanceof ServerLevel l && EventAir.protectedNode(l,e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel() instanceof ServerLevel l && EventAir.protectedNode(l,e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public static void blast(ExplosionEvent.Detonate e) {
        if (e.getLevel() instanceof ServerLevel l && EventAir.hasNodes(l))
            e.getAffectedBlocks().removeIf(p->EventAir.protectedNode(l,p));
    }
    @SubscribeEvent public static void push(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel l) || !EventAir.hasNodes(l)) return;
        var move=e.getStructureHelper();
        if (move==null || !move.resolve()) return;
        for (var p:move.getToPush()) if (EventAir.protectedNode(l,p)) {e.setCanceled(true);return;}
        for (var p:move.getToDestroy()) if (EventAir.protectedNode(l,p)) {e.setCanceled(true);return;}
    }
}
