package com.yourname.radaraddon.compat;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 控制学摄像头：服务端静态表在掉线后不会清，MixinChunkMap 仍按摄像头坐标做实体追踪，
 * 表现为重连后看不见任何实体、自杀无效、摸一下摄像头才恢复。
 */
public final class ControlCraftCameras {

    private static final Method REMOVE_UUID;

    static {
        Method remove = null;
        try {
            Class<?> c = Class.forName("com.verr1.controlcraft.foundation.managers.ServerCameraManager");
            remove = c.getMethod("remove", UUID.class);
        } catch (Throwable ignored) {
        }
        REMOVE_UUID = remove;
    }

    private ControlCraftCameras() {}

    public static boolean present() {
        return REMOVE_UUID != null;
    }

    public static void resetServer(UUID playerId) {
        if (REMOVE_UUID == null || playerId == null) return;
        try {
            REMOVE_UUID.invoke(null, playerId);
        } catch (Throwable ignored) {
        }
    }
}
