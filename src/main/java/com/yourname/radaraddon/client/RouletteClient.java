package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.RouletteScreen;
import com.yourname.radaraddon.roulette.RouletteView;
import net.minecraft.client.Minecraft;

/** ROULETTE-1 客户端入口：收到状态就交给打开着的轮盘界面（没开就只记下）。顶层类。 */
public final class RouletteClient {

    private static RouletteView last;

    private RouletteClient() {}

    public static void accept(RouletteView v) {
        last = v;
        if (Minecraft.getInstance().screen instanceof RouletteScreen s) s.apply(v);
    }

    public static RouletteView last() {
        return last;
    }
}
