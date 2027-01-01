package com.yourname.radaraddon.weather.client;

import com.yourname.radaraddon.client.NukeFalloutClient;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import com.yourname.radaraddon.dhground.client.cloud.CumulusRenderer;
import com.yourname.radaraddon.dhground.client.cloud.RegionalPrecipitationRenderer;
import com.yourname.radaraddon.weather.RegionalWeatherAccess;
import com.yourname.radaraddon.weather.WeatherSample;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ViewportEvent;

/** Local audio and optics share one loaded-column observation per client tick.
 * No world access in the full-screen shader or additional weather packets. */
public final class WeatherAtmosphere {
    private WeatherAtmosphere() {}
    private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
    private static final AtmosphereMixer MIX = new AtmosphereMixer();
    private static float rain, storm, mist, shelter, daylight;
    private static double x, y, z;
    private static boolean sampled;
    private static boolean raining;
    private static float fogEnvelope;

    public static float rain() { return rain; }
    public static float storm() { return storm; }
    public static float shelter() { return shelter; }
    public static float valleyMist() { return WonderAtmosphereClient.mist(); }

    static void reset() {
        sampled = false;
        raining = false;
        fogEnvelope = 0;
        rain = storm = mist = shelter = 0;
    }

    static void tick(ClientLevel level, Vec3 eye, WeatherSample weather, float localRain) {
        if (!RegionalWeatherAccess.enabled(level) || !RegionalPrecipitationRenderer.active()
                || !Double.isFinite(eye.x) || !Double.isFinite(eye.y) || !Double.isFinite(eye.z)
                || !Float.isFinite(localRain) || !Double.isFinite(weather.storm) || !Double.isFinite(weather.lowMist)) {
            reset();
            return;
        }
        boolean jump = !sampled || eye.distanceToSqr(x,y,z) > 64*64;
        x = eye.x; y = eye.y; z = eye.z;
        int bx = Mth.floor(x), bz = Mth.floor(z);
        boolean covered = false;
        if (localRain > .01f) {
            var chunk = RegionalWeatherAccess.loaded(level,bx,bz);
            if (chunk == null) localRain = 0;
            else {
                int roof = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING,bx & 15,bz & 15) + 1;
                POS.set(bx,Math.max(roof,Mth.floor(y)),bz);
                if (chunk.getNoiseBiome(bx >> 2,POS.getY() >> 2,bz >> 2).value()
                        .getPrecipitationAt(POS) != Biome.Precipitation.RAIN) localRain = 0;
                if (localRain > .01f && y < roof) {
                    // The synced column includes leaves and open fluids. Check the actual
                    // hit in this loaded chunk, not the drip cache or a server-only heightmap.
                    covered = solidRoof(chunk.getBlockState(POS.set(bx,roof-1,bz)));
                    int overhead = Mth.floor(y) + 1;
                    if (!covered && overhead < roof-1)
                        covered = solidRoof(chunk.getBlockState(POS.set(bx,overhead,bz)));
                }
            }
        }
        if (!covered && localRain > .01f) covered = RegionalPrecipitationRenderer.underShip(level, eye);
        float rate = jump ? 1 : .16f;
        // Damp optical strength separately: a single heavy tick otherwise
        // exceeds the mixer's full-wet threshold even after smoothing rain.
        if (jump) { raining = false; fogEnvelope = 0; }
        raining = localRain > (raining ? .01f : .018f);
        float target = raining ? Mth.clamp((localRain-.01f)/.12f,0,1) : 0;
        // 1-exp(-.05/tau) at 20 ticks/s, tau=.31 s in, .42 s out.
        fogEnvelope = Mth.lerp(target > fogEnvelope ? .149f : .112f, fogEnvelope, target);
        rain = Mth.lerp(rate, rain, localRain);
        storm = Mth.lerp(rate, storm, (float)weather.storm);
        mist = Mth.lerp(rate, mist, (float)weather.lowMist);
        shelter = Mth.lerp(rate, shelter, covered ? 1 : 0);
        daylight = Mth.clamp(.5f + 1.1f*Mth.cos(level.getSunAngle(0)),0,1);
        sampled = true;
    }

    private static boolean solidRoof(BlockState state) {
        // Use only the material predicate (solid even when waterlogged), never build a heightmap.
        return Heightmap.Types.OCEAN_FLOOR.isOpaque().test(state)
                && !(state.getBlock() instanceof LeavesBlock) && !state.is(BlockTags.LEAVES);
    }

    /** Returned scratch is valid until the next call on the client thread. */
    public static AtmosphereMixer current(Camera camera) {
        float ash = NukeFalloutClient.at(camera);
        boolean weather = sampled && rain > .01f && camera.getFluidInCamera()==FogType.NONE
                && camera==Minecraft.getInstance().gameRenderer.getMainCamera()
                && camera.getPosition().distanceToSqr(x,y,z)<64*64 && !ShaderPipelineCompat.shadowPass();
        // Regional rain can be disabled independently of fallout.
        if (!sampled && ash > 0 && Minecraft.getInstance().level != null) {
            daylight = Mth.clamp(.5f + 1.1f*Mth.cos(Minecraft.getInstance().level.getSunAngle(0)),0,1);
        }
        MIX.set(weather ? rain : 0, storm, mist, daylight, shelter, ash, fogEnvelope);
        return MIX;
    }

    public static AtmosphereMixer distant() {
        return current(Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    // One LOWEST-priority handler for both effects. Do not extend blindness or alter underwater fog.
    public static void fog(ViewportEvent.RenderFog event) {
        if (event.getType()!=FogType.NONE) return;
        AtmosphereMixer m = current(event.getCamera());
        // The volumetric compositor resolves the closest of all three depths.
        // Shrinking the native range as well would cull whole chunks and give
        // the same pixel two unrelated radial cutoffs. Retain a Forge fallback.
        float fallback = CumulusRenderer.active() ? 0 : m.ashWeight;
        if (m.rainWeight<=0 && fallback<=0) return;
        float end = m.fogEnd(event.getFarPlaneDistance(), fallback);
        float start = m.fogStart(event.getNearPlaneDistance(), end, fallback);
        if (end == event.getFarPlaneDistance() && start == event.getNearPlaneDistance()) return;
        event.setFarPlaneDistance(end);
        event.setNearPlaneDistance(start);
        event.setCanceled(true);
    }

    public static void color(ViewportEvent.ComputeFogColor event) {
        AtmosphereMixer m = current(event.getCamera());
        if (m.weight<=0) return;
        event.setRed(Mth.lerp(m.weight,event.getRed(),m.red));
        event.setGreen(Mth.lerp(m.weight,event.getGreen(),m.green));
        event.setBlue(Mth.lerp(m.weight,event.getBlue(),m.blue));
    }
}
