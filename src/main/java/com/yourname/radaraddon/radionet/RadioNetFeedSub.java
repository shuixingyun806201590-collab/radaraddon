package com.yourname.radaraddon.radionet;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Map;

/** 一个玩家对一个网的态势订阅与"已发给他的内容"指纹（PL-014 R2）。顶层类，tick 数据类型不做内部类。 */
public final class RadioNetFeedSub {
    public final ResourceKey<Level> dim;
    public final int iff;
    /** 最近一次用本网电台/对讲机的服务端 tick。 */
    public long lastUse;
    /** 视图排序用的"本站"（最近打开的那台）。 */
    public BlockPos self;
    /** 下一次增量要带 reset（订阅刚建立）。 */
    public boolean reset = true;
    public final Map<Integer, Long> marks = new HashMap<>();
    public final Map<Long, Long> stations = new HashMap<>();

    public RadioNetFeedSub(ResourceKey<Level> dim, int iff) {
        this.dim = dim;
        this.iff = iff;
    }
}
