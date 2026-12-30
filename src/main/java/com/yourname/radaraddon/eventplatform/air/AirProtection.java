package com.yourname.radaraddon.eventplatform.air;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import com.yourname.radaraddon.eventplatform.EventPlatform;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.level.PistonEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Defend only configured emplacements, including the physical launcher cells. */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class AirProtection {
    private AirProtection() {}

    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) EventAir.forget(p.getUUID());
    }
    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) EventAir.forget(p.getUUID());
    }

    @SubscribeEvent public static void breaking(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel l)) return;
        if (e.getPlayer() instanceof ServerPlayer p && p.hasPermissions(2) && p.isShiftKeyDown()
                && !(p instanceof net.minecraftforge.common.util.FakePlayer)) {
            var n=EventAir.registered(l,e.getPos());
            if (n==null || n.cycle.retired || n.managed && !EventAir.protectedNode(l,e.getPos())) return;
            // Placed fixtures remove their stamped parts. A hand-bound device breaks normally.
            if (n.managed) e.setCanceled(true);
            if (EventAir.remove(l.getServer(),n.id)) EventPlatform.notice(p,"已永久注销节点 "+n.id);
            return;
        }
        if (!EventAir.protectedNode(l,e.getPos())) return;
        var n=EventAir.registered(l,e.getPos());
        if (n==null || !(e.getPlayer() instanceof ServerPlayer p) || !EventPlatform.active(l.getServer())
                || !AirRules.hostile(n.side,EventPlatform.team(p))) e.setCanceled(true);
    }
    @SubscribeEvent public static void use(PlayerInteractEvent.RightClickBlock e) {
        if (e.getLevel() instanceof ServerLevel l && EventAir.protectedNode(l,e.getPos())) e.setCanceled(true);
    }
    @SubscribeEvent public static void push(PistonEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel l) || !EventAir.hasNodes(l)) return;
        var move=e.getStructureHelper();
        if (move==null || !move.resolve()) return;
        for (var p:move.getToPush()) if (EventAir.protectedNode(l,p)) {e.setCanceled(true);return;}
        for (var p:move.getToDestroy()) if (EventAir.protectedNode(l,p)) {e.setCanceled(true);return;}
    }
}
