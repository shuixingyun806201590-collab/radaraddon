package com.yourname.radaraddon.client.eventveh;

import com.yourname.radaraddon.eventveh.net.EventVehStateView;

/**
 * PL-010 活动载具客户端状态（由 EventVehStatePacket 经 DistExecutor 调用，专用服不加载）。顶层类。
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
    }

    public static void reset() {
        state = new EventVehStateView();
    }
}
