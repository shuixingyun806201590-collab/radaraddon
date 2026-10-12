package com.yourname.radaraddon.client.screen;

import com.yourname.radaraddon.client.worldmap.WorldMapView;
import net.minecraft.util.Mth;

/**
 * 射击计算机地图视角。底层就是机载火控那套 {@link WorldMapView}。
 * 独立顶层类，禁止做成 Screen 内部类。
 */
public final class NavalFcPlotView {
    public boolean follow = true;
    public final WorldMapView map = new WorldMapView();

    public void fit(double ox, double oz, double pxPerBlock) {
        map.center(ox, oz);
        map.pxPerBlock = Mth.clamp(pxPerBlock, 0.008, 8.0);
    }

    public void zoomAt(double mx, double my, int plotX, int plotY, int plotSize, double factor) {
        map.zoomAt(mx, my, plotX, plotY, plotSize, plotSize, factor);
        follow = false;
    }

    public void panPixels(double dx, double dy) {
        map.panPixels(dx, dy);
        follow = false;
    }
}
