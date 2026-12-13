package com.yourname.radaraddon.ai.ground.body;

import com.yourname.radaraddon.ai.ground.GroundShipReset;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Full production body/spawn/reset code; actual MC BlockPos/BlockState/Direction. TAOV and VS services are explicit observations. */
public final class GroundBodyChecks {
    private static int assertions;
    private static ServerLevel world;
    private static void check(boolean ok, String text) { assertions++; if (!ok) throw new AssertionError(text); }
    private static GroundBlueprint blueprint(String name, String kind, Direction facing) throws Exception {
        Constructor<GroundBlueprint> c = GroundBlueprint.class.getDeclaredConstructor(String.class, List.class, List.class, List.class,
                BlockPos.class, BlockPos.class, BlockPos.class, BlockPos.class, List.class, double[].class,
                int.class, double.class, double.class, String.class, double.class);
        c.setAccessible(true);
        BlockPos core = new BlockPos(2, 1, 2);
        BlockState state = Blocks.FURNACE.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, facing);
        List<CompoundTag> data = new ArrayList<>(); data.add(null);
        return c.newInstance(name, List.of(core), List.of(state), data, new BlockPos(10, 5, 8), new BlockPos(4, 2, 4),
                new BlockPos(4, 3, 4), core, List.of(), new double[0], 1, -10.0, 25.0, kind, 2.0);
    }
    @SuppressWarnings("unchecked") private static void cache(GroundBlueprint bp) throws Exception {
        Field f = GroundTankSpawner.class.getDeclaredField("CACHE"); f.setAccessible(true);
        ((Map<String, GroundBlueprint>) f.get(null)).put(bp.name, bp);
    }
    private static void prepare() {
        GroundTankSpawner.clear(); GroundTaovSpawn.known = true; GroundTaovSpawn.key = "radaraddon:n90m";
        GroundTurretGraft.calls = 0; GroundTurretGraft.present = false;
        GroundTaovTurret.assembled = false; GroundTaovTurret.error = null; GroundTaovTurret.failure = null;
        GroundGuardCombat.callbacks = 0; GroundGuardCombat.forgot = 0;
    }
    private static GroundTankBuild queued(String model, String kind, long id) throws Exception {
        GroundBlueprint bp = blueprint(model, kind, Direction.WEST); cache(bp);
        GroundTankBuild b = GroundTankSpawner.request(world, model, new Vec3(0, 64, 0), 90);
        check(b != null, "known guard template enters the queue");
        b.step = 3; b.ship = new Object(); b.shipId = id; b.telYard = new BlockPos(30000002, 64, 30000004);
        return b;
    }
    private static void heading() throws Exception {
        for (String model : new String[] {"n90m", "z90m"}) {
            try (var stream = GroundBodyChecks.class.getResourceAsStream("/data/radaraddon/ground_blueprints/" + model + ".nbt")) {
                check(stream != null, "generated guard blueprint is packaged");
                CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(stream);
                String kind = root.getCompound("gv").getString("kind");
                check(!kind.equals("unarmed"), "generated guard enables native armament kind");
                var palette = root.getList("palette", net.minecraft.nbt.Tag.TAG_COMPOUND);
                String facing = "";
                for (int i = 0; i < palette.size(); i++) if (palette.getCompound(i).getString("Name").equals("radaraddon:ground_ai_core"))
                    facing = palette.getCompound(i).getCompound("Properties").getString("facing");
                check(facing.equals("west"), "real generated core retains WEST facing");
                check(blueprint(model, kind, Direction.byName(facing)).localHeading() == Direction.WEST.toYRot(),
                        "armed imported guard must retain WEST local heading from actual generated kind");
            }
        }
        for (String model : new String[] {"n90m", "z90m"}) for (String kind : new String[] {"cbc", "rcws", "unarmed"}) {
            GroundBlueprint bp = blueprint(model, kind, Direction.WEST);
            check(bp.localHeading() == Direction.WEST.toYRot(), "armed imported guard must retain WEST local heading: " + model + "/" + kind);
        }
        check(blueprint("t72", "cbc", Direction.WEST).localHeading() == 0, "legacy T72 nose convention retained");
        check(blueprint("truck", "unarmed", Direction.EAST).localHeading() == Direction.EAST.toYRot(), "unarmed imported hull heading retained");
    }
    private static void missingTemplate() throws Exception {
        for (String model : new String[] {"n90m", "z90m"}) for (boolean missingKey : new boolean[] {false, true}) {
            prepare(); cache(blueprint(model, model.equals("n90m") ? "cbc" : "rcws", Direction.WEST));
            GroundTaovSpawn.key = missingKey ? null : "radaraddon:" + model; GroundTaovSpawn.known = false;
            check(GroundTankSpawner.request(world, model, Vec3.ZERO, 0) == null, "armed guard with absent TAOV template must not fall back: " + model);
            check(GroundTankSpawner.drainFinished().isEmpty(), "rejected request produces no false finished build");
        }
        prepare(); cache(blueprint("t72", "cbc", Direction.SOUTH)); GroundTaovSpawn.known = false;
        GroundTankBuild oldPath = GroundTankSpawner.request(world, "t72", Vec3.ZERO, 0);
        check(oldPath != null && !oldPath.taov, "unrelated T72 fallback remains available");
    }
    private static void graft() throws Exception {
        prepare(); GroundTankBuild guard = queued("n90m", "cbc", 9); GroundTaovTurret.error = "missing guard gun";
        GroundTankSpawner.tick();
        check(GroundTurretGraft.calls == 0 && !guard.grafted, "guard must never receive the reference T72 turret graft");
        check(!guard.done && guard.tries == 1, "guard proceeds into its own native assembly diagnosis");
        prepare(); GroundTankBuild t72 = queued("t72", "cbc", 10); GroundTankSpawner.tick();
        check(GroundTurretGraft.calls == 1 && t72.grafted && !t72.done, "missing T72 reference turret graft still runs once");
        GroundTankSpawner.tick(); check(t72.done && t72.ok && GroundTurretGraft.calls == 1, "grafted T72 advances next tick without repeated graft");
    }
    private static void callbacks() throws Exception {
        prepare(); GroundTankBuild failed = queued("n90m", "cbc", 23); GroundTaovTurret.error = "assembly-observation-failed";
        GroundTurretGraft.present = true; // Baseline counterexample isolates the absent callback rather than its graft delay.
        for (int i = 0; i < GroundTankBuild.ASSEMBLE_TRIES - 1; i++) GroundTankSpawner.tick();
        check(GroundGuardCombat.callbacks == 0 && GroundTankSpawner.building(world, 23), "pending native assembly must not emit a terminal callback");
        GroundTankSpawner.tick();
        check(failed.done && !failed.ok && GroundGuardCombat.callbacks == 1 && !GroundGuardCombat.success,
                "failed guard assembly must notify combat exactly once with false");
        check(GroundGuardCombat.lastWorld == world && GroundGuardCombat.lastShip == 23 && GroundGuardCombat.lastPos.equals(failed.telYard), "failed callback keeps exact world ship and mount");
        check(!GroundTankSpawner.building(world, 23) && GroundTankSpawner.drainFinished().equals(List.of(failed)), "failed build leaves active queue and is reported once");
        GroundTankSpawner.tick(); check(GroundGuardCombat.callbacks == 1 && GroundTankSpawner.drainFinished().isEmpty(), "terminal callback is not duplicated");
        prepare(); GroundTankBuild success = queued("z90m", "rcws", 24); GroundTankSpawner.tick();
        check(success.done && success.ok && GroundGuardCombat.callbacks == 1 && GroundGuardCombat.success, "successful Z90M build clears combat failure gate");
        prepare(); GroundTankBuild exception = queued("n90m", "cbc", 25); GroundTaovTurret.failure = new IllegalStateException("observed assembly failure");
        GroundTankSpawner.tick(); check(exception.done && !exception.ok && GroundGuardCombat.callbacks == 1 && !GroundGuardCombat.success,
                "caught build exception also reaches failure callback");
        prepare(); GroundTankBuild absentStation = queued("z90m", "rcws", 26); absentStation.step = 2;
        for (int i = 0; i < GroundTankBuild.TAOV_MOUNT_WAIT; i++) GroundTankSpawner.tick();
        check(absentStation.done && !absentStation.ok && absentStation.turretFailed, "actual Z90M station-missing branch ends in failure");
        check(GroundGuardCombat.callbacks == 1 && !GroundGuardCombat.success && GroundGuardCombat.lastShip == 26,
                "Z90M missing station propagates its own failed ship identity");
    }
    private static void pooled() {
        prepare(); GroundShipReset.pooled(0); check(GroundGuardCombat.forgot == 0, "nonship pool notification is ignored");
        GroundShipReset.pooled(31); check(GroundGuardCombat.forgot == 31, "pool reset must forget guard combat state");
    }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        // Identity only: no uninitialized Minecraft world method is called in these selected production paths.
        Field uf = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); uf.setAccessible(true);
        world = (ServerLevel) ((sun.misc.Unsafe) uf.get(null)).allocateInstance(ServerLevel.class);
        String mode = args.length == 0 ? "all" : args[0];
        if (mode.equals("all") || mode.equals("heading")) heading();
        if (mode.equals("all") || mode.equals("template")) missingTemplate();
        if (mode.equals("all") || mode.equals("graft")) graft();
        if (mode.equals("all") || mode.equals("callback")) callbacks();
        if (mode.equals("all") || mode.equals("pool")) pooled();
        System.out.println("GroundBodyChecks " + mode + ": " + assertions + " assertions PASS (native MC state/heading, external TAOV observations)");
    }
}
