package com.yourname.radaraddon.weather.server;

import com.yourname.radaraddon.weather.WeatherTimeline;

/** Server thread only; no world references in values. */
final class WeatherServerState {
    final WeatherTimeline timeline=new WeatherTimeline();
    long lastSync=Long.MIN_VALUE;
    boolean dirty=true;
}
