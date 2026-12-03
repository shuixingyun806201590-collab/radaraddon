package com.yourname.radaraddon.weather;

import net.minecraftforge.common.ForgeConfigSpec;
public final class WeatherConfig {
 public static final ForgeConfigSpec SPEC;
 private static final ForgeConfigSpec.BooleanValue SERVER,PRECIPITATION;
 static{var b=new ForgeConfigSpec.Builder();SERVER=b.comment("Server: regional weather shared with clients, in the overworld.").define("regionalWeather",true);
  PRECIPITATION=b.comment("Client: batched regional rain/snow and continuous rain audio; unsupported/failed cloud rendering falls back to vanilla.").define("regionalPrecipitation",true);SPEC=b.build();}
 private WeatherConfig(){}
 public static boolean server(){return SERVER.get();}
 public static boolean precipitation(){return PRECIPITATION.get();}
}
