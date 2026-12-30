package com.yourname.radaraddon.eventplatform.air.client;

/** A snapshot is discarded on the next server update or a world change. */
public record AirMark(double x,double z,float yaw,String label,int radius,int rgb) {}
