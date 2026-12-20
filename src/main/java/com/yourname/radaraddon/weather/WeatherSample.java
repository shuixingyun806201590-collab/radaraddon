package com.yourname.radaraddon.weather;

/** Caller-owned reusable output; sampling creates no per-frame objects. */
public final class WeatherSample {
    public double swirlX,swirlZ;
    public double coverage, humidity, storm, variation, rain, lowMist, cloudBase;
}
