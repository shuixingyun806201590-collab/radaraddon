package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.mixinduck.ICannonAccess;
import com.yourname.radaraddon.ai.ground.gun.GroundGunFrame;
import com.yourname.radaraddon.ai.ground.gun.GroundGunHold;
import com.yourname.radaraddon.ai.ground.gun.GroundGunSpec;
import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.gun.GroundTurretMount;
import com.yourname.radaraddon.crew.CrewGun;
import com.yourname.radaraddon.ai.ground.ifv.GroundIfvTarget;
import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/** Exercises actual cannon idle/aim/fire, full gunnery/solver, and observations of native axis commands. */
public final class GuardCannonHoldChecks {
    static int assertions, scenarios, failures;
    static final String START = "GuardCannonReloadStart", UNTIL = "GuardCannonReloadUntil";
    static final GroundIfvTarget FIRST = target("first", -100, 1, 0), NEXT = target("next", 70, 4, 70);
    static GroundIfvTarget target(String name, double x, double y, double z) {
        return new GroundIfvTarget("ship:" + name, new UUID(18, 1), 99, null, "", "", new Vec3(x, y, z), Vec3.ZERO, 1.0);
    }
    static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    static void near(double value, double expected, String reason) { check(Math.abs(value - expected) < 1e-8, reason + " actual=" + value + " expected=" + expected); }
    static void scenario(String name, Runnable body) {
        scenarios++;
        try { body.run(); System.out.println("PASS " + name); }
        catch (AssertionError failure) { failures++; System.out.println("FAIL " + name + ": " + failure.getMessage()); }
    }
    static final class CannonBlock extends BlockEntity implements ICannonAccess {
        CannonBlock(BlockPos pos) { super(pos, "createbigcannons:cannon_mount"); }
        public boolean taov$isAssembled() { return true; }
    }
    static final class Rig {
        final ServerLevel level = new ServerLevel();
        final BlockEntity core = new BlockEntity(new BlockPos(30000001, 64, 30000001), "radaraddon:ground_ai_core");
        final CannonBlock mount = new CannonBlock(new BlockPos(30000002, 65, 30000004));
        final GroundGuardCannon cannon;
        final GroundTurretMount port;
        final GroundGunnery gunnery;
        Rig() {
            GroundGunHold.clear(); CrewGun.owns = false; GroundTurretMount.nativeSuccess = true;
            level.time = 1000; level.blocks.put(core.getBlockPos(), core); level.blocks.put(mount.getBlockPos(), mount);
            cannon = GroundGuardCannon.find(level, 42, core); port = GroundTurretMount.last;
            check(cannon != null, "native N90M finder failed");
            try { Field field = GroundGuardCannon.class.getDeclaredField("gun"); field.setAccessible(true); gunnery = (GroundGunnery) field.get(cannon); }
            catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
        }
        void aim(GroundIfvTarget target) { level.time++; cannon.aim(target); }
        void idle() { level.time++; cannon.idle(); }
        void acquire(GroundIfvTarget target) {
            for (int i = 0; i < 100 && !cannon.ready(); i++) aim(target);
            check(cannon.hasSolution() && cannon.ready(), "full solver failed to acquire: " + cannon.status());
        }
    }

    public static void main(String[] args) {
        scenario("N90M waits at physical nonzero axes and updates muzzle", () -> {
            Rig rig = new Rig(); rig.port.yaw = 43; rig.port.pitch = 12;
            rig.port.omega = new double[] {0, 0.3, 0};
            for (int i = 0; i < 30; i++) {
                rig.idle(); near(rig.port.yaw, 43, "waiting yaw drifted"); near(rig.port.pitch, 12, "waiting pitch drifted");
                check(!rig.cannon.hasSolution() && !rig.cannon.ready() && !rig.cannon.fire(), "waiting retained firing permission");
            }
            near(rig.port.commandYaw, 43, "native yaw command was not the physical pose");
            near(rig.port.commandPitch, 12, "native pitch command was not the physical pose");
            Vec3 muzzle = rig.cannon.muzzle(); double[] direction = GroundGunFrame.dir(43, 12);
            near(muzzle.x, direction[0] * 9, "muzzle x stopped updating");
            near(muzzle.y, 1 + direction[1] * 9, "muzzle y stopped updating");
            near(muzzle.z, direction[2] * 9, "muzzle z stopped updating");
            check(rig.port.fires == 0 && rig.cannon.path() == null, "waiting exposed a stale shot/path");
        });
        scenario("lost contact cancels pending command without homing", () -> {
            Rig rig = new Rig(); rig.port.yaw = 35; rig.port.pitch = 11; rig.port.applyCommands = false;
            rig.aim(FIRST); check(Math.abs(rig.port.commandYaw - 35) > 1, "setup did not produce pending traverse");
            int commands = rig.port.commands; rig.idle();
            check(rig.port.commands > commands, "waiting did not cancel stale pending target command");
            near(rig.port.commandYaw, 35, "waiting reused target/home yaw"); near(rig.port.commandPitch, 11, "waiting reused stale pitch slew");
            check(!rig.gunnery.solved() && !rig.gunnery.ready() && !rig.gunnery.fire(), "lost target still eligible for fire");
        });
        scenario("full110tick reload continues while waiting and later aim resumes", () -> {
            Rig rig = new Rig(); rig.acquire(FIRST); check(rig.cannon.fire(), "setup shot failed");
            long shot = rig.level.time; int ammo = rig.gunnery.ammo(); int inserts = rig.port.inserts;
            rig.port.yaw = -35; rig.port.pitch = 8;
            for (int elapsed = 1; elapsed <= 110; elapsed++) {
                rig.idle(); near(rig.port.yaw, -35, "reload wait yaw homed"); near(rig.port.pitch, 8, "reload wait pitch homed");
                check(!rig.cannon.ready() && !rig.cannon.fire(), "waiting automatically fired");
                check(rig.core.data.getLong(START) == shot && rig.core.data.getLong(UNTIL) == shot + 110, "waiting reset persistent reload window");
                if (elapsed < 20) check(rig.port.inserts == inserts, "waiting bypassed native breech-cycle delay");
                if (elapsed < 110) check(!rig.gunnery.loaded(), "waiting bypassed110tick reload cooldown");
            }
            check(rig.gunnery.loaded() && rig.port.inserts >= inserts + 2, "waiting did not finish normal native reload");
            check(rig.gunnery.ammo() == ammo && rig.port.fires == 1, "waiting reset magazine or shot count");
            long solves = rig.gunnery.solves(); rig.aim(NEXT);
            check(rig.gunnery.solves() > solves && !rig.cannon.ready(), "new target reused stale solve or stable authorization");
            rig.acquire(NEXT); check(rig.cannon.fire(), "new target could not fire after normal reload");
            check(rig.gunnery.ammo() == ammo - 1 && rig.port.fires == 2, "resumed target did not consume exactly one native shot");
        });
        scenario("same target reacquisition forces fresh command from actual pitch", () -> {
            Rig rig = new Rig(); rig.acquire(FIRST); rig.port.applyCommands = false;
            rig.port.yaw = 35; rig.port.pitch = 10; rig.idle();
            rig.port.yaw = 32; rig.port.pitch = 7; int commands = rig.port.commands; long solves = rig.gunnery.solves();
            // Same tick is deliberate: no resend deadline from waiting may suppress the new target command.
            rig.cannon.aim(FIRST);
            check(rig.port.commands > commands && rig.gunnery.solves() > solves, "same-tick same-target resume kept stale caches");
            check(Math.abs(rig.port.commandYaw - 32) > 1, "resume kept waiting yaw");
            check(Math.abs(rig.port.commandPitch - 7) <= 0.30000001, "resume slewed from stale pitch rather than actual pose");
            check(!rig.cannon.ready() && !rig.cannon.fire(), "resume skipped new stabilization");
        });
        scenario("manual ownership quiet and physical pose retained on return", () -> {
            Rig rig = new Rig(); rig.port.yaw = 37; rig.port.pitch = 14; rig.idle();
            int commands = rig.port.commands, inserts = rig.port.inserts, idles = rig.port.idles;
            GroundGunHold.hold(42, rig.level.time); rig.port.yaw = 83; rig.port.pitch = 7;
            for (int i = 0; i < 8; i++) { rig.idle(); check(!rig.cannon.fire(), "AI fired during manual lease"); }
            check(rig.port.commands == commands && rig.port.inserts == inserts && rig.port.idles == idles, "waiting wrote through manual lease");
            GroundGunHold.release(42); rig.idle(); near(rig.port.yaw, 83, "return restored a pre-manual yaw"); near(rig.port.pitch, 7, "return restored a pre-manual pitch");
            CrewGun.owns = true; commands = rig.port.commands; rig.idle();
            check(rig.port.commands == commands && !rig.cannon.fire(), "crew mount ownership did not suppress waiting writes");
            CrewGun.owns = false;
        });
        scenario("legacy T72 hold still homes nose and level", () -> {
            Rig rig = new Rig(); rig.port.yaw = 45; rig.port.pitch = 9;
            GroundGunnery legacy = new GroundGunnery(rig.port, GroundGunSpec.t72(null), 42);
            legacy.hold(); for (int i = 0; i < 50; i++) { rig.level.time++; legacy.tick(); }
            near(rig.port.yaw, 0, "legacy hold no longer homes hull nose"); near(rig.port.pitch, 0, "legacy hold no longer levels pitch");
            check(!legacy.ready() && !legacy.solved() && !legacy.fire(), "legacy hold became armed");
        });
        System.out.println("GuardCannonHoldChecks scenarios=" + scenarios + " assertions=" + assertions + " failures=" + failures);
        if (failures > 0) throw new AssertionError("failed waiting-pose scenarios: " + failures);
    }
}
