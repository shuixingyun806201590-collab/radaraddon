package com.yourname.radaraddon.client.ponder;

import com.simibubi.create.foundation.ponder.PonderRegistrationHelper;
import com.simibubi.create.foundation.ponder.PonderRegistry;
import com.simibubi.create.foundation.ponder.PonderStoryBoardEntry;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.ModList;

/**
 * 注册 radaraddon 思索情景（Create Ponder）。
 * <p>
 * 不用 {@code addStoryBoard(ResourceLocation,...)}：缺 Registrate 时会跟
 * {@code ItemProviderEntry} 重载打架。改为 createStoryBoardEntry + PonderRegistry。
 */
public final class RadarAddonPonderIndex {

    private static final PonderRegistrationHelper HELPER =
            new PonderRegistrationHelper(RadarAddonMod.MOD_ID);

    private RadarAddonPonderIndex() {}

    public static void register() {
        if (!ModList.get().isLoaded("create")) return;

        ResourceLocation display = id("sensor_display");
        add(display, "sensor_display/intro", SensorDisplayScenes::intro);
        add(display, "sensor_display/bind", SensorDisplayScenes::bind);

        ResourceLocation search = id("search_radar");
        add(search, "search_radar/intro", RadarScenes::searchIntro);

        ResourceLocation tracking = id("tracking_radar");
        add(tracking, "tracking_radar/intro", RadarScenes::trackingIntro);

        ResourceLocation airborne = id("airborne_radar");
        add(airborne, "airborne_radar/intro", RadarScenes::airborneIntro);

        ResourceLocation sonar = id("sonar");
        add(sonar, "sonar/intro", RadarScenes::sonarIntro);

        ResourceLocation designator = id("coordinate_designator");
        add(designator, "coordinate_designator/intro", RadarScenes::designatorIntro);

        ResourceLocation telegraph = id("engine_telegraph");
        add(telegraph, "engine_telegraph/intro", BridgeScenes::telegraphIntro);

        ResourceLocation steering = id("steering_gear");
        add(steering, "steering_gear/intro", BridgeScenes::steeringIntro);
    }

    private static ResourceLocation id(String path) {
        return new ResourceLocation(RadarAddonMod.MOD_ID, path);
    }

    private static void add(ResourceLocation component, String schematic,
                            PonderStoryBoardEntry.PonderStoryBoard board) {
        PonderStoryBoardEntry entry = HELPER.createStoryBoardEntry(board, schematic, component);
        PonderRegistry.addStoryBoard(entry);
    }
}
