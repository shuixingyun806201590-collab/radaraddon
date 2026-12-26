package com.yourname.radaraddon.campaign.client;

/** Retained between region updates. No per-frame formatting or local time extrapolation. */
final class XaeroFalloutDisc {
    final double x,z,radius;
    final boolean active;
    boolean obscured;
    private int seconds;
    private String label="核辐射 · 待同步";

    XaeroFalloutDisc(double x,double z,double radius,boolean active) {
        this.x=x;
        this.z=z;
        this.radius=radius;
        this.active=active;
    }

    String timer(int ticks) {
        int remaining=(ticks+19)/20;
        if (remaining!=seconds) {
            seconds=remaining;
            label=seconds>0?"核辐射 "+CampaignFrontHud.time(seconds*20L):"核辐射 · 待同步";
        }
        return label;
    }
}
