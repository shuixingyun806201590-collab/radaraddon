package nodepreview;

import com.yourname.radaraddon.campaign.NodeDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;

/**
 * TK-017 fixture only. Call from the server END tick of a disposable single-player
 * world. The driver owns all capture timing, screenshots and pool job completion.
 */
public final class NodeScene {
    private NodeScene() {}
    private static final int PAD = 200;
    private static final int BATCH = 640;
    private static final int CLIENT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private record Edit(BlockPos pos, BlockState state) {}
    private static final ArrayDeque<Edit> pending = new ArrayDeque<>();
    private static WeakReference<ServerLevel> level = new WeakReference<>(null);
    private static final int[] builtAt = new int[NodePreview.COUNT];
    private static int site = -1, floor, age, settle;
    private static boolean aerial, positioned;

    /** True once the requested model is in place and the server camera has settled. */
    public static boolean prepare(ServerLevel l, ServerPlayer p, int index, boolean high) {
        if (l.players().size() != 1 || l.players().get(0) != p)
            throw new IllegalStateException("Node preview requires an isolated player");
        if (l != level.get()) {
            level = new WeakReference<>(l);
            java.util.Arrays.fill(builtAt, 0);
            pending.clear();
            site = -1;
        }
        if (site != index || aerial != high) {
            if (!pending.isEmpty()) throw new IllegalStateException("Previous site still being placed");
            site = index;
            aerial = high;
            age = settle = 0;
            positioned = false;
            p.setGameMode(GameType.SPECTATOR);
            l.setDayTime(5000);
            l.setWeatherParameters(20000, 0, false, false);
            if (builtAt[index] == 0) {
                // The player's ordinary tracking area loads the pad. No forced chunk tickets.
                p.teleportTo(l, NodePreview.x(index) + .5, PAD + 55, NodePreview.z(index) + .5, 180, 75);
            } else frame(l,p);
            return false;
        }
        if (positioned) return ++settle >= 16;
        if (++age > 600) throw new IllegalStateException("Node preview stalled at site " + site
                + " remaining edits " + pending.size());
        if (!loaded(l)) return false;
        if (pending.isEmpty()) {
            schedule(l);
            return false;
        }
        long start = System.nanoTime();
        for (int n = 0; n < BATCH && !pending.isEmpty(); ++n) {
            Edit e = pending.removeFirst();
            if (!l.setBlock(e.pos, e.state, CLIENT_FLAGS) && l.getBlockState(e.pos) != e.state)
                throw new IllegalStateException("Block rejected at " + e.pos + " for " + e.state);
            if ((n & 31) == 31 && System.nanoTime() - start >= 6_000_000L) break;
        }
        if (!pending.isEmpty()) return false;
        int[] c = NodePreview.core(site);
        if (!l.getBlockState(new BlockPos(c[0],floor + c[1],c[2])).is(Blocks.LODESTONE))
            throw new IllegalStateException("Missing core at site " + site);
        builtAt[site] = floor;
        frame(l,p);
        return false;
    }

    private static boolean loaded(ServerLevel l) {
        int x = NodePreview.x(site), z = NodePreview.z(site);
        for (int cx = (x - 27) >> 4; cx <= (x + 27) >> 4; cx++)
            for (int cz = (z - 21) >> 4; cz <= (z + 21) >> 4; cz++)
                if (l.getChunkSource().getChunkNow(cx,cz) == null) return false;
        return true;
    }

    private static void schedule(ServerLevel l) {
        int cx = NodePreview.x(site), cz = NodePreview.z(site);
        floor = PAD;
        for (int x = cx - 27; x <= cx + 27; x++)
            for (int z = cz - 21; z <= cz + 21; z++)
                floor = Math.max(floor, l.getHeight(Heightmap.Types.WORLD_SURFACE,x,z) + 2);
        if (floor + NodeDesign.height(site) >= l.getMaxBuildHeight())
            throw new IllegalStateException("Insufficient headroom for node preview");
        NodePreview.build(site,(x,y,z,state) ->
                pending.add(new Edit(new BlockPos(x,floor + y,z), state)));
    }

    private static void frame(ServerLevel l, ServerPlayer p) {
        int[] c = aerial ? NodePreview.cameraHigh(site) : NodePreview.camera(site);
        double dx = c[3] - c[0], dy = c[4] - c[1], dz = c[5] - c[2];
        float yaw = (float)Math.toDegrees(Math.atan2(-dx,dz));
        float pitch = (float)-Math.toDegrees(Math.atan2(dy,Math.hypot(dx,dz)));
        p.teleportTo(l, c[0] + .5, builtAt[site] + c[1] + .5 - p.getEyeHeight(),
                c[2] + .5, yaw, pitch);
        positioned = true;
    }
}
