package com.yourname.radaraddon.client;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.FalloutZone;
import com.yourname.radaraddon.campaign.NukeFalloutPacket;
import com.yourname.radaraddon.campaign.soldier.GasMaskItem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import com.yourname.radaraddon.weather.client.WeatherAtmosphere;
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
    // Never use visual persistence for masks, terrain tint, audio or dose.
    private static final FalloutExposure FILM = new FalloutExposure();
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
        FILM.reset();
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
        FILM.tick(amount);
        haze+=.21f*(amount-haze);
        if (haze>0 && haze<.001f) {
            FalloutSky.clear();
            haze=0;
        }
        float doseRate=0;
        if (FalloutTint.current.length>0) {
            var listener=com.yourname.radaraddon.vs2.VsPhysics.viewerPosition(mc.player);
            doseRate=(float)FalloutTint.strength(FalloutTint.current,listener.x,listener.z);
        }
        NukeAudio.update(haze,doseRate,GasMaskItem.wornBy(mc.player) && mc.player.isAlive() && !mc.player.isSpectator());
        if (haze>0) FalloutSky.tick(world,eye);
    }

    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent event) {
        if (event.phase==TickEvent.Phase.START && world!=null && !Minecraft.getInstance().isPaused())
            NukeAudio.subTick(event.renderTickTime);
    }

    /** Smooth the main world view only. Never leak grading into shadow or auxiliary cameras. */
    public static float filmIntensity(Camera camera, float partialTick) {
        float exposure=FILM.sample(partialTick);
        if (exposure<=0 || world==null || camera!=Minecraft.getInstance().gameRenderer.getMainCamera()
                || camera.getFluidInCamera()!=FogType.NONE || ShaderPipelineCompat.shadowPass()) return 0;
        return exposure;
    }

    public static float at(Camera camera) {
        if (haze==0 || camera.getFluidInCamera()!=FogType.NONE || ShaderPipelineCompat.shadowPass()) return 0;
        var p=camera.getPosition();
        // Periscope, drone and nested view passes must not inherit a different location's haze.
        return Math.min(haze, (float)FalloutTint.strength(FalloutTint.current,p.x,p.z));
    }

    @SubscribeEvent(priority=EventPriority.LOWEST,receiveCanceled=true)
    public static void fog(ViewportEvent.RenderFog event) {
        WeatherAtmosphere.fog(event);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void color(ViewportEvent.ComputeFogColor event) {
        WeatherAtmosphere.color(event);
    }

    @SubscribeEvent(priority=EventPriority.HIGH)
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || world==null) return;
        float s=at(event.getCamera());
        if (s>.003f) FalloutSky.draw(event,world,s);
    }
}
