package com.yourname.radaraddon.guidance.ir;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 红外视场采样的全局预算（"不卡"，用户 10-19）：每维度每 tick 最多 PER_TICK 次扫描（在飞 + 发射前共用），
 * 超出的推迟到下一 tick，期间沿用上一次结果。各弹按 UUID 错峰，避免同一 tick 扎堆。
 */
public final class IrScanBudget {
    public static final int PER_TICK=32;
    private static final Map<ResourceKey<Level>,IrScanBudgetSlot> USED=new ConcurrentHashMap<>();
    /** 诊断计数：累计扫描次数、因预算推迟的次数。 */
    public static volatile long scans,deferred;
    private IrScanBudget(){}

    public static boolean tryAcquire(ServerLevel l){
        long now=l.getGameTime();IrScanBudgetSlot s=USED.computeIfAbsent(l.dimension(),k->new IrScanBudgetSlot());
        synchronized(s){
            if(s.tick!=now){s.tick=now;s.used=0;}
            if(s.used>=PER_TICK){deferred++;return false;}
            s.used++;scans++;return true;
        }
    }
    /** 错峰：这一 tick 轮到这个 UUID 扫描吗（period 一轮）。 */
    public static boolean due(long now,UUID id,int period){
        if(id==null||period<=1)return true;
        return Math.floorMod(now+(id.getLeastSignificantBits()^id.getMostSignificantBits()),period)==0;
    }
    public static String stats(){return "ir-scan scans="+scans+" deferred="+deferred+" budget="+PER_TICK+"/tick";}
    public static void clear(){USED.clear();}
}
