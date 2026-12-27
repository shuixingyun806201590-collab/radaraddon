package field92probe;

import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;

/** Validate both ditches from the drill's successful-write journal, not from its attempted-piece bitmasks. */
final class LineSurvey {
    private static final int WIDTH = 5, CELLS = 192 * WIDTH, NONE = Integer.MIN_VALUE;
    private final int[] z = new int[192];
    private final int[] floor = new int[CELLS], high = new int[CELLS], placed = new int[CELLS];
    private final String[] state = new String[CELLS];
    private final int first, side;

    private LineSurvey(FrontEdge e, int side) {
        this.side = side;
        first = e.lo();
        for (int i = 0; i < 192; i++) z[i] = FrontPlan.center(e, first+i, side, 0);
        Arrays.fill(floor, NONE);
        Arrays.fill(placed, NONE);
        Arrays.fill(high, NONE);
    }

    private void observe(int x, int y, int blockZ, String name) {
        int i = x - first;
        if (i < 0 || i >= 192 || Math.abs(blockZ - z[i]) > 2) return;
        int j = i * WIDTH + 2 + blockZ - z[i];
        if ("minecraft:air".equals(name)) {
            if (floor[j] == NONE || y - 1 < floor[j]) floor[j] = y - 1;
            high[j] = Math.max(high[j], y);
        } else {
            placed[j] = y;
            state[j] = name;
        }
    }

    static void verify(ServerLevel level, CompoundTag field, FrontEdge edge) {
        LineSurvey a = new LineSurvey(edge, -1), b = new LineSurvey(edge, 1);
        long[] pos = field.getLongArray("positions");
        int[] changes = field.getIntArray("changes");
        var palette = field.getList("palette", Tag.TAG_COMPOUND);
        if (pos.length != changes.length || pos.length == 0) throw new IllegalStateException("Incomplete trench journal");
        String[] names = new String[palette.size()];
        for (int i=0; i<names.length; i++) names[i] = palette.getCompound(i).getString("Name");
        for (int i=0; i<pos.length; i++) {
            int x = BlockPos.getX(pos[i]), y = BlockPos.getY(pos[i]), z = BlockPos.getZ(pos[i]);
            (z < edge.az() ? a : b).observe(x, y, z, names[changes[i] & 65535]);
        }
        int min = Integer.MAX_VALUE, max = 0, sum = 0;
        for (int i=0; i<192; i++) {
            int gap = b.z[i] - a.z[i];
            min = Math.min(min,gap);
            max = Math.max(max,gap);
            sum += gap;
        }
        int home = a.measure(level), enemy = b.measure(level);
        String result = "LINE_SURVEY seed=" + edge.seed() + " x=" + edge.lo() + ".." + (edge.hi()-1)
                + " writes=" + pos.length + " skipped=" + field.getInt("skipped") + " homeConnected=" + home
                + " enemyConnected=" + enemy + " gapMin=" + min + " gapAvg=" + (sum/192.0) + " gapMax=" + max;
        V3.note(result);
        V3.report(result);
        if (home < 180 || enemy < 180 || min < 60 || max > 100)
            throw new IllegalStateException("Native field failed continuity or separation, use another open plain");
    }

    private int measure(ServerLevel level) {
        int valid = 0, live = 0;
        for (int j=0; j<CELLS; j++) {
            int y = floor[j], i = j / WIDTH, x = first+i, blockZ = z[i] + j%WIDTH - 2;
            if (y == NONE) continue;
            var chunk = level.getChunkSource().getChunkNow(x>>4, blockZ>>4);
            if (chunk != null) {
                var feet = new BlockPos(x,y+1,blockZ);
                var base = chunk.getBlockState(feet.below());
                if (base.isAir() || !base.getFluidState().isEmpty() || !chunk.getBlockState(feet).isAir()
                        || !chunk.getBlockState(feet.above()).isAir()) { floor[j] = NONE; continue; }
                state[j] = BuiltInRegistries.BLOCK.getKey(base.getBlock()).toString();
            } else if (placed[j] != y || high[j] < y+2) { floor[j] = NONE; continue; }
            if (j%WIDTH == 2) {
                valid++;
                if (chunk != null) live++;
                V3.note("LINE_BOARD "+side+" "+x+" "+y+" "+blockZ+" "+state[j]);
            }
        }
        // Each connected component must have a real route (cardinal, at most one vertical step).
        // Flood across the width, because the noise-driven centre can bend by two cells at once.
        int[] queue = new int[CELLS];
        boolean[] visited = new boolean[CELLS];
        int best = 0;
        for (int start=0; start<CELLS; start++) {
            if (floor[start] == NONE || visited[start]) continue;
            int lo = 192, hi = -1, next = 0, count = 1;
            visited[start] = true;
            queue[0] = start;
            while (next < count) {
                int j = queue[next++], i = j/WIDTH;
                lo = Math.min(lo,i);
                hi = Math.max(hi,i);
                for (int d=0; d<4; d++) {
                    int k = i + (d==0 ? 1 : d==1 ? -1 : 0);
                    if (k < 0 || k >= 192) continue;
                    int offset = j%WIDTH + z[i] - z[k] + (d==2 ? 1 : d==3 ? -1 : 0);
                    if (offset < 0 || offset >= WIDTH) continue;
                    int n = k*WIDTH + offset;
                    if (visited[n] || floor[n] == NONE || Math.abs(floor[n]-floor[j]) > 1) continue;
                    visited[n] = true;
                    queue[count++] = n;
                }
            }
            best = Math.max(best,hi-lo+1);
        }
        V3.note("LINE_SIDE "+side+" centers="+valid+" liveCenters="+live+" connected="+best);
        return best;
    }
}
