package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrHeatIndex;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import java.util.Map;
import java.util.Collections;
import java.util.WeakHashMap;

/**
 * 每维度每 tick 一份船表快照（推进热按需算一次），所有红外扫描共用，
 * 不再每次扫描都 queryAround + 排序 + 逐船读热。
 */
public final class IrSceneShips {
    private static final Map<ServerLevel, IrSceneShipsSnap> SNAP = Collections.synchronizedMap(new WeakHashMap<>());
    private IrSceneShips(){}

    public static IrSceneShipsSnap get(ServerLevel l){
        long now=l.getGameTime();IrSceneShipsSnap s=SNAP.get(l);
        if(s!=null&&s.tick==now)return s;
        // Racks use the current VS transform. A newly dated copy of an older cache row
        // would put the hull several blocks behind its rack at flight speed.
        s = new IrSceneShipsSnap(now, VsPhysics.loadedShips(l));
        SNAP.put(l, s);
        return s;
    }
    /** 第 i 条船的推进热（本 tick 首次用到时才读，IrHeatIndex 另有 12 tick 记忆）。 */
    public static double heat(ServerLevel l,IrSceneShipsSnap s,int i){
        double h=s.heat[i];if(Double.isNaN(h)){h=IrHeatIndex.heatOfShip(l,s.id(i));s.heat[i]=h;}return h;
    }
    public static void clear(){SNAP.clear();}
}
