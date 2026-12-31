package com.yourname.radaraddon.campaign.soldier.client;

import com.yourname.radaraddon.audio.RadarAudioClient;
import com.yourname.radaraddon.client.ClientRecoilHandler;
import com.yourname.radaraddon.init.ModSounds;
import com.yourname.radaraddon.network.SoldierFlashPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class SoldierFlashHud {
    private static ClientLevel world;
    private static SoldierFlashFade fade;
    private static final RandomSource RANDOM = RandomSource.create();

    private SoldierFlashHud() {}

    public static void receive(SoldierFlashPacket packet) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.player.isSpectator()) return;
        if (world != mc.level || fade == null) {
            world = mc.level;
            fade = new SoldierFlashFade();
        }
        if (!fade.expose(world.getGameTime() + (double)mc.getFrameTime(), packet.intensity(), packet.durationTicks())) return;
        float strength = (float)Math.sqrt(packet.intensity());
        ClientRecoilHandler.triggerScreenShake(3.6f * strength, -Math.round(8 + 22 * strength));
        var sound = new SimpleSoundInstance(ModSounds.STUN_GRENADE_RING.get().getLocation(),
                SoundSource.PLAYERS, .65f * strength, 1f, RANDOM, false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        if (!RadarAudioClient.play(sound, 2, false)) mc.getSoundManager().playDelayed(sound, 2);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void draw(RenderGuiEvent.Post e) {
        if (fade == null) return;
        var mc = Minecraft.getInstance();
        if (world != mc.level || mc.player == null || !mc.player.isAlive() || mc.player.isSpectator()) {
            clear();
            return;
        }
        float alpha = fade.alpha(world.getGameTime() + (double)e.getPartialTick());
        if (alpha <= 0) {
            clear();
            return;
        }
        int opacity = Math.round(alpha * 255);
        if (opacity > 0) e.getGuiGraphics().fill(0, 0, e.getWindow().getGuiScaledWidth(),
                e.getWindow().getGuiScaledHeight(), 1000, (opacity << 24) | 0xFFFFFF);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    private static void clear() { world = null; fade = null; }
}
