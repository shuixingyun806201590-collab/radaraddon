package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Crew-only numeric ammo input. Graphical slots and the confirmed ram lock live in CrewCombatCards. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class CrewAmmoHud {
    private CrewAmmoHud() {}

    private static CrewGunStatusPacket current(Minecraft mc) {
        if(CrewOpticalClient.inputOwned())return null;
        if (mc.player == null || mc.level == null || mc.player.isSpectator() || !mc.player.isAlive()
                || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell() == null
                || (seat.seatRole() != CrewSeatAssign.ROLE_GUNNER && seat.seatRole() != CrewSeatAssign.ROLE_COMMANDER)
                || !CrewGunView.statusFresh()) return null;
        CrewGunStatusPacket s = CrewGunView.status();
        Object ship = VsPhysics.shipAt(mc.level, seat.seatCell());
        return s.ammoSelection && ship != null && VsPhysics.shipId(ship) == s.shipId && s.state != CrewGunRules.NO_GUN ? s : null;
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        // START precedes Minecraft.handleKeybinds: these presses never also change the held hotbar item.
        if (e.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) return;
        CrewGunStatusPacket s = current(mc);
        if (s == null) return;
        for (int i = 0; i < 2; i++) {
            boolean pressed = false;
            while (mc.options.keyHotbarSlots[i].consumeClick()) pressed = true;
            if (pressed) CrewNetwork.sendToServer(new CrewAmmoSelectPacket(s.shipId, i,s.weaponEpoch));
        }
    }


}
