package com.yourname.radaraddon.client.thermal;
import java.util.ArrayList;
import java.util.List;
public final class ThermalSectionMesh {
    public final ThermalSectionKey key;
    public final List<ThermalSurfaceQuad> quads=new ArrayList<>();
    public long builtTick,lastWantedTick;
    public ThermalSectionMesh(ThermalSectionKey key,long tick){this.key=key;builtTick=lastWantedTick=tick;}
}
