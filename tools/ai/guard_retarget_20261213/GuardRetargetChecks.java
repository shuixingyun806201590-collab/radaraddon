package com.yourname.radaraddon.ai.ground.core;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.ai.ground.guards.GroundGuardCombat;
import com.yourname.radaraddon.ai.ground.guards.NativeGunBoundary;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTargets;
import com.yourname.radaraddon.ai.ground.secondary.GroundGuardDevices;
import com.yourname.radaraddon.ai.ship.core.ShipCores;
import com.yourname.radaraddon.campaign.soldier.FriendlySoldier;
import com.yourname.radaraddon.compat.taov.TaovAllyIff;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Actual core/controller/identity/gate; only engine, visibility and native weapon boundaries are controlled. */
public final class GuardRetargetChecks {
    static int assertions, scenarios, failures, serial, maximumRays;
    static final long SELF = 42;
    static ServerLevel world;
    static GroundCoreBlockEntity core;

    static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    static UUID id() { return new UUID(41, ++serial); }
    static void scenario(String name, Runnable body) {
        scenarios++;
        try {
            body.run();
            check(NativeGunBoundary.illegalFires == 0, "native fire callback received an invalid old target");
            System.out.println("PASS " + name);
        } catch (AssertionError failure) {
            failures++; System.out.println("FAIL " + name + ": " + failure.getMessage());
        }
    }
    static void reset(String model) {
        GroundGuardCombat.clearAll(); GroundIfvTargets.clearAll();
        IffRegistry.FRIENDS.clear(); TaovAllyIff.SHIPS.clear(); TaovAllyIff.PLAYERS.clear(); ShipCores.OWNERS.clear();
        NativeGunBoundary.fires = NativeGunBoundary.aims = NativeGunBoundary.idles = NativeGunBoundary.releases = NativeGunBoundary.finds = 0;
        NativeGunBoundary.instances = NativeGunBoundary.illegalFires = NativeGunBoundary.cooldownTicks = 0;
        NativeGunBoundary.found = NativeGunBoundary.ready = NativeGunBoundary.solved = NativeGunBoundary.lane = true;
        NativeGunBoundary.manual = false; NativeGunBoundary.lastTarget = null; NativeGunBoundary.lastShotAt = Long.MIN_VALUE;
        NativeGunBoundary.heading = 0; NativeGunBoundary.onReady = null;
        NativeGunBoundary.actions.clear(); NativeGunBoundary.shotTargets.clear(); NativeGunBoundary.unsolvable.clear();
        GroundGuardDevices.authorized = GroundGuardDevices.defenses = 0; GroundGuardDevices.lastTarget = null;
        world = new ServerLevel("guard-retarget", new MinecraftServer());
        NativeGunBoundary.level = world; NativeGunBoundary.sourceId = SELF;
        hull(SELF, 0, 0);
        core = new GroundCoreBlockEntity(new BlockPos(0, 0, 0), new BlockState()); core.level = world; core.ship = SELF;
        CompoundTag data = new CompoundTag(); data.putString("DriveModel", model); core.load(data);
        world.blocks.put(core.getBlockPos(), core);
    }
    static void hull(long id, double x, double z) {
        VsPhysics.Hull hull = new VsPhysics.Hull(x, 1, z);
        hull.id = id; hull.level = world; world.hulls.put(id, hull);
    }
    static ServerPlayer player(double x, double z) {
        ServerPlayer player = new ServerPlayer(world, id()); player.pos = new Vec3(x, 0, z);
        player.gameMode.mode = GameType.CREATIVE; world.add(player); return player;
    }
    static ServerPlayer ship(long number, double x, double z) {
        ServerPlayer owner = player(x, z); owner.shipId = number; hull(number, x, z); return owner;
    }
    static FriendlySoldier soldier(ServerPlayer owner, double x, int bucket) {
        UUID uuid; do { uuid = id(); } while (Math.floorMod(uuid.hashCode(), 8) != bucket);
        FriendlySoldier soldier = new FriendlySoldier(world, uuid, owner.getUUID());
        soldier.pos = new Vec3(x, 0, 0); world.entities.put(uuid, soldier); return soldier;
    }
    static void tick(long now) {
        world.time = now; world.rays = 0; world.rayEnds.clear(); NativeGunBoundary.actions.clear();
        core.serverTick(); maximumRays = Math.max(maximumRays, world.rays);
    }
    static void run(long from, long to) { for (long tick = from; tick <= to; tick++) tick(tick); }
    static void aimed(String key) {
        check(key.equals(NativeGunBoundary.lastTarget) && NativeGunBoundary.actions.contains("AIM:" + key),
                "expected immediate aim at " + key + ", got " + NativeGunBoundary.actions + "; " + GroundGuardCombat.status(world, SELF));
    }
    static void direct(String key) {
        aimed(key);
        check(!NativeGunBoundary.actions.contains("IDLE") && !NativeGunBoundary.actions.contains("RELEASE"),
                "valid successor passed through an idle/release command: " + NativeGunBoundary.actions);
    }

    public static void main(String[] args) {
        for (String model : new String[] {"n90m", "z90m"}) {
            scenario(model + " loss before scan deadline switches in same tick", () -> {
                reset(model); ServerPlayer old = ship(81, 40, 0); ship(82, 60, 15); run(0, 20); aimed("ship:81");
                old.alive = false; int shots = NativeGunBoundary.fires; tick(21); direct("ship:82");
                check(NativeGunBoundary.fires == shots, "new target inherited old acquisition confirmation");
                run(22, 30); check(NativeGunBoundary.fires == shots, "new target fired before ten confirming ticks");
                tick(31); check(NativeGunBoundary.fires == shots + 1 && NativeGunBoundary.shotTargets.get(shots).equals("ship:82"),
                        "confirmed successor did not fire at its own target identity");
            });
            scenario(model + " nearest successor ignores old eight-slot cursor", () -> {
                reset(model); ServerPlayer old = ship(81, 20, 0);
                for (int i = 1; i < 24; i++) ship(81 + i, 20 + i * 5, 0);
                run(0, 40); aimed("ship:81"); old.alive = false; tick(41); direct("ship:82");
            });
            scenario(model + " dead removed allied and occluded candidates are skipped", () -> {
                reset(model); ServerPlayer old = ship(81, 20, 0), dead = ship(82, 30, 15), removed = ship(83, 35, 15);
                ship(84, 40, 15); ship(85, 45, 15); ship(86, 60, 0); ship(87, 90, 0);
                dead.alive = false; removed.removed = true; IffRegistry.FRIENDS.add(84L); world.blockedEnds.add(45);
                run(0, 40); aimed("ship:81"); old.alive = false; tick(41); direct("ship:86");
            });
            scenario(model + " IFF change immediately changes target without travel pose", () -> {
                reset(model); ship(81, 40, 15); ship(82, 60, 0); run(0, 40); aimed("ship:81");
                IffRegistry.FRIENDS.add(81L); tick(41); direct("ship:82");
            });
            scenario(model + " unloaded VS hull immediately gives way to next enemy", () -> {
                reset(model); ship(81, 40, 15); ship(82, 60, 0); run(0, 40); aimed("ship:81");
                world.hulls.get(81L).loaded = false; tick(41); direct("ship:82");
            });
            scenario(model + " newly occluded old target does not monopolize acquisition", () -> {
                reset(model); ship(81, 40, 15); ship(82, 60, 0); run(0, 40); aimed("ship:81");
                world.blockedEnds.add(40); tick(41); direct("ship:82");
                run(42, 60); check(NativeGunBoundary.lastTarget.equals("ship:82"), "blocked nearer old target stole the current valid successor");
            });
            scenario(model + " nearest infantry survives old sensing-bucket exclusion", () -> {
                reset(model); ServerPlayer owner = player(300, 30);
                FriendlySoldier old = soldier(owner, 40, 7), nearest = soldier(owner, 60, 0);
                soldier(owner, 90, 4); run(0, 40); aimed("infantry:" + old.getUUID());
                old.alive = false; tick(41); direct("infantry:" + nearest.getUUID());
            });
            scenario(model + " blocked eight-ray slice resumes next tick", () -> {
                reset(model); for (int i = 0; i < 9; i++) { ship(100 + i, 20 + i * 5, 0); if (i < 8) world.blockedEnds.add(20 + i * 5); }
                run(0, 19); tick(20);
                check(world.rays <= 8 && NativeGunBoundary.aims == 0, "first blocked candidate slice exceeded eight rays or aimed through cover");
                tick(21); aimed("ship:108"); check(world.rays <= 9, "continuation exceeded its ray work budget");
                check(NativeGunBoundary.fires == 0, "continued acquisition bypassed confirmation");
            });
            scenario(model + " continuation does not skip nearest after candidate list compaction", () -> {
                reset(model); ServerPlayer first = null;
                for (int i = 0; i < 9; i++) {
                    ServerPlayer current = ship(100 + i, 20 + i * 5, 0);
                    if (i == 0) first = current;
                    if (i < 8) world.blockedEnds.add(20 + i * 5);
                }
                run(0, 20); check(NativeGunBoundary.aims == 0, "compaction setup did not stop after blocked eight-ray slice");
                first.alive = false; ship(109, 65, 0); tick(21); direct("ship:108");
            });
            scenario(model + " 32 blocked candidates remain bounded and exhaustion backs off", () -> {
                reset(model); for (int i = 0; i < 32; i++) { ship(100 + i, 20 + i * 5, 0); world.blockedEnds.add(20 + i * 5); }
                run(0, 19);
                for (long now = 20; now <= 23; now++) { tick(now); check(world.rays <= 8, "dense blocked list exceeded eight candidate rays in one tick"); }
                check(NativeGunBoundary.aims == 0 && NativeGunBoundary.fires == 0, "blocked target reached native aim/fire");
                for (long now = 24; now <= 26; now++) { tick(now); check(world.rays == 0, "exhausted list did not respect four-tick retry spacing"); }
                world.blockedEnds.remove(175); run(27, 30); aimed("ship:131");
                check(world.rays <= 9, "last visible candidate exceeded bounded continuation");
            });
            scenario(model + " continuously changing candidate identities still cap one pass at 32", () -> {
                reset(model); run(0, 19);
                for (long now = 20; now <= 26; now++) {
                    for (ServerPlayer previous : new java.util.ArrayList<>(world.players())) world.remove(previous);
                    world.blockedEnds.clear();
                    for (int i = 0; i < 32; i++) {
                        ship(1000 + now * 100 + i, 20 + i * 5, 0); world.blockedEnds.add(20 + i * 5);
                    }
                    tick(now);
                    check(world.rays == (now <= 23 ? 8 : 0),
                            "fresh identity churn bypassed eight-per-tick/32-per-pass cap or four-tick exhaustion delay at " + now);
                }
                check(NativeGunBoundary.aims == 0 && NativeGunBoundary.fires == 0, "churning blocked candidates authorized native aim/fire");
            });
            scenario(model + " retarget preserves native reload deadline and same gun", () -> {
                reset(model); NativeGunBoundary.cooldownTicks = 110;
                ServerPlayer old = ship(81, 40, 15); ship(82, 60, 0); run(0, 40);
                check(NativeGunBoundary.fires == 1, "reload setup did not emit exactly its initial shot");
                long due = NativeGunBoundary.lastShotAt + 110; int instances = NativeGunBoundary.instances;
                old.alive = false; tick(41); direct("ship:82"); run(42, due - 1);
                check(NativeGunBoundary.fires == 1 && NativeGunBoundary.instances == instances, "retarget recreated/reloaded weapon or shortened cooldown");
                tick(due); check(NativeGunBoundary.fires == 2 && NativeGunBoundary.shotTargets.get(1).equals("ship:82"),
                        "loaded gun did not fire at confirmed successor when original deadline expired");
            });
            scenario(model + " no old shot when identity expires at readiness callback", () -> {
                reset(model); ServerPlayer old = ship(81, 40, 15); ship(82, 60, 0); run(0, 40);
                int before = NativeGunBoundary.fires; check(before > 0, "readiness setup never fired");
                NativeGunBoundary.onReady = () -> old.alive = false;
                tick(41); check(NativeGunBoundary.fires == before, "native fire ran before current identity refresh");
                tick(42); direct("ship:82");
            });
            scenario(model + " empty search retains weapon and last commanded angle", () -> {
                reset(model); ServerPlayer old = ship(81, 40, 20); run(0, 40);
                double heading = NativeGunBoundary.heading; int aims = NativeGunBoundary.aims, shots = NativeGunBoundary.fires;
                int instances = NativeGunBoundary.instances, releases = NativeGunBoundary.releases, queries = world.spatialQueries;
                old.alive = false; run(41, 80);
                check(NativeGunBoundary.heading == heading && NativeGunBoundary.aims == aims, "empty search issued a new aim/home direction");
                check(NativeGunBoundary.instances == instances && NativeGunBoundary.releases == releases, "empty search dropped native gun ownership");
                check(NativeGunBoundary.fires == shots, "empty search fired stale old target");
                check(world.spatialQueries - queries <= 12, "empty search queried loaded infantry on every tick instead of bounded retry");
                check(GroundGuardDevices.defenses > 40, "target loss stopped APS maintenance");
            });
            scenario(model + " nearer newcomer does not interrupt a valid current target", () -> {
                reset(model); ship(81, 70, 20); run(0, 40); aimed("ship:81"); ship(82, 20, 0); tick(41); direct("ship:81");
            });
        }
        GroundGuardCombat.clearAll(); GroundIfvTargets.clearAll();
        System.out.println("GuardRetargetChecks scenarios=" + scenarios + " assertions=" + assertions + " failures=" + failures + " maxRaysInTick=" + maximumRays);
        if (failures != 0) throw new AssertionError("failed scenarios: " + failures);
    }
}
