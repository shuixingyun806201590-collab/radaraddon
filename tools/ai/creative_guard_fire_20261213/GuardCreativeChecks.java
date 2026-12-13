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

/** Calls actual core tick, guard acquisition, target refresh, friendly path and fire gate. */
public final class GuardCreativeChecks {
    static int assertions, scenarios, failures, serial;
    static final long SELF = 42, TARGET = 81;
    static ServerLevel world;
    static GroundCoreBlockEntity core;

    static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    static UUID id() { return new UUID(41, ++serial); }
    static void scenario(String name, Runnable body) {
        scenarios++;
        try { body.run(); System.out.println("PASS " + name); }
        catch (AssertionError failure) { failures++; System.out.println("FAIL " + name + ": " + failure.getMessage()); }
    }
    static void hull(long id, double x, double z) {
        VsPhysics.Hull hull = new VsPhysics.Hull(x, 1, z);
        hull.id = id; hull.level = world; world.hulls.put(id, hull);
    }
    static void reset(String model) {
        GroundGuardCombat.clearAll(); GroundIfvTargets.clearAll();
        IffRegistry.FRIENDS.clear(); TaovAllyIff.SHIPS.clear(); TaovAllyIff.PLAYERS.clear(); ShipCores.OWNERS.clear();
        NativeGunBoundary.fires = NativeGunBoundary.aims = NativeGunBoundary.idles = NativeGunBoundary.releases = NativeGunBoundary.finds = 0;
        NativeGunBoundary.found = NativeGunBoundary.ready = NativeGunBoundary.solved = NativeGunBoundary.lane = true;
        NativeGunBoundary.manual = false; NativeGunBoundary.lastTarget = null;
        GroundGuardDevices.authorized = GroundGuardDevices.defenses = 0; GroundGuardDevices.lastTarget = null;
        world = new ServerLevel("guard-test", new MinecraftServer()); hull(SELF, 0, 0);
        core = new GroundCoreBlockEntity(new BlockPos(0, 0, 0), new BlockState()); core.level = world; core.ship = SELF;
        CompoundTag data = new CompoundTag(); data.putString("DriveModel", model); core.load(data);
        world.blocks.put(core.getBlockPos(), core);
    }
    static ServerPlayer player(double x, double z, GameType mode) {
        ServerPlayer player = new ServerPlayer(world, id()); player.pos = new Vec3(x, 0, z); player.gameMode.mode = mode;
        world.add(player); return player;
    }
    static FriendlySoldier soldier(ServerPlayer owner) {
        FriendlySoldier soldier = new FriendlySoldier(world, id(), owner.getUUID()); soldier.pos = new Vec3(60, 0, 0);
        world.entities.put(soldier.getUUID(), soldier); return soldier;
    }
    static void run(long first, long last) { for (long tick = first; tick <= last; tick++) { world.time = tick; core.serverTick(); } }
    static void firesAt(String key) {
        check(NativeGunBoundary.fires > 0, "real controller did not invoke native gun fire: " + GroundGuardCombat.status(world, SELF));
        check(key.equals(NativeGunBoundary.lastTarget), "main gun did not aim at expected identity");
        check(key.equals(GroundGuardDevices.lastTarget) && GroundGuardDevices.authorized > 0, "secondary authorization did not receive same valid target");
    }

    public static void main(String[] args) {
        for (String model : new String[] {"n90m", "z90m"}) {
            for (GameType mode : new GameType[] {GameType.SURVIVAL, GameType.CREATIVE}) {
                scenario(model + " " + mode + " owned infantry", () -> {
                    reset(model); ServerPlayer owner = player(300, 20, mode); FriendlySoldier target = soldier(owner); run(0, 100);
                    firesAt("infantry:" + target.getUUID()); check(GroundGuardDevices.defenses > 0, "combat disabled APS assistance");
                });
                scenario(model + " " + mode + " occupied VS hull", () -> {
                    reset(model); ServerPlayer owner = player(80, 0, mode); owner.shipId = TARGET; hull(TARGET, 80, 0); run(0, 100);
                    firesAt("ship:" + TARGET);
                });
            }
            scenario(model + " infantry survives survival to creative switch", () -> {
                reset(model); ServerPlayer owner = player(300, 20, GameType.SURVIVAL); FriendlySoldier target = soldier(owner); run(0, 100);
                int shots = NativeGunBoundary.fires; check(shots > 0, "survival setup did not fire"); owner.gameMode.mode = GameType.CREATIVE;
                run(101, 120); check(NativeGunBoundary.fires > shots, "creative switch removed owned soldier target"); firesAt("infantry:" + target.getUUID());
            });
            scenario(model + " occupied hull survives survival to creative switch", () -> {
                reset(model); ServerPlayer owner = player(80, 0, GameType.SURVIVAL); owner.shipId = TARGET; hull(TARGET, 80, 0); run(0, 100);
                int shots = NativeGunBoundary.fires; check(shots > 0, "survival setup did not fire"); owner.gameMode.mode = GameType.CREATIVE;
                run(101, 120); check(NativeGunBoundary.fires > shots, "creative switch removed occupied hull target"); firesAt("ship:" + TARGET);
            });
            scenario(model + " creative on foot stays exempt", () -> {
                reset(model); player(60, 0, GameType.CREATIVE); run(0, 100); check(NativeGunBoundary.fires == 0, "creative player body became a target");
            });
            scenario(model + " unrelated creative bystander blocks hull shot", () -> {
                reset(model); ServerPlayer owner = player(80, 0, GameType.CREATIVE); owner.shipId = TARGET; hull(TARGET, 80, 0);
                player(40, 0, GameType.CREATIVE); run(0, 100); check(NativeGunBoundary.fires == 0, "unrelated creative bystander protection was bypassed");
            });
            scenario(model + " ship IFF remains protected", () -> {
                reset(model); ServerPlayer owner = player(80, 0, GameType.CREATIVE); owner.shipId = TARGET; hull(TARGET, 80, 0);
                IffRegistry.FRIENDS.add(TARGET); run(0, 100); check(NativeGunBoundary.fires == 0, "explicit allied hull became a target");
            });
            scenario(model + " infantry IFF remains protected", () -> {
                reset(model); ServerPlayer owner = player(300, 20, GameType.CREATIVE); soldier(owner); TaovAllyIff.PLAYERS.add(owner.getUUID());
                run(0, 100); check(NativeGunBoundary.fires == 0, "explicit allied infantry owner became a target");
            });
            scenario(model + " creative source owner retains hostile combat", () -> {
                reset(model); ServerPlayer source = player(0, 20, GameType.CREATIVE); ShipCores.OWNERS.put(SELF, source.getUUID());
                ServerPlayer owner = player(300, 20, GameType.CREATIVE); FriendlySoldier target = soldier(owner); run(0, 100);
                firesAt("infantry:" + target.getUUID()); int shots = NativeGunBoundary.fires;
                source.team = owner.team = "same"; run(101, 120); check(NativeGunBoundary.fires == shots, "scoreboard ally change did not stop shots");
            });
            scenario(model + " mode loss and disconnect revoke owned infantry", () -> {
                reset(model); ServerPlayer owner = player(300, 20, GameType.CREATIVE); soldier(owner); run(0, 100);
                int shots = NativeGunBoundary.fires; check(shots > 0, "creative setup did not fire"); owner.gameMode.mode = GameType.SPECTATOR;
                run(101, 120); check(NativeGunBoundary.fires == shots, "spectator ownership still armed");
                owner.gameMode.mode = GameType.CREATIVE; run(121, 180); check(NativeGunBoundary.fires > shots, "creative restoration could not reacquire");
                shots = NativeGunBoundary.fires; world.remove(owner); run(181, 200); check(NativeGunBoundary.fires == shots, "disconnected owner still armed");
            });
        }
        GroundGuardCombat.clearAll(); GroundIfvTargets.clearAll();
        System.out.println("GuardCreativeChecks scenarios=" + scenarios + " assertions=" + assertions + " failures=" + failures);
        if (failures != 0) throw new AssertionError("failed scenarios: " + failures);
    }
}
