package com.yourname.radaraddon.client.radio;

import com.yourname.radaraddon.block.BackpackRadioBlock;
import com.yourname.radaraddon.block.CompanyHallBlock;
import com.yourname.radaraddon.block.TacticalRadioBlock;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4dc;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.ClientShip;

/** 仅记两个最近位置。按区段调色板查找，呼叫电台没有方块实体。 */
final class RadioAmbientSources {
    private final BlockPos.MutableBlockPos tactical = new BlockPos.MutableBlockPos();
    private final BlockPos.MutableBlockPos hall = new BlockPos.MutableBlockPos();
    private final Vector3d point = new Vector3d();
    private double tacticalDist, hallDist;
    private long tacticalShip, hallShip;
    private static final int RANGE = RadioAmbientProgram.RANGE;

    static boolean tactical(BlockState state) {
        // 队包复活状态沿用战术电台方块，不能按方块属性再过滤。
        return state.getBlock() instanceof TacticalRadioBlock || state.getBlock() instanceof BackpackRadioBlock;
    }

    private static boolean radio(BlockState state) {
        return tactical(state) || state.getBlock() instanceof CompanyHallBlock;
    }

    boolean found(boolean call) {
        int radius = RadioAmbientProgram.radius(call);
        return (call ? hallDist : tacticalDist) < radius * radius;
    }

    BlockPos pos(boolean call) {
        return call ? hall : tactical;
    }

    long ship(boolean call) {
        return call ? hallShip : tacticalShip;
    }

    void scan(ClientLevel level, Vec3 ear) {
        tacticalDist = RANGE * RANGE;
        hallDist = RadioAmbientProgram.HALL_RANGE * RadioAmbientProgram.HALL_RANGE;
        search(level, ear, null);
        // 船上电台在船厂坐标中。先测世界包围盒，只有贴近听者的船才查询区段。
        for (var ship : VsPhysics.clientShips(level)) {
            if (!(ship instanceof ClientShip live)) continue;
            var box = live.getRenderAABB();
            if (ear.x < box.minX() - RANGE || ear.x > box.maxX() + RANGE
                    || ear.y < box.minY() - RANGE || ear.y > box.maxY() + RANGE
                    || ear.z < box.minZ() - RANGE || ear.z > box.maxZ() + RANGE) continue;
            if (VsPhysics.clientShip(level, live.getId()) != null) search(level, ear, live);
        }
    }

    private void search(ClientLevel level, Vec3 ear, ClientShip ship) {
        point.set(ear.x, ear.y, ear.z);
        Matrix4dc world = null;
        if (ship != null) {
            var transform = ship.getRenderTransform();
            transform.getWorldToShip().transformPosition(point);
            world = transform.getShipToWorld();
        }
        int x = Mth.floor(point.x), z = Mth.floor(point.z), y = Mth.floor(point.y);
        int low = Math.max(level.getMinSection(), (y - RANGE) >> 4);
        int high = Math.min(level.getMaxSection() - 1, (y + RANGE) >> 4);
        for (int cx = (x >> 4) - 1; cx <= (x >> 4) + 1; cx++) {
            for (int cz = (z >> 4) - 1; cz <= (z >> 4) + 1; cz++) {
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;
                for (int sy = low; sy <= high; sy++) {
                    var section = chunk.getSection(sy - level.getMinSection());
                    if (section.hasOnlyAir() || !section.maybeHas(RadioAmbientSources::radio)) continue;
                    for (int i = 0; i < 4096; i++) {
                        int lx = i & 15, ly = i >> 8, lz = (i >> 4) & 15;
                        var state = section.getBlockState(lx, ly, lz);
                        if (!radio(state)) continue;
                        int bx = (cx << 4) + lx, by = (sy << 4) + ly, bz = (cz << 4) + lz;
                        point.set(bx + .5, by + .5, bz + .5);
                        if (world != null) world.transformPosition(point);
                        double d = ear.distanceToSqr(point.x, point.y, point.z);
                        if (tactical(state)) {
                            if (d >= tacticalDist) continue;
                            tacticalDist = d;
                            tactical.set(bx, by, bz);
                            tacticalShip = ship == null ? 0 : ship.getId();
                        } else if (d < hallDist) {
                            hallDist = d;
                            hall.set(bx, by, bz);
                            hallShip = ship == null ? 0 : ship.getId();
                        }
                    }
                }
            }
        }
    }
}
