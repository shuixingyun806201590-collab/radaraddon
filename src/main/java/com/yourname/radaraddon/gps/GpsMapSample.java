package com.yourname.radaraddon.gps;

/** One explicitly predicted base-terrain sample, never an observed block or collision surface. */
public record GpsMapSample(int wx,int wz,int step,int argb,int y) {}
