package com.yourname.radaraddon.company.strike;

import com.yourname.radaraddon.gps.GpsMapSample;
import com.yourname.radaraddon.gps.GpsObservedSampler;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;

/**
 * 服务端线程分帧采已加载区块的真实地图色（含房屋、弹坑）：只走 {@link LoadedBlocks#chunk}（getChunkNow），
 * 未加载的区块跳过，绝不同步加载或生成。每次 {@link #step} 最多处理 budget 个区块。
 */
public final class StrikePhotoCollector {

    private final StrikePhotoInput in;
    private final int cx0, cz0, cw, ch;
    private int cursor;
    public int loadedChunks;

    public StrikePhotoCollector(StrikePhotoInput in) {
        this.in = in;
        cx0 = in.x0 >> 4;
        cz0 = in.z0 >> 4;
        cw = ((in.x0 + in.size - 1) >> 4) - cx0 + 1;
        ch = ((in.z0 + in.size - 1) >> 4) - cz0 + 1;
    }

    public boolean done() {
        return cursor >= cw * ch;
    }

    /** @return 采完返回 true */
    public boolean step(Level level, int budget) {
        int end = Math.min(cw * ch, cursor + Math.max(1, budget));
        for (; cursor < end; cursor++) {
            int cx = cx0 + cursor % cw, cz = cz0 + cursor / cw;
            LevelChunk chunk = LoadedBlocks.chunk(level, cx, cz);
            if (chunk == null) continue;
            loadedChunks++;
            for (int k = 0; k < 256; k++) {
                int wx = (cx << 4) + (k & 15), wz = (cz << 4) + (k >> 4);
                int i = in.index(wx, wz);
                if (i < 0) continue;
                GpsMapSample sample = GpsObservedSampler.sample(level, chunk, k);
                if (sample == null || sample.argb() == 0 || sample.argb() == 0xff070b10) continue;
                in.observed[i] = sample.argb();
                in.observedY[i] = sample.y();
            }
        }
        return done();
    }
}
