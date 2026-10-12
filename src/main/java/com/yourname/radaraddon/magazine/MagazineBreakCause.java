package com.yourname.radaraddon.magazine;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** 弹药架被拆掉之前记下原因。玩家挖掘和活塞不记。没拆掉的记号在本 tick 结束清掉。 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagazineBreakCause {

    private static final Set<BlockPos> BLAST = ConcurrentHashMap.newKeySet();
    private static final Set<BlockPos> AP = ConcurrentHashMap.newKeySet();

    private MagazineBreakCause() {}

    public static void markBlast(BlockPos pos) {
        if (pos != null) BLAST.add(pos.immutable());
    }

    public static void markAp(BlockPos pos) {
        if (pos != null) AP.add(pos.immutable());
    }

    /** 1 爆炸，2 穿甲，0 没有记号。读过就清掉。 */
    public static int take(BlockPos pos) {
        if (pos == null) return 0;
        BlockPos key = pos.immutable();
        boolean blast = BLAST.remove(key);
        boolean ap = AP.remove(key);
        if (blast) return 1;
        if (ap) return 2;
        return 0;
    }

    @SubscribeEvent
    public static void clearStale(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        BLAST.clear();
        AP.clear();
    }
}
