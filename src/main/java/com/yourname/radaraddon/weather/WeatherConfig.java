package com.yourname.radaraddon.weather;

import net.minecraftforge.common.ForgeConfigSpec;
public final class WeatherConfig {
 public static final ForgeConfigSpec SPEC;
 private static final ForgeConfigSpec.BooleanValue SERVER,PRECIPITATION,CLOUD_GROUND_SHADOWS;
 static{var b=new ForgeConfigSpec.Builder();SERVER=b.comment("Server: regional weather shared with clients, in the overworld.").define("regionalWeather",true);
  PRECIPITATION=b.comment("Client: batched regional rain/snow and continuous rain audio; unsupported/failed cloud rendering falls back to vanilla.").define("regionalPrecipitation",true);
  CLOUD_GROUND_SHADOWS=b.comment("Client: ground shading from independent volume clouds. Disable only this effect for a cloud-shadow performance comparison; clouds, rain and thunder keep their own settings.").define("volumeCloudGroundShadows",true);SPEC=b.build();}
 private WeatherConfig(){}
 public static boolean server(){return SERVER.get();}
 public static boolean precipitation(){return PRECIPITATION.get();}
 public static boolean cloudGroundShadows(){return CLOUD_GROUND_SHADOWS.get();}
}
