package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Crew-only hotbar keys: the server's selection, real store counts and ram lock, also outside the sight. */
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

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null) return;
        CrewGunStatusPacket s = current(mc);
        if (s == null) return;
        var g = e.getGuiGraphics();
        int x = g.guiWidth() / 2 - 61, y = g.guiHeight() - 105;
        boolean locked = (s.flags & CrewGunStatusPacket.F_AMMO_LOCKED) != 0;
        int selected = (s.flags & (locked && (s.flags & CrewGunStatusPacket.F_SHOT_KNOWN) != 0
                ? CrewGunStatusPacket.F_SHOT_HE : CrewGunStatusPacket.F_HE)) != 0 ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            int left = x + i * 63, count = i == 0 ? s.ap : s.he;
            int border = i == selected ? locked ? 0xFFFFC864 : 0xFF91C6A1 : 0xFF606967;
            g.fill(left, y, left + 59, y + 47, border);
            g.fill(left + 1, y + 1, left + 58, y + 46, 0xE0212827);
            var item = ForgeRegistries.ITEMS.getValue(new ResourceLocation("createbigcannons", i == 0 ? "ap_shot" : "he_shell"));
            if (item != null) g.renderItem(new ItemStack(item), left + 22, y + 6);
            g.drawString(mc.font, mc.options.keyHotbarSlots[i].getTranslatedKeyMessage(), left + 4, y + 4, border, false);
            g.drawCenteredString(mc.font, Component.translatable(i == 0 ? "crew.radaraddon.ammo_ap" : "crew.radaraddon.ammo_he"), left + 30, y + 25, 0xFFE0E5E2);
            g.drawCenteredString(mc.font, Integer.toString(count), left + 30, y + 35, count > 0 ? 0xFFFFFFFF : 0xFF8A8D8C);
        }
        g.drawCenteredString(mc.font, Component.translatable(locked ? "crew.radaraddon.ammo_locked_short" : "crew.radaraddon.ammo_choose"),
                g.guiWidth() / 2, y - 12, locked ? 0xFFFFC864 : 0xFFD0D9D4);
    }
}
