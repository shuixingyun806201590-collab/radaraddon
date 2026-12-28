package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.farshell.GroundImage;
import com.yourname.radaraddon.fleet.FleetLauncherBlock;
import com.yourname.radaraddon.world.FlightSightRead;
import java.util.Arrays;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

/** Per connection, run only by ShellViewer on the server thread. This does not mark a sighting,
 * alter visibility in CampaignIntel, grant a lock, or create a second damage target. */
public final class CampaignGroundView {
    private final long[] roots = new long[GroundImage.LIMIT];
    private final byte[] skins = new byte[GroundImage.LIMIT];
    private final double[] distances = new double[GroundImage.LIMIT];
    private GroundImage last;
    private boolean sent;

    public GroundImage snapshot(ServerLevel level, ServerPlayer player, Vec3 viewer) {
        int count = 0;
        if (player.serverLevel() == level && player.isAlive() && CampaignRuntime.enabled(level)) {
            var data = CampaignSavedData.get(level);
            Vec3 eye = viewer.add(0, player.getEyeHeight(), 0);
            for (CampaignUnit unit : data.units.values()) {
                // T-72 uses the existing destructible v6 contact (including convoy formations).
                int type = GroundImage.model(unit.kind);
                if (type < 0 || type == GroundImage.T72 || !unit.alive() || unit.shipId != 0 || unit.awaitingLift
                        || unit.gvBuild != 0 || unit.pos == null || unit.faction < 0 || unit.faction > 3) continue;
                if (CampaignPacTest.active(data) && unit.node != data.pacTestNode) continue;
                var node = data.nodes.get(unit.node);
                if (node == null || node.disabled) continue;
                double d = eye.distanceToSqr(unit.pos);
                if (!(d < GroundImage.RANGE * GroundImage.RANGE) ||
                        count == roots.length && d >= distances[count - 1]) continue;
                BlockPos root = BlockPos.containing(unit.pos);
                if (level.isOutsideBuildHeight(root) || !level.getWorldBorder().isWithinBounds(root)) continue;
                int heading = type <= GroundImage.PAC3 ? patriotFacing(level, root) : CampaignVehicles.facing(unit).get2DDataValue();
                int at = Math.min(count, roots.length - 1);
                while (at > 0 && distances[at - 1] > d) {
                    roots[at] = roots[at - 1];
                    skins[at] = skins[at - 1];
                    distances[at] = distances[at - 1];
                    --at;
                }
                distances[at] = d;
                roots[at] = root.asLong();
                skins[at] = GroundImage.skin(type, heading, unit.faction);
                if (count < roots.length) ++count;
            }
            int accepted = 0;
            for (int i = 0; i < count; ++i) {
                BlockPos root = BlockPos.of(roots[i]);
                Vec3 top = Vec3.atBottomCenterOf(root).add(0, 3.8, 0);
                if (!visible(level, player, eye, top)) continue;
                roots[accepted] = roots[i];
                skins[accepted++] = skins[i];
            }
            count = accepted;
        }
        if (count == 0 && !sent) return null;
        sent = count != 0;
        last = new GroundImage(level.dimension().location(), Arrays.copyOf(roots, count), Arrays.copyOf(skins, count));
        return last;
    }

    private int patriotFacing(ServerLevel level, BlockPos root) {
        var chunk = level.getChunkSource().getChunkNow(root.getX() >> 4, root.getZ() >> 4);
        if (chunk != null) {
            var state = chunk.getBlockState(root);
            if (state.hasProperty(FleetLauncherBlock.FACING))
                return state.getValue(FleetLauncherBlock.FACING).get2DDataValue();
        }
        // Keep the last visible orientation when the pad leaves the loaded region.
        if (last != null) for (int i = 0; i < last.roots().length; ++i)
            if (last.roots()[i] == root.asLong()) return last.appearance()[i] >> 3 & 3;
        return 0;
    }

    private static boolean visible(ServerLevel l, ServerPlayer p, Vec3 eye, Vec3 to) {
        // Reject a blocked view from a room/behind a wall. A full ship-aware ray must never
        // cross unloaded columns. The remaining horizon is tested against loaded ridges here
        // and against the terrain depth buffers in ShellPass, never by generating chunks.
        double length = eye.distanceTo(to);
        if (length < 1) return true;
        if (CampaignSight.terrainBlocks(l, eye, to)) return false;
        if (eye.y >= l.getMaxBuildHeight() + 24) return true;
        Vec3 end = length <= 32 ? to : eye.lerp(to, 32 / length);
        if (!CampaignSight.pathLoaded(l, eye, end)) {
            end = eye.lerp(end, .25);
            if (!CampaignSight.pathLoaded(l, eye, end)) return false;
        }
        return FlightSightRead.clear(l, new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
    }
}
