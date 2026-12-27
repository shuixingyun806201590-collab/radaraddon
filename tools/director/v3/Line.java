package field92probe;

import com.yourname.radaraddon.campaign.TrenchTest;
import com.yourname.radaraddon.campaign.front.FrontEdge;
import com.yourname.radaraddon.campaign.front.FrontPlan;
import com.yourname.radaraddon.campaign.front.FrontSector;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;

/** Single-use integrated trial. Only the stock campaign commands may build or start the drill. */
final class Line {
    private static SavedData drill;
    private static ArrayDeque<?> queue;
    private static FrontEdge edge;
    private static int started = -1, nextCheck, plans;
    private static boolean ready;

    private Line() {}

    static void close() { LineUnits.close(); }

    private static VarHandle view(Class<?> type, String name) throws ReflectiveOperationException {
        return MethodHandles.privateLookupIn(type, MethodHandles.lookup()).unreflectVarHandle(type.getDeclaredField(name));
    }

    private static void command(ServerPlayer player, String suffix) {
        var src = player.createCommandSourceStack().withSuppressedOutput().withPermission(2);
        String cmd = "campaign test trench" + suffix;
        int result = player.server.getCommands().performPrefixedCommand(src, cmd);
        if (result != 1) throw new IllegalStateException(cmd + " failed " + result);
        V3.note("LINE_COMMAND " + cmd);
    }

    /** World X, -1 for friendly forces, +1 for enemy. Valid after verification of the native build. */
    static int z(int x, int side) {
        if (edge == null || Math.abs(side) != 1 || x < edge.lo() || x >= edge.hi())
            throw new IllegalArgumentException("No surveyed front at " + x + " side=" + side);
        return FrontPlan.center(edge, x, side, 0);
    }

    static boolean tick(ServerLevel level, ServerPlayer player, int elapsed, BlockPos center, int rec) {
        if (edge != null && Pickup.front) return true;
        if (started < 0) {
            if (elapsed < nextCheck) return false;
            if (level.dimension() != Level.OVERWORLD || player.serverLevel() != level || !player.isCreative()
                    || player.getDirection().getStepZ() != 1 || player.getBlockX() != center.getX()
                    || player.getBlockZ() != center.getZ())
                throw new IllegalStateException("Place the drill owner in creative at the centre looking south");
            command(player, "");
            drill = level.getDataStorage().get(tag -> null, "radaraddon_trench_drill");
            if (!(drill instanceof TrenchTest)) throw new IllegalStateException("Missing native drill");
            try {
                var slot = view(TrenchTest.class, "field");
                if (slot.get(drill) != null) throw new IllegalStateException("This world already has a drill, refusing to replace it");
                command(player, " 2");
                Object field = slot.get(drill);
                FrontEdge plan=(FrontEdge)view(field.getClass(),"edge").get(field);
                if(V3.replay && plan.seed()!=1691678206951768091L)throw new IllegalStateException("different native trench layout");
                int nearest=Integer.MAX_VALUE, farthest=0;
                for(int k=plan.lo();k<plan.hi();k++){
                    int gap=FrontPlan.center(plan,k,1,0)-FrontPlan.center(plan,k,-1,0);
                    nearest=Math.min(gap,nearest);farthest=Math.max(gap,farthest);
                }
                // Inspect each stock random layout before its first construction tick.
                // Discard an unsuitable layout through the same owner's normal clear command.
                V3.note("LINE_LAYOUT seed="+plan.seed()+" min="+nearest+" max="+farthest);
                if(nearest<60 || farthest>100) {
                    command(player," clear");
                    if(++plans>=200)throw new IllegalStateException("No suitable native layout");
                    nextCheck=elapsed+2;
                    return false;
                }
                queue = (ArrayDeque<?>)view(field.getClass(),"queue").get(field);
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Missing native construction monitor",ex);
            }
            V3.report("LINE_BUILD native pieces=" + queue.size());
            started = elapsed;
            nextCheck = elapsed + 10;
            return false;
        }
        if (edge == null) {
            if (elapsed < nextCheck) return false;
            nextCheck = elapsed + 10;
            if (!queue.isEmpty()) {
                if ((elapsed - started) % 100 == 0) V3.report("LINE_PROGRESS remaining=" + queue.size());
                return false;
            }
            // Snapshot once, before battle, when no platoon or tank is live. No changes to SavedData.
            CompoundTag snapshot = drill.save(new CompoundTag());
            drill = null;
            queue = null;
            if (!player.getUUID().equals(snapshot.getUUID("owner")) || snapshot.getBoolean("battle")
                    || snapshot.getBoolean("clearing")) throw new IllegalStateException("Drill ownership changed");
            var field = snapshot.getCompound("field");
            int x = field.getInt("x"), z = field.getInt("z");
            if (x != Math.floorDiv(center.getX() + 16, 32) * 32 || z != center.getZ()
                    || !field.getBoolean("along") || !field.getBoolean("compact") || field.getInt("home") != -1
                    || field.getInt("stage") != 2) throw new IllegalStateException("Unexpected drill placement");
            edge = new FrontEdge(-1, -2, x - 96, z, x + 96, z, -1, field.getLong("seed"), true);
            LineSurvey.verify(level, field, edge);
            // The separate duel uses the completed native earthworks, without deploying extra AI tanks.
            if (Pickup.front) return true;
            LineUnits.start(level, FrontSector.at(edge, x));
            command(player, " battle");
            return false;
        }
        if (!player.isAlive() || player.isSpectator() || player.serverLevel() != level)
            throw new IllegalStateException("The drill owner must remain alive in the overworld and out of spectator mode");
        ready = LineUnits.sample(elapsed, rec, ready) || ready;
        return ready;
    }
}
