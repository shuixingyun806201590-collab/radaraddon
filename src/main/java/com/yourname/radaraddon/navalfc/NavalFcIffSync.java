package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.IffRegistry;
import net.minecraft.server.level.ServerLevel;

/** 火控开火路径的 IFF 写入：只 adopt，不权威覆盖玩家刚改的码。 */
public final class NavalFcIffSync {

    private NavalFcIffSync() {}

    public static int adoptOnFire(ServerLevel sl, long own, int boardCode) {
        if (sl == null || own == 0L) return boardCode;
        return IffRegistry.adopt(sl, own, boardCode, "navalfc@ship=" + own);
    }
}
