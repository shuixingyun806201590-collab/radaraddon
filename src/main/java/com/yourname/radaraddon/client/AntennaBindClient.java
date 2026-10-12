package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 打开搜索/火控/机载 GUI 时加亮控制台-碟连线。
 */
public final class AntennaBindClient {

    @Nullable
    private static BlockPos openConsole;

    private AntennaBindClient() {}

    public static void setOpen(@Nullable BlockPos pos) {
        openConsole = pos == null ? null : pos.immutable();
    }

    public static boolean isOpen(@Nullable BlockPos pos) {
        return pos != null && pos.equals(openConsole);
    }

    @Nullable
    public static BlockPos openConsole() {
        return openConsole;
    }
}
