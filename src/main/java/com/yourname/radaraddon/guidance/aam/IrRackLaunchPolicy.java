package com.yourname.radaraddon.guidance.aam;

/**
 * 近距红外挂架生成后是否保留弹体。已捕获必须交接成功；无锁发射不得因回执失败删弹。
 */
public final class IrRackLaunchPolicy {
    private IrRackLaunchPolicy() {}

    public static boolean keepSpawn(boolean captured, boolean committed) {
        return !captured || committed;
    }
}
