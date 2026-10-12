package com.yourname.radaraddon.network;



/** 专用服安全：仅客户端反射调用 GUI hooks，避免 packet 常量池引用 Screen。 */

final class ClientGuiDispatch {

    static final String HOOKS = "com.yourname.radaraddon.client.GuiPacketClientHooks";



    private ClientGuiDispatch() {}



    static void call(String method, Class<?> argType, Object arg) {

        SafeClientDispatch.run(HOOKS, method, argType, arg);

    }

}

