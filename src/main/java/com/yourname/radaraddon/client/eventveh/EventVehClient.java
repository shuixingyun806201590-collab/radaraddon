package com.yourname.radaraddon.client.eventveh;

import com.yourname.radaraddon.client.screen.PhysDiagScreen;
import com.yourname.radaraddon.eventveh.net.EventVehStateView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * PL-010 活动载具客户端状态与开界面（由 EventVehStatePacket 经 DistExecutor 调用，专用服不加载）。
 * open=1：管理界面（从 vsphys 打开时"返回"回到 vsphys）；open=2：玩家召唤面板；0：只刷新已开界面/HUD 状态。
 * 顶层类。
 */
public final class EventVehClient {

    private static EventVehStateView state = new EventVehStateView();

    private EventVehClient() {}

    public static EventVehStateView state() {
        return state;
    }

    public static void onState(EventVehStateView view) {
        if (view == null) return;
        state = view;
        Minecraft mc = Minecraft.getInstance();
        Screen cur = mc.screen;
        if (!view.enabled && view.open != 1 && cur instanceof EventVehScreen current && !current.isAdmin()) {
            mc.setScreen(null);
        } else if (view.open == 1 && view.isOp) {
            if (cur instanceof EventVehScreen s && s.isAdmin()) s.apply(view);
            else mc.setScreen(new EventVehScreen(view, cur instanceof PhysDiagScreen ? cur : null, true));
        } else if (view.open == 2 && view.enabled) {
            if (cur instanceof EventVehScreen s) s.apply(view);
            else if (cur == null) mc.setScreen(new EventVehScreen(view, null, false));
        } else if (cur instanceof EventVehScreen s) {
            s.apply(view);
        }
    }

    public static void reset() {
        state = new EventVehStateView();
    }
}
