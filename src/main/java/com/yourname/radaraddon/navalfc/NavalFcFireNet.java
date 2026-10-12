package com.yourname.radaraddon.navalfc;

import com.yourname.radaraddon.DataLinkRegistry;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 射击数据链：双方计算机 + 双方 live 搜索雷达数据链 + IFF/TAOV 友军 + ≤4000m。
 * 不扫船坞、不 getBlockEntity 远程天线。
 */
public final class NavalFcFireNet {

    public static final double MAX_RANGE = 4000.0;
    public static final int MAX_LINKS = 8;

    private NavalFcFireNet() {}

    public static boolean allows(ServerLevel sl, long a, long b) {
        if (sl == null || a == 0L || b == 0L || a == b) return false;
        if (NavalFcSlewBridge.consolePos(a) == null || NavalFcSlewBridge.consolePos(b) == null) {
            return false;
        }
        if (!DataLinkRegistry.shipHasLiveSearch(sl, a) || !DataLinkRegistry.shipHasLiveSearch(sl, b)) {
            return false;
        }
        if (!IffRegistry.isFriend(sl, a, b) && !TaovAllyIff.isSameTeamOrAlly(sl, a, b)) {
            return false;
        }
        var ca = VsShipCache.get(sl, a);
        var cb = VsShipCache.get(sl, b);
        if (ca.isEmpty() || cb.isEmpty()) return false;
        Vec3 pa = ca.get().pos();
        Vec3 pb = cb.get().pos();
        if (pa == null || pb == null) return false;
        return pa.distanceTo(pb) <= MAX_RANGE;
    }

    public static void prune(ServerLevel sl, long own, NavalFcBoard board) {
        if (board == null || board.linkedShips.isEmpty()) return;
        board.linkedShips.removeIf(id -> !allows(sl, own, id));
        while (board.linkedShips.size() > MAX_LINKS) {
            var it = board.linkedShips.iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    /** 旗舰 cue 拷到已链接友舰。对方未派组会跟 cue 瞄。不推 AUTO。 */
    public static void pushCue(ServerLevel sl, long own, NavalFcBoard src) {
        if (sl == null || own == 0L || src == null || src.linkedShips.isEmpty()) return;
        if (!src.cueValid()) return;
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        boolean dirty = false;
        for (long id : new ArrayList<>(src.linkedShips)) {
            if (!allows(sl, own, id)) continue;
            NavalFcBoard dst = data.board(id);
            boolean chg = dst.cueIsShip != src.cueIsShip || dst.cueShipId != src.cueShipId;
            dst.cueIsShip = src.cueIsShip;
            dst.cueShipId = src.cueShipId;
            dst.cuePoint = src.cuePoint;
            if (chg) dirty = true;
        }
        if (dirty) data.setDirty();
    }

    public static void fanoutFire(ServerLevel sl, long own, NavalFcBoard src) {
        if (sl == null || own == 0L || src == null || src.linkedShips.isEmpty()) return;
        NavalFcSavedData data = NavalFcSavedData.get(sl);
        for (long id : new ArrayList<>(src.linkedShips)) {
            if (!allows(sl, own, id)) continue;
            NavalFcSlewBridgeInner.fireSemi(sl, data.board(id));
        }
    }

    public static List<Long> linkableShips(ServerLevel sl, long own) {
        List<Long> out = new ArrayList<>();
        if (sl == null || own == 0L) return out;
        for (long other : NavalFcSlewBridge.knownConsoleShips()) {
            if (out.size() >= 24) break;
            if (allows(sl, own, other)) out.add(other);
        }
        return out;
    }

    public static String callsign(ServerLevel sl, long shipId) {
        String cs = DataLinkRegistry.searchCallsign(sl, shipId);
        if (cs != null && !cs.isEmpty()) return cs;
        return "#" + Long.toUnsignedString(shipId);
    }
}
