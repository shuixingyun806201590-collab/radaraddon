package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.FalloutZone;
import com.yourname.radaraddon.campaign.NukeFalloutPacket;
import com.yourname.radaraddon.campaign.soldier.GasMaskItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The server alone advances the campaign clock, even when playing on a paused remote server. */
@Mod.EventBusSubscriber(modid=RadarAddonMod.MOD_ID, value=Dist.CLIENT)
public final class NukeFalloutClient {
    private static ClientLevel world;
    private static FalloutZone[] towns=FalloutTint.NONE;
    private static float haze;
    private NukeFalloutClient() {}

    public static void accept(NukeFalloutPacket packet) {
        var level=Minecraft.getInstance().level;
        if (level==null || level.dimension()!=Level.OVERWORLD) return;
        bind(level);
        var old=FalloutTint.publish(packet.zones());
        towns=packet.towns().toArray(FalloutZone[]::new);
        FalloutRefresh.changed(old,FalloutTint.current);
    }

    private static void bind(ClientLevel level) {
        if (world==level) return;
        FalloutTint.current=towns=FalloutTint.NONE;
        FalloutRefresh.clear();
        if (haze>0) FalloutSky.clear();
        NukeAudio.clear();
        haze=0;
        world=level;
    }

    public static boolean maskAt(double x,double z) {
        for (var d:FalloutTint.current) if (d.contains(x,z)) return true;
        for (var d:towns) if (d.contains(x,z)) return true;
        return false;
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { bind(null); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) { if (event.getLevel()==world) bind(null); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        Minecraft mc=Minecraft.getInstance();
        bind(mc.level);
        if (world==null || mc.isPaused() || mc.player==null) return;
        FalloutRefresh.tick(world);
        var camera=mc.gameRenderer.getMainCamera();
        var eye=camera.getPosition();
        float amount=(float)FalloutTint.strength(FalloutTint.current,eye.x,eye.z);
        haze+=.21f*(amount-haze);
        if (haze>0 && haze<.001f) {
            FalloutSky.clear();
            haze=0;
        }
        NukeAudio.update(haze,GasMaskItem.wornBy(mc.player) && mc.player.isAlive() && !mc.player.isSpectator());
        if (haze>0) FalloutSky.tick(world,eye);
    }

    private static float at(Camera camera) {
        if (haze==0 || camera.getFluidInCamera()!=FogType.NONE || ShaderPipelineCompat.shadowPass()) return 0;
        var p=camera.getPosition();
        // Periscope, drone and nested view passes must not inherit a different location's haze.
        return Math.min(haze, (float)FalloutTint.strength(FalloutTint.current,p.x,p.z));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void fog(ViewportEvent.RenderFog event) {
        float s=at(event.getCamera());
        if (s<=0 || event.getType()!=FogType.NONE) return;
        float far=event.getFarPlaneDistance();
        float target=Math.min(54,far);
        float end=Mth.lerp(s,far,target);
        event.setFarPlaneDistance(end);
        event.setNearPlaneDistance(Math.min(end*.94f,Mth.lerp(s,event.getNearPlaneDistance(),-5)));
        event.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void color(ViewportEvent.ComputeFogColor event) {
        float s=at(event.getCamera());
        if (s<=0) return;
        event.setRed(Mth.lerp(s,event.getRed(),.54f));
        event.setGreen(Mth.lerp(s,event.getGreen(),.404f));
        event.setBlue(Mth.lerp(s,event.getBlue(),.208f));
    }

    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || world==null) return;
        float s=at(event.getCamera());
        if (s>.003f) FalloutSky.draw(event,world,s);
    }
}
