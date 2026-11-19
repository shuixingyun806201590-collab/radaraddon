package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.crew.client.CrewGunKeys;
import com.yourname.radaraddon.crew.client.CrewGunView;
import com.yourname.radaraddon.crew.client.ScopeKeyRules;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * SCOPE-M1 (card 3.5, user 11-18 Q2): while an M1 sight is open (the crew's or a lone modern scope) and no screen is up, the
 * vanilla inventory / chat / command keys' clicks are eaten when they share a key with the rangefinder or thermal key (rebound
 * elsewhere: not eaten). ClientTickEvent START runs before {@code Minecraft.handleKeybinds} in the same tick (review 8.1.1), so
 * the screens never open. Esc (KeyboardHandler, no mapping), F1-F12, Shift and number keys are never touched; the sight closing
 * stops it the same tick. In the scope package (crew/ never references the lone scope's controller). Client only. Top-level.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, value = Dist.CLIENT)
public final class ScopeKeySwallow {
    private ScopeKeySwallow() {}

    private static int swallowed;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.START) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        boolean open = CrewGunView.m1Open() || CannonScopeClientController.isModernOpen();
        KeyMapping[] ours = {CrewGunKeys.LASE, CrewGunKeys.THERMAL};
        for (KeyMapping v : new KeyMapping[]{mc.options.keyInventory, mc.options.keyChat, mc.options.keyCommand}) {
            if (!ScopeKeyRules.swallow(open, mc.screen != null, v.getKey().getValue(), keys(ours))) continue;
            while (v.consumeClick()) swallowed++;
        }
    }

    private static int[] keys(KeyMapping[] ms) {
        int[] out = new int[ms.length];
        for (int i = 0; i < ms.length; i++) out[i] = ms[i].isUnbound() ? Integer.MIN_VALUE : ms[i].getKey().getValue();
        return out;
    }

    /** Tests / logs: vanilla clicks eaten so far. */
    public static int swallowed() {
        return swallowed;
    }
}
