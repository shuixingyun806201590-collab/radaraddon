package com.yourname.radaraddon.dhground.client.cloud;

import com.yourname.radaraddon.weather.*;
import com.yourname.radaraddon.weather.client.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;

/** Calls the actual prepare entry and coverage helper; never copies their decisions. */
public final class SkyFlashChecks {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final TickEvent.ClientTickEvent END = new TickEvent.ClientTickEvent(TickEvent.Phase.END);
    private static int checks;
    private static long selected;
    private static StormFlash source;
    private static void ok(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }
    private static void select() {
        StormFlash[] events = new StormFlash[4];
        for (int i = 0; i < 4; i++) events[i] = new StormFlash();
        WeatherSample sample = new WeatherSample();
        for (long t = 1000; t < 5000 && source == null; t++) {
            int count = StormFlashField.fill(t, -494802, -247838, events, sample);
            for (int i = 0; i < count; i++) if (events[i].intensity(t, .5) > .28) {
                source = events[i]; selected = t; break;
            }
        }
        ok(source != null, "actual production field supplies an active strong flash");
    }
    private static void reset(double distance, double y) {
        StormWeatherVisual.release();
        MC.level = null; StormThunderAudio.tick(END); MC.getSoundManager().reset();
        MC.level = new ClientLevel(); MC.level.time = selected;
        MC.player = new LocalPlayer(); MC.player.eye = new Vec3(0, 64, 0);
        MC.gameRenderer.getMainCamera().position = new Vec3(source.x, y, source.z + distance);
        CumulusRenderer.enabled = WeatherClientState.enabled = RegionalWeatherAccess.enabled = true;
        RegionalWeatherAccess.realField = false; RegionalWeatherAccess.region = (x,z) -> true;
        RegionalWeatherAccess.samples = 0;
        StormCloudFootprint.ready = StormCloudFootprint.column = true;
        StormCloudFootprint.bottom = 500; StormCloudFootprint.calls = 0;
        VsPhysics.worldPosition = null; VsPhysics.shipyard = VsPhysics.unavailable = false;
        VsPhysics.viewerQueries = 0;
        CloudPrefixVolume.available = false; CloudPrefixVolume.requests = 0;
    }
    private static void prepare() { StormWeatherVisual.prepare(new RenderLevelStageEvent()); }
    private static void dark(String message) {
        prepare(); ok(MC.level.flash == 0 && MC.level.writes == 0, message);
    }
    private static void helperInvalid() {
        reset(1500, 64); var eye = MC.gameRenderer.getMainCamera().getPosition();
        ok(StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "covered helper positive control");
        ok(!StormSkyFlashCoverage.allows(null, selected, source, eye), "null world rejects sky flash");
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, null, eye), "null source rejects sky flash");
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, null), "null eye rejects sky flash");
        for (double bad : new double[]{Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, new Vec3(bad,64,source.z)), "invalid camera X rejected");
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, new Vec3(source.x,bad,source.z)), "invalid camera Y rejected");
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, new Vec3(source.x,64,bad)), "invalid camera Z rejected");
            double saved = source.x; source.x = bad;
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "invalid source X rejected"); source.x = saved;
            saved = source.y; source.y = bad;
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "invalid source Y rejected"); source.y = saved;
            saved = source.z; source.z = bad;
            ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "invalid source Z rejected"); source.z = saved;
        }
        long born = source.born;
        source.born = selected + 1;
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "future flash rejects sky lighting");
        source.born = selected - 19;
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "expired flash rejects sky lighting");
        source.born = Long.MIN_VALUE;
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, eye), "overflow age rejects sky lighting");
        source.born = born;
        RegionalWeatherAccess.samples = 0; StormCloudFootprint.calls = 0;
        ok(!StormSkyFlashCoverage.allows(MC.level, selected, source, new Vec3(source.x,64,source.z+2000.25)), "out of range helper rejects before expensive coverage");
        ok(RegionalWeatherAccess.samples == 0 && StormCloudFootprint.calls == 0, "far flash performs no cloud or regional sampling");
        ok(StormSkyFlashCoverage.allows(MC.level, selected, source, new Vec3(source.x,64,source.z+2000)), "two kilometre boundary is inclusive");
        ok(RegionalWeatherAccess.samples <= 6 && StormCloudFootprint.calls == 1, "near flash coverage is bounded including event wind advection");
    }
    private static void run(String mode) {
        reset(1500, 64);
        switch (mode) {
            case "near" -> {
                prepare(); ok(MC.level.flash == 2 && MC.level.writes == 1, "near covered flash keeps short vanilla response");
                ok(StormWeatherVisual.program() != null, "near visible bolt remains without compute prefix");
            }
            case "edge" -> {
                reset(2000,64);prepare();ok(MC.level.flash==2&&MC.level.writes==1,"covered flash at two kilometres still lights locally");
            }
            case "outside_edge" -> {reset(2000.25,64);dark("beyond two kilometres cannot brighten the whole scene");}
            case "far" -> {
                reset(4000,64);dark("four kilometre flash cannot brighten the whole scene");
                ok(StormWeatherVisual.program()!=null,"distant visible bolt remains even without a sky flash");
                ok(CloudPrefixVolume.requests>0,"distant bolt still requests normal cloud occlusion");
            }
            case "no_cloud" -> {StormCloudFootprint.column=false;dark("near storm with no actual cloud overhead cannot brighten the scene");}
            case "unready_cloud" -> {StormCloudFootprint.ready=false;dark("missing cloud shape fails closed for global lighting");}
            case "inside" -> {reset(1500,500);dark("camera inside cloud is excluded from global sky flashes");}
            case "above" -> {reset(1500,2500);dark("camera above cloud is excluded from global sky flashes");}
            case "dry_listener" -> {RegionalWeatherAccess.region=(x,z)->z<source.z+200;dark("dry camera cannot inherit another storm's global sky flash");}
            case "dry_source" -> {RegionalWeatherAccess.region=(x,z)->z>source.z+400;dark("dissipated source cannot brighten a different storm");}
            case "gap" -> {RegionalWeatherAccess.region=(x,z)->z<source.z+400||z>source.z+600;dark("separate storm regions cannot share global sky lighting");}
            case "camera_outside" -> {
                MC.player.eye=new Vec3(source.x,64,source.z);
                RegionalWeatherAccess.region=(x,z)->z<source.z+200;
                dark("visual global lighting follows the camera rather than a covered player");
            }
            case "camera_inside" -> {
                MC.player.eye=new Vec3(source.x,64,source.z+10000);
                RegionalWeatherAccess.region=(x,z)->z<source.z+2000;
                prepare();ok(MC.level.flash==2,"covered camera keeps local flash with detached player elsewhere");
            }
            case "repeat" -> {
                prepare();int writes=MC.level.writes;ok(writes==1,"short flash starts once");
                for(int i=0;i<300;i++)prepare();
                ok(MC.level.writes==writes,"render rate cannot extend global flashes");
            }
            case "stronger" -> {MC.level.flash=9;prepare();ok(MC.level.flash==9&&MC.level.writes==0,"existing vanilla flash is never shortened or overwritten");}
            case "owner_disabled" -> {CumulusRenderer.enabled=false;dark("non-owned rendering cannot inject global flashes");}
            case "weather_disabled" -> {RegionalWeatherAccess.enabled=false;dark("disabled regional weather cannot inject global flashes");}
            case "weather_unready" -> {WeatherClientState.enabled=false;dark("unsynchronised weather cannot inject global flashes");}
            case "world" -> {
                prepare();ok(MC.level.writes==1,"first world emits one local flash");
                var old=MC.level;MC.level=new ClientLevel();MC.level.time=selected;
                RegionalWeatherAccess.region=(x,z)->false;
                dark("new world does not inherit a former world's covered global flash");
                ok(old.writes==1,"world change never mutates the old world again");
            }
            case "reload" -> {
                prepare();StormWeatherVisual.release();
                ok(StormWeatherVisual.program()==null&&!StormWeatherVisual.needsDraw(),"release drops active lightning render state");
                StormCloudFootprint.ready=false;MC.level.flash=0;MC.level.writes=0;
                dark("resource reload without shape cannot relight the whole scene");
            }
            case "invalid" -> helperInvalid();
            default -> throw new IllegalArgumentException(mode);
        }
    }
    public static void main(String[] args) {
        select();run(args[0]);
        System.out.println("PASS "+args[0]+" assertions="+checks+" actual prepare/helper; tick="+selected+" source="+source.x+","+source.y+","+source.z);
    }
}
