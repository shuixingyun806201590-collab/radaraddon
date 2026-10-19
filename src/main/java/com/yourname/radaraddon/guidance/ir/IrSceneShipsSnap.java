package com.yourname.radaraddon.guidance.ir;

import com.yourname.radaraddon.vs2.VsShipCache;
import java.util.Arrays;

/** 某 tick 的船表与推进热缓存（顶层类）。 */
public final class IrSceneShipsSnap {
    public final long tick;public final VsShipCache.CachedShip[] ships;public final double[] heat;
    public IrSceneShipsSnap(long tick,VsShipCache.CachedShip[] ships){this.tick=tick;this.ships=ships;this.heat=new double[ships.length];Arrays.fill(heat,Double.NaN);}
}
