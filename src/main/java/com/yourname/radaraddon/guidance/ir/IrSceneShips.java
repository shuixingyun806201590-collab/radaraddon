package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.guidance.aam.IrHeatIndex;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 每维度每 tick 一份船表快照（推进热按需算一次），所有红外扫描共用，
 * 不再每次扫描都 queryAround + 排序 + 逐船读热。
 */
public final class IrSceneShips {
    private static final Map<ResourceKey<Level>,IrSceneShipsSnap> SNAP=new ConcurrentHashMap<>();
    private IrSceneShips(){}

    public static IrSceneShipsSnap get(ServerLevel l){
        long now=l.getGameTime();IrSceneShipsSnap s=SNAP.get(l.dimension());
        if(s!=null&&s.tick==now)return s;
        Collection<VsShipCache.CachedShip> all=VsShipCache.all(l);
        if(all==null||all.isEmpty()){VsShipCache.update(l);all=VsShipCache.all(l);}
        VsShipCache.CachedShip[] ships=all==null?new VsShipCache.CachedShip[0]:all.toArray(new VsShipCache.CachedShip[0]);
        s=new IrSceneShipsSnap(now,ships);SNAP.put(l.dimension(),s);return s;
    }
    /** 第 i 条船的推进热（本 tick 首次用到时才读，IrHeatIndex 另有 12 tick 记忆）。 */
    public static double heat(ServerLevel l,IrSceneShipsSnap s,int i){
        double h=s.heat[i];if(Double.isNaN(h)){h=IrHeatIndex.heatOfShip(l,s.ships[i].id());s.heat[i]=h;}return h;
    }
    public static void clear(){SNAP.clear();}
}
