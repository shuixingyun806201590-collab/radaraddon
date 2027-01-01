package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.client.LaserPodClientController;
import com.yourname.radaraddon.client.MunitionFrameClock;
import com.yourname.radaraddon.client.ParticleWaterDepth;
import com.yourname.radaraddon.client.RwrClientAudio;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.client.eo.FlightPhotoOptics;
import com.yourname.radaraddon.client.hmd.AamWarmupClient;
import com.yourname.radaraddon.client.HeadTrackRenderer;
import com.yourname.radaraddon.dhground.client.DhGroundLandmarks;
import com.yourname.radaraddon.dhground.client.FarFxDepth;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.worldgen.continent.WonderLandmark;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Local, silent, bounded effects. The login catalogue is immutable and shared with FarMesh.
 * No entity or ParticleEngine entries and no terrain queries on render. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class WonderAtmosphereClient {
    private static final WonderAtmosphereState AIR = new WonderAtmosphereState();
    private static final WonderAirSprites SPRITES = new WonderAirSprites();
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final int[] WET_X = new int[25], WET_Y = new int[25], WET_Z = new int[25];
    private static int pools, ticks;
    private static long catalogue, lastFrame;
    private static boolean cave, active, sampled;
    private static double lastX, lastZ;

    private WonderAtmosphereClient() {}

    public static void combat() { if (catalogue != 0) AIR.combat(); }
    static boolean silent() { return AIR.suppressed(); }
    static float mist() { return AIR.mist(); }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
        WonderTitleHud.reset();
    }

    private static void reset() {
        catalogue = lastFrame = 0;
        pools = ticks = 0;
        active = sampled = cave = false;
        WonderTitleHud.suspend();
        AIR.reset();
    }

    /** Covers vanilla / third-party explosions. Never intercept, cancel or play any sound. */
    @SubscribeEvent public static void sound(PlaySoundEvent event) {
        if (catalogue == 0 || event.getSound() == null) return;
        var sound = event.getSound();
        String id = sound.getLocation().getPath();
        if (!(id.contains("explod") || id.contains("explosion") || id.contains("gunshot")
                || id.endsWith(".shot") || id.endsWith("_fire"))) return;
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread() || mc.level == null) return;
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(sound.getX(),sound.getY(),sound.getZ())
                <= 192*192) combat();
    }

    private static boolean fighting(Minecraft mc) {
        return mc.player.hurtTime > 0 || mc.options.keyAttack.isDown() || RwrClientAudio.warning()
                || HeadTrackRenderer.activeRadarPos != null && (HeadTrackRenderer.cachedIlluminated
                || HeadTrackRenderer.cachedMissileThreatActive || !HeadTrackRenderer.cachedLockedIds.isEmpty())
                || AamWarmupClient.isWarm() && AamWarmupClient.isLocked()
                || LaserPodClientController.isActive() && LaserPodClientController.getLockedShipId() != 0
                || FlightPhotoOptics.badge();
    }

    static void tick(Minecraft mc, ClientLevel world, float rain) {
        long id = DhGroundLandmarks.fingerprint();
        if (catalogue != id) reset();
        if (id == 0 || mc.player == null || !VS2ReflectionHelper.isLiveMinecraftLevel(world)) return;
        catalogue = id;
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        boolean jump = !sampled || Math.abs(eye.x-lastX) > 96 || Math.abs(eye.z-lastZ) > 96;
        AIR.tick(world.getDayTime(),rain,fighting(mc),jump);
        sampled = true; lastX = eye.x; lastZ = eye.z;
        var sites = DhGroundLandmarks.all();
        WonderTitleHud.tick(mc,sites,id,silent());
        if (jump || ticks++ % 8 == 0) survey(world,eye);
        active = pools > 0 && AIR.mist() > .01f;
        for (WonderLandmark s : sites) {
            if (s.beaconY() > 0 && eye.distanceToSqr(s.beaconX(),s.beaconY(),s.beaconZ()) <= 3000*3000
                    || s.id()/8 == 1 && eye.distanceToSqr(s.effectX(),s.effectY(),s.effectZ()) <= 3000*3000
                    || eye.distanceToSqr(s.x(),s.y(),s.z()) < 760*760
                    && (s.effectY() > 0 || s.id() < 8 || s.id() >= 56 && cave || AIR.mist() > .01f
                    && (s.id()/8 == 4 || s.id()/8 == 5))) {
                active = true;
                break;
            }
        }
    }

    private static void survey(ClientLevel level, Vec3 eye) {
        int cx = Mth.floor(eye.x), cz = Mth.floor(eye.z);
        var here = RegionalWeatherAccess.loaded(level,cx,cz);
        cave = here != null && here.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING)
                && here.getHeight(Heightmap.Types.MOTION_BLOCKING,cx&15,cz&15) > eye.y+4;
        pools = 0;
        if (AIR.mist() <= .01f || eye.y > 320) return;
        for (int a = -2; a<=2; a++) for (int b = -2; b<=2; b++) {
            int x = (cx & ~31) + a*32 + 16, z = (cz & ~31) + b*32 + 16;
            var chunk = RegionalWeatherAccess.loaded(level,x,z);
            if (chunk == null || !chunk.hasPrimedHeightmap(Heightmap.Types.MOTION_BLOCKING)) continue;
            int h = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,x&15,z&15);
            if (h < 63 || h > 111 || !chunk.getFluidState(POS.set(x,h,z)).is(FluidTags.WATER)) continue;
            WET_X[pools] = x; WET_Y[pools] = h+3; WET_Z[pools++] = z;
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void render(RenderLevelStageEvent event) {
        if (!active || event.getCamera().getFluidInCamera() != FogType.NONE) return;
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_SKY && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        if (ParticleWaterDepth.skipFrame() || ShaderPipelineCompat.shadowPass()) return;
        if (stage == RenderLevelStageEvent.Stage.AFTER_SKY) {
            if (FarFxDepth.enabled()) FarFxDepth.request();
            return;
        }
        var mc = Minecraft.getInstance();
        if (mc.level == null || catalogue != DhGroundLandmarks.fingerprint()
                || event.getCamera() != mc.gameRenderer.getMainCamera()) return;
        long frame = MunitionFrameClock.frameNanos();
        int stride = WonderAtmosphereState.stride(frame-lastFrame);
        lastFrame = frame;
        SPRITES.begin(event.getCamera(),mc.level.getGameTime()+event.getPartialTick(),stride,
                mc.gameRenderer.getRenderDistance(),AIR.mist(),mc.level.getSunAngle(event.getPartialTick()));
        for (WonderLandmark s : DhGroundLandmarks.all()) SPRITES.site(s,cave,silent());
        if (AIR.mist() > .01f) for (int i=0; i<pools; i+=stride)
            SPRITES.pool(WET_X[i],WET_Y[i],WET_Z[i]);
        SPRITES.draw(event);
    }
}
