package com.yourname.radaraddon.client.observer.replay;

/** Presentation lighting only: replay files do not contain historical weather or sky time. */
public enum ReplaySkyStyle {
    DAY("晴天"), DUSK("黄昏"), NIGHT("夜景"), OFF("关闭");
    private final String label;
    ReplaySkyStyle(String label) { this.label=label; }
    public String label() { return "天空 "+label; }
    public ReplaySkyStyle next() { return values()[(ordinal()+1)%values().length]; }
}
