package com.yourname.radaraddon.cannon20probe;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import com.yourname.radaraddon.cannon.AutocannonShellEntity;
import com.yourname.radaraddon.cannon.client.CannonSettingsScreen;
import static com.yourname.radaraddon.cannon.AircraftCannonRegistry.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Integrated server, live redstone and a short belt. Never install in a player profile. */
@Mod.EventBusSubscriber(modid = "radaraddon", value = Dist.CLIENT)
public final class Cannon20Probe {
    private static final int WEAPONS = 8, EMBEDDED = WEAPONS, SUPPLY = EMBEDDED + 1, ICONS = SUPPLY + 1, SETTINGS = ICONS + 1;
    private static final String[] VIEWS = {"01-receiver", "02-30mm", "03-rotary", "04-heavy", "05-twin",
            "06-40mm", "07-57mm", "08-75mm", "09-embedded", "10-supply", "11-icons", "12-settings"};
    private static final int[] FUSE_MODELS = {1, 5, 6, 7};
    private static final int STANDARD = 4;
    private static final String[] AMMO = {"MIXED", "HEI", "API", "APDS", "APHE", "VT"};
    private static final int SUPPLIES = AMMO.length - 1;
    private static final int VT_START = WEAPONS * STANDARD + 2 * FUSE_MODELS.length;
    private static CompletableFuture<Void> pending;
    private static boolean done = System.getProperty("tk017.slot") == null
            || Boolean.getBoolean("cannon20.belt") || Boolean.getBoolean("cannon20.vfx") && !Boolean.getBoolean("cannon20.seat");
    private static int view = -1, ticks = -65, frames;
    private static boolean active, rendered, failed;
    private static Vec3 eye;
    private static float yaw, pitch;
    private static double fov;
    private static BlockPos gun;
    private static final Map<UUID, Vec3> launches = new HashMap<>();
    private static ServerPlayer tester;
    private static int test, fired, impacts;
    private static long startTick, lastShot;
    private static boolean fuseTrial;
    private static boolean vtTrial, restorePeaceful;
    private static Mob safeTarget, airTarget;
    private static AutocannonShellEntity fuseRound;
    private static long armedAt = -1;
    private static int pickPhase, pickTick, useEvents;
    private static Vec3 fuseContact;
    private static net.minecraft.world.entity.animal.IronGolem entityPlate;

    private static boolean contactAtTarget(Vec3 point) {
        return entityPlate != null ? entityPlate.getBoundingBox().inflate(.12).contains(point)
                : Math.abs(point.z - (gun.getZ() - 5)) < .005;
    }
    private static volatile boolean staged, readyToShoot, completed;

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException("C20 " + message);
    }

    private static AircraftCannonBlockEntity feed() {
        return (AircraftCannonBlockEntity) tester.serverLevel().getBlockEntity(gun);
    }

    private static void stage(ServerPlayer sp) {
        var level = sp.serverLevel();
        check(sp.isSpectator() || sp.setGameMode(GameType.SPECTATOR), "spectator");
        tester = sp;
        gun = sp.blockPosition().above(24);
        for (int x = -5; x <= 5; x++) for (int z = -6; z <= 12; z++) {
            BlockPos p = gun.offset(x, -2, z);
            check(level.hasChunkAt(p) && level.isEmptyBlock(p), "floor " + p);
            level.setBlock(p, Blocks.SMOOTH_QUARTZ.defaultBlockState(), 2);
        }
        for (int y = -1; y <= 4; y++) for (int z = -6; z <= 12; z++)
            level.setBlock(gun.offset(-5, y, z), Blocks.SMOOTH_QUARTZ.defaultBlockState(), 2);
        check(level.isEmptyBlock(gun) && SHELL.isPresent() && SHELL30.isPresent() && SHELL40.isPresent()
                && SHELL57.isPresent() && SHELL75.isPresent() && FIRE57.isPresent() && FIRE75.isPresent()
                && BOLT57.isPresent() && BOLT75.isPresent(), "registry / gun position");
        check(level.setBlock(gun.north(6), Blocks.BEDROCK.defaultBlockState(), 3), "stop plate");
        // The setup callback can run between tick phases. Arm only at a known server tick boundary.
        staged = true;
    }

    private static Block weapon(int n) {
        return switch (n) {
            case 0 -> GUN.get();
            case 1 -> GUN30.get();
            case 2 -> GUN_ROTARY.get();
            case 3 -> GUN_HEAVY.get();
            case 4 -> GUN_TWIN.get();
            case 5 -> GUN40.get();
            case 6 -> GUN57.get();
            case 7 -> GUN75.get();
            default -> throw new IllegalArgumentException("weapon " + n);
        };
    }

    private static Item supply(int n) {
        return switch (n) {
            case 1 -> HEI.get();
            case 2 -> API.get();
            case 3 -> APDS.get();
            case 4 -> APHE.get();
            case 5 -> VT.get();
            default -> throw new IllegalArgumentException("supply " + n);
        };
    }

    private static void install(int n) {
        var level = tester.serverLevel();
        if (!level.isEmptyBlock(gun)) level.removeBlock(gun, false);
        check(level.setBlock(gun, weapon(n).defaultBlockState().setValue(BlockStateProperties.FACING, Direction.NORTH), 3),
                "cannot place " + weapon(n));
        check(feed() != null && feed().rounds() == capacity(n), "default fill " + weapon(n));
    }

    // Independent expectations: never derive pass criteria from the production profiles.
    private static int model() {
        if (vtTrial) return Math.min(7, 5 + test - VT_START);
        if (fuseTrial) return FUSE_MODELS[(test - WEAPONS * STANDARD) / 2];
        return test / STANDARD;
    }
    private static int loadout() { return vtTrial ? 5 : fuseTrial ? 4 : test % STANDARD; }
    private static boolean rotary() { return model() == 2; }
    private static boolean heavy() { return model() == 3; }
    private static boolean twin() { return model() == 4; }
    private static boolean forty() { return model() == 5; }
    private static boolean longBarrel() { return model() == 6 || model() == 7; }
    private static boolean thirty() { return model() == 1 || heavy() || twin(); }
    private static int capacity(int n) { return switch(n) {
        case 1 -> 150;
        case 2 -> 500;
        case 3 -> 800;
        case 5 -> 80;
        case 6 -> 60;
        case 7 -> 36;
        default -> 250;
    }; }
    private static int group() { return heavy() ? 3 : twin() || rotary() ? 2 : 1; }
    private static int spin() { return heavy() ? 6 : rotary() ? 5 : 0; }
    private static int interval() { return model() == 0 ? 2 : model() == 1 ? 3 : model() == 6 ? 10 : 1; }
    // 180 rpm = 20 ticks per three rounds. Check two complete cycles independently.
    private static final int[] SCHEDULE_40 = {1, 8, 15, 21, 28, 35, 41};
    private static final int[] SCHEDULE_75 = {1, 28, 55, 81};
    private static int shotTick(int index) {
        if (model() == 7) return SCHEDULE_75[index];
        return forty() ? SCHEDULE_40[index] : 1 + spin() + interval() * (index / group());
    }
    private static int loaded() {
        if (loadout() != 0) return Math.min(capacity(model()), 250);
        if (model() == 7) return SCHEDULE_75.length;
        return forty() ? SCHEDULE_40.length : heavy() || rotary() ? 8 : 4;
    }
    private static int target() { return loadout() == 0 ? loaded() : group(); }
    private static double speed() { return switch(model()) {
        case 1 -> 7.6;
        case 2 -> 8.8;
        case 3 -> 8.2;
        case 4 -> 8.0;
        case 5 -> 7.2;
        case 6 -> 7.8;
        case 7 -> 8.2;
        default -> 8.5;
    }; }
    private static double length() {
        return (model() == 6 ? 40 : model() == 7 ? 37 : forty() ? 23 : heavy() ? 22 : thirty() ? 20 : 18) / 16d;
    }
    private static Vec3 center() { return Vec3.atCenterOf(gun).add(0, 0, -length()); }
    private static Vec3 muzzle(int shot) {
        if (heavy() || rotary()) {
            int tubes = heavy() ? 7 : 6;
            double radius = (heavy() ? 2.5 : 1.36) / 16;
            double angle = 2 * Math.PI * (shot % tubes) / tubes;
            return center().add(radius * Math.cos(angle), radius * Math.sin(angle), 0);
        }
        return twin() ? center().add((shot % 2 == 0 ? -1.7 : 1.7) / 16, 0, 0) : center();
    }

    private static void geometry() {
        var level = tester.serverLevel();
        double length = length();
        var mount = (IWrenchTunableMount) weapon(model());
        int limit = longBarrel() ? 44 : heavy() || forty() ? 36 : thirty() ? 28 : 24;
        double diameter = (longBarrel() ? 8.4 : forty() ? 3.2 : heavy() ? 7.5 : twin() ? 2.4 : model() == 1 ? 4 : model() == 2 ? 4.5 : 3) / 16;
        for (Direction d : Direction.values()) {
            var state = level.getBlockState(gun).setValue(BlockStateProperties.FACING, d);
            var shape = state.getCollisionShape(level, gun);
            var axis = d.getAxis();
            Vec3 tip = Vec3.atLowerCornerOf(d.getNormal()).scale(length);
            check(mount.syncCollision() && mount.syncMuzzle() && mount.range(state, axis) == limit
                    && mount.muzzleOffset(state).distanceTo(tip) < 1e-6, "wrench limit / muzzle " + d);
            if (longBarrel()) {
                var body = mount.embeddedBounds(state);
                double rear = (model() == 6 ? 62 : 65) / 16d;
                check(body != null && Math.abs(body.max(axis) - body.min(axis) - (rear - length)) < 1e-5,
                        "embedded receiver span " + d);
            }
            check(!shape.isEmpty() && Math.abs(shape.max(axis) - (0.5 + length)) < 1e-5
                    && Math.abs(shape.min(axis) - (0.5 - length)) < 1e-5, "barrel " + d + " " + shape);
            if (model() <= 1 || forty() || longBarrel()) check(shape.toAabbs().size() >= 3, "missing barrel sections " + d + " " + shape);
            var right = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
            for (Direction.Axis other : Direction.Axis.values()) if (other != axis) {
                double thickness = shape.max(other) - shape.min(other);
                double expected = diameter + (twin() && other == right ? 3.4 / 16 : 0);
                if (forty() && other != right) {
                    expected = (4 + 1.6) / 16;
                    // Project along local up. The short lower return cylinder occupies only the rear 18 px.
                    Vec3 axisVector = Vec3.atLowerCornerOf(d.getNormal());
                    Vec3 up = Vec3.atLowerCornerOf((axis.isVertical() ? Direction.EAST : d.getClockWise()).getNormal())
                            .cross(axisVector);
                    Vec3 anchor = new Vec3(.5,.5,.5);
                    for (int rear : new int[]{4,6,22,24}) {
                        Vec3 probe = anchor.add(up.scale(-2.8/16)).subtract(axisVector.scale(rear/16d));
                        boolean solid = shape.toAabbs().stream().anyMatch(box -> box.contains(probe));
                        check(solid == (rear == 6 || rear == 22), "40mm cylinder " + d + " at " + rear);
                    }
                }
                check(Math.abs(thickness - expected) < 1e-5, "diameter " + d + " " + thickness);
            }
            if (twin()) {
                boolean leftBarrel = false, rightBarrel = false;
                for (var box : shape.toAabbs()) {
                    double mid = (box.min(right) + box.max(right)) / 2 - .5;
                    check(Math.abs(Math.abs(mid) - 1.7 / 16) < 1e-5
                            && box.max(right) - box.min(right) <= diameter + 1e-5, "twin gap " + d);
                    leftBarrel |= mid < 0;
                    rightBarrel |= mid > 0;
                }
                check(leftBarrel && rightBarrel, "missing twin tube " + d);
            }
        }
        check(feed().localMuzzle().distanceTo(center()) < 1e-6, "unshifted muzzle");
        var collision = level.getBlockState(gun).getCollisionShape(level, gun);
        for (int half : new int[]{-32, 32, -2*limit, 2*limit, 1-2*limit, 2*limit-1}) {
            double pixels = half / 2d, step = pixels / 16d;
            RackVisualShift.writeTag(feed().getPersistentData(), MountShiftMath.pack(0,0,half));
            check(feed().localMuzzle().distanceTo(center().add(0, 0, step)) < 1e-6, "shifted muzzle " + pixels);
            var moved = level.getBlockState(gun).getCollisionShape(level, gun);
            check(Math.abs(moved.min(Direction.Axis.Z) - step - collision.min(Direction.Axis.Z)) < 1e-6
                    && Math.abs(moved.max(Direction.Axis.Z) - step - collision.max(Direction.Axis.Z)) < 1e-6,
                    "shifted barrel " + pixels);
        }
        RackVisualShift.writeTag(feed().getPersistentData(), 0);
        System.out.println("C20_GEOMETRY PASS " + weapon(model()) + " faces=6 feed=" + capacity(model()) + " shift=+/-" + limit + "px");
    }

    // Use the vanilla declaring types so the stand-alone fixture remapper sees inherited members.
    private static net.minecraft.world.level.block.entity.BlockEntity vanillaGun() { return feed(); }

    private static void setAmmo(int count) {
        var tag = vanillaGun().saveWithoutMetadata();
        tag.remove("belt");
        tag.putInt("ammo", count);
        vanillaGun().load(tag);
        check(feed().rounds() == count, "load belt length " + count);
    }

    // Restoring a truncated legacy belt preserves the tail. An odd count starts with AP-I.
    private static int mixedCode(int index) { return 1 + ((loaded() - index) & 1); }

    private static void verifyBelt(int code) {
        var sequence = vanillaGun().saveWithoutMetadata().getByteArray("belt");
        check(sequence.length == feed().rounds(), "saved belt length");
        for (int i = 0; i < sequence.length; i++)
            check(sequence[i] == (code == 0 ? mixedCode(i) : code), "saved round #" + i);
    }

    private static void refill(int code) {
        var level = tester.serverLevel();
        int taken = Math.min(capacity(model()), 250);
        setAmmo(0);
        check(tester.setGameMode(GameType.SURVIVAL), "survival");
        tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(supply(code)));
        var hit = new BlockHitResult(Vec3.atCenterOf(gun), Direction.EAST, gun, false);
        var result = level.getBlockState(gun).use(level, tester, InteractionHand.MAIN_HAND, hit);
        ItemStack left = tester.getMainHandItem();
        boolean conserved = taken == 250 ? left.isEmpty()
                : left.is(supply(code)) && left.getCount() == 1 && left.hasTag()
                && left.getTag().getInt("ammo") == 250 - taken;
        check(result.consumesAction() && feed().rounds() == taken && conserved,
                "resupply " + weapon(model()) + " " + supply(code) + " left=" + left);
        check(feed().nextAmmo() != null && feed().nextAmmo().name().equals(AMMO[code]),
                "next ammo " + feed().nextAmmo());
        verifyBelt(code);
        if (code == 4 && !fuseTrial) System.out.println("C20_APHE PASS " + weapon(model()) + " reload=" + taken + " boxLeft=" + (250-taken));
        if (code == 5 && test < VT_START + 3) System.out.println("C20_VT_LOAD PASS " + weapon(model()) + " reload=" + taken + " boxLeft=" + (250-taken));
        check(tester.setGameMode(GameType.SPECTATOR), "spectator restore");
    }

    private static void rejectVt() {
        // A non-full mixed belt rules out the ordinary full-magazine rejection.
        var level = tester.serverLevel();
        setAmmo(2);
        var original = vanillaGun().saveWithoutMetadata().getByteArray("belt");
        check(tester.setGameMode(GameType.SURVIVAL), "VT survival");
        var box = new ItemStack(VT.get());
        tester.setItemInHand(InteractionHand.MAIN_HAND, box.copy());
        var hit = new BlockHitResult(Vec3.atCenterOf(gun), Direction.EAST, gun, false);
        var result = level.getBlockState(gun).use(level, tester, InteractionHand.MAIN_HAND, hit);
        check(result == net.minecraft.world.InteractionResult.FAIL && ItemStack.matches(box, tester.getMainHandItem())
                && feed().rounds() == 2
                && java.util.Arrays.equals(original, vanillaGun().saveWithoutMetadata().getByteArray("belt")),
                "VT changed incompatible gun or box " + weapon(model()));
        check(tester.setGameMode(GameType.SPECTATOR), "VT spectator restore");
        System.out.println("C20_VT_REJECT PASS " + weapon(model()) + " belt=2 boxLeft=250");
    }

    private static Mob hostile(int distance) {
        var level = tester.serverLevel();
        var point = center().add(2, -1, -distance);
        check(level.hasChunkAt(BlockPos.containing(point)), "VT target chunk");
        Mob mob = net.minecraft.world.entity.EntityType.HUSK.create(level);
        check(mob != null, "VT target");
        mob.setNoAi(true);
        mob.setNoGravity(true);
        mob.setPersistenceRequired();
        mob.setPos(point);
        check(level.addFreshEntity(mob), "VT target spawn");
        return mob;
    }

    private static void vtTargets() {
        var level = tester.serverLevel();
        // This runs only in the disposable TK-017 world after the steel plate has been removed.
        if (test == VT_START && level.getServer().getWorldData().getDifficulty() == Difficulty.PEACEFUL) {
            restorePeaceful = true;
            level.getServer().setDifficulty(Difficulty.EASY, true);
        }
        if (test == VT_START + 3)
            check(level.setBlock(gun.north(6), Blocks.BEDROCK.defaultBlockState(), 3), "VT contact plate");
        safeTarget = hostile(4);
        airTarget = hostile(18);
    }

    private static void checkBurst(AutocannonShellEntity shell, Vec3 point, double traveled) {
        if (test == VT_START + 3) {
            check(!shell.detonatedByProximity() && !shell.fuseArmed() && traveled < 12 && contactAtTarget(point),
                    "VT immediate HE contact");
            System.out.println("C20_VT_CONTACT PASS 75mm travel=" + traveled + " proximity=false");
            return;
        }
        double radius = forty() ? 3.5 : model() == 6 ? 4.5 : 5.5;
        double gap = Math.sqrt(airTarget.getBoundingBox().distanceToSqr(point));
        check(shell.detonatedByProximity() && traveled >= 12 - 1e-5 && traveled < 19
                        && gap > .1 && gap <= radius + .01 && safeTarget.isAlive()
                        && !airTarget.isRemoved() && airTarget.getHealth() < airTarget.getMaxHealth(),
                "VT expected off-axis airburst " + weapon(model()) + " travel=" + traveled + " gap=" + gap);
        System.out.println("C20_VT_BURST PASS " + weapon(model()) + " travel=" + traveled
                + " gap=" + gap + " radius=" + radius + " safety=12");
    }

    private static void begin() {
        var level = tester.serverLevel();
        fired = impacts = 0;
        check(launches.isEmpty() && !level.hasNeighborSignal(gun), "previous test still active");
        install(model()); // reset heat, spin and tube number for each cold start
        if (loadout() == 0) {
            geometry();
            if (model() < 5) rejectVt();
            refill(4);
            install(model());
            setAmmo(loaded());
            verifyBelt(0);
        } else refill(loadout());
        if (vtTrial) vtTargets();
        startTick = level.getGameTime();
        readyToShoot = true;
        check(level.setBlock(gun.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), 3), "redstone");
    }

    @SubscribeEvent
    public static void shot(EntityJoinLevelEvent e) {
        if (!readyToShoot || e.getLevel() != tester.serverLevel() || !(e.getEntity() instanceof AutocannonShellEntity shell)) return;
        long now = tester.serverLevel().getGameTime();
        Vec3 expectedMuzzle = muzzle(fired);
        check(((net.minecraft.world.entity.Entity)shell).position().distanceTo(expectedMuzzle) < .001, "spawn " + ((net.minecraft.world.entity.Entity)shell).position() + " vs " + expectedMuzzle);
        double velocity = speed() * (loadout() == 3 ? 1.25 : 1);
        check(Math.abs(((net.minecraft.world.entity.Entity)shell).getDeltaMovement().length() - velocity) < .001, "speed " + ((net.minecraft.world.entity.Entity)shell).getDeltaMovement());
        check(fired < target() && now - startTick == shotTick(fired),
                "cadence/spin/dry test=" + test + " shot=" + fired + " elapsed=" + (now - startTick));
        String expected = AMMO[loadout() == 0 ? mixedCode(fired) : loadout()];
        var type = switch (model()) {
            case 7 -> SHELL75.get();
            case 6 -> SHELL57.get();
            case 5 -> SHELL40.get();
            case 1, 3, 4 -> SHELL30.get();
            default -> SHELL.get();
        };
        check(((net.minecraft.world.entity.Entity)shell).getType() == type && expected.equals(shell.ammoType().name()),
                "expected " + expected + ", got " + shell.ammoType());
        check(new Vec3(((net.minecraft.world.entity.Entity)shell).xo, ((net.minecraft.world.entity.Entity)shell).yo, ((net.minecraft.world.entity.Entity)shell).zo).distanceTo(expectedMuzzle) < .001, "tracer origin");
        check(launches.put(((net.minecraft.world.entity.Entity)shell).getUUID(), ((net.minecraft.world.entity.Entity)shell).position()) == null, "duplicate projectile");
        if (fuseTrial) {
            check(!shell.fuseArmed(), "APHE armed before contact");
            fuseRound = shell;
        }
        if (vtTrial) check(!shell.detonatedByProximity() && safeTarget.isAlive() && airTarget.isAlive(),
                "VT targets must be present at launch");
        lastShot = now;
        fired++;
        System.out.println("C20_SHOT test=" + test + " #" + fired + " t=" + now + " elapsed=" + (now-startTick)
                + " " + expected + " speed=" + velocity + " muzzle=" + ((net.minecraft.world.entity.Entity)shell).position());
    }

    @SubscribeEvent
    public static void impact(EntityLeaveLevelEvent e) {
        if (!readyToShoot || e.getLevel() != tester.serverLevel() || !(e.getEntity() instanceof AutocannonShellEntity shell)) return;
        // Detonation may move the APHE entity inside the plate. The preceding armed tick records contact.
        Vec3 at = fuseTrial ? fuseContact : ((net.minecraft.world.entity.Entity)shell).position();
        check(at != null, "APHE left before contact");
        var origin = launches.remove(((net.minecraft.world.entity.Entity)shell).getUUID());
        check(origin != null, "unmatched impact");
        double distance = at.distanceTo(origin);
        if (vtTrial) checkBurst(shell, at, distance);
        else check(contactAtTarget(at) && distance <= 5, "wall " + at);
        if (fuseTrial) {
            long now = tester.serverLevel().getGameTime();
            check(shell == fuseRound && armedAt >= 0 && now == armedAt + 1, "APHE removal " + now + " armed " + armedAt);
            System.out.println("C20_DETONATED t=" + now + " position=" + ((net.minecraft.world.entity.Entity)shell).position());
        }
        impacts++;
        System.out.println("C20_STOP test=" + test + " #" + impacts + " hit=" + at + " travel=" + distance);
    }

    @SubscribeEvent
    public static void monitor(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (staged) { staged = false; begin(); return; }
        if (!readyToShoot) return;
        var level = tester.serverLevel();
        long elapsed = level.getGameTime() - startTick;
        check(elapsed < shotTick(target() - 1) + 45, "timeout test=" + test + " shots=" + fired + " impacts=" + impacts);
        boolean mixed = loadout() == 0;
        int expected = 0;
        while (expected < target() && shotTick(expected) <= elapsed) ++expected;
        check(fired == expected, "batch test=" + test + " elapsed=" + elapsed + " expected=" + expected + " fired=" + fired);
        check(feed().rounds() == loaded() - fired, "rounds " + feed().rounds());
        if (fired != target()) return;
        if (!mixed && level.hasNeighborSignal(gun)) level.removeBlock(gun.below(), false);
        if (fuseTrial && impacts == 0) {
            check(fuseRound != null && ((net.minecraft.world.entity.Entity)fuseRound).isAlive() && armedAt < 0, "APHE must leave one tick after arming");
            if (fuseRound.fuseArmed()) {
                Vec3 at = ((net.minecraft.world.entity.Entity)fuseRound).position();
                check(contactAtTarget(at) && at.distanceTo(center()) <= 5, "APHE wall " + at);
                fuseContact = at;
                armedAt = level.getGameTime();
                System.out.println("C20_ARMED t=" + armedAt + " hit=" + at);
            }
        }
        int dryTicks = model() == 7 ? 28 : model() == 6 ? 11 : 8;
        if (impacts != fired || level.getGameTime() - lastShot < (mixed ? dryTicks : 2)) return;
        if (mixed) {
            check(level.hasNeighborSignal(gun) && feed().rounds() == 0, "empty under power");
            level.removeBlock(gun.below(), false);
        }
        readyToShoot = false;
        if (vtTrial) {
            safeTarget.discard();
            airTarget.discard();
            if (test < VT_START + 3) {
                ++test;
                begin();
                return;
            }
            if (restorePeaceful) level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
            vtTrial = false;
            install(0);
            completed = true;
            return;
        }
        if (!fuseTrial) {
            System.out.println("C20_FIRE PASS " + weapon(model()) + " " + AMMO[loadout()] + " rounds=" + fired
                    + " hit=" + impacts + " left=" + feed().rounds() + " spin=" + spin() + " group=" + group()
                    + (mixed ? " interval=" + (forty() ? "7,7,6" : model() == 7 ? "27,27,26" : interval())
                            + " dryTicks=" + dryTicks : " reload=" + loaded() + " boxLeft=" + (250-loaded())));
            if (++test == WEAPONS * STANDARD) {
                fuseTrial = true;
                installPlate(true);
            }
            begin();
            return;
        }
        System.out.println("C20_FUSE PASS " + weapon(model()) + " APHE armedAt=" + armedAt + " delay=1");
        if (entityPlate == null) {
            for (int z = 6; z <= 8; z++) level.removeBlock(gun.north(z), false);
            entityPlate = net.minecraft.world.entity.EntityType.IRON_GOLEM.create(level);
            check(entityPlate != null, "entity plate");
            entityPlate.setNoAi(true);
            entityPlate.setNoGravity(true);
            entityPlate.setPos(Vec3.atCenterOf(gun).add(0,-1,-4));
            check(level.addFreshEntity(entityPlate), "spawn entity plate");
            test++;
            fuseRound = null;
            fuseContact = null;
            armedAt = -1;
            begin();
            return;
        }
        check(entityPlate.getHealth() < entityPlate.getMaxHealth(), "APHE direct damage");
        System.out.println("C20_ENTITY PASS hurt=true delay=1 " + weapon(model()));
        entityPlate.discard();
        entityPlate = null;
        fuseRound = null;
        if (test + 1 < VT_START) {
            test++;
            armedAt = -1;
            fuseContact = null;
            installPlate(false);
            begin();
            return;
        }
        fuseTrial = false;
        vtTrial = true;
        ++test;
        begin();
    }

    private static void installPlate(boolean first) {
        var level = tester.serverLevel();
        for (int z = 6; z <= 8; z++) {
            var pos = gun.north(z);
            check(level.hasChunkAt(pos) && (first && z == 6 ? level.getBlockState(pos).is(Blocks.BEDROCK) : level.isEmptyBlock(pos))
                    && level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), 3), "APHE plate " + pos);
        }
    }

    private static void start(Minecraft mc) throws IOException {
        var server = mc.getSingleplayerServer();
        String id = System.getProperty("tk017.clientId", "");
        Path dir = Path.of("/tmp/tk017_pool/clients").resolve(id);
        check(id.matches("[a-f0-9]{32}") && dir.equals(mc.gameDirectory.toPath().toRealPath())
                && dir.resolve("saves/tk017").equals(server.getWorldPath(LevelResource.ROOT).toRealPath()),
                "refusing non-pool world");
        System.out.println("C20_START client=" + id + " world=tk017");
        mc.options.guiScale().set(2);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.getTutorial().setStep(TutorialSteps.NONE);
        var player = mc.player.getUUID();
        pending = CompletableFuture.runAsync(() -> stage(server.getPlayerList().getPlayer(player)), server);
        view = 0;
    }

    private static void frame(Vec3 focus, double dx, double dy, double dz, double degrees) {
        eye = focus.add(dx, dy, dz);
        yaw = (float)Math.toDegrees(Math.atan2(dx, -dz));
        pitch = (float)Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        fov = degrees;
    }

    // Observe the actual Forge input hook even when the production picker consumes the click.
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void use(InputEvent.InteractionKeyMappingTriggered e) {
        if (active && view == SETTINGS && e.isUseItem() && e.getHand() == InteractionHand.MAIN_HAND)
            ++useEvents;
    }

    private static void sideClick(Minecraft mc) {
        var from = mc.player.getEyePosition();
        var to = from.add(mc.player.getViewVector(1).scale(4.5));
        var shape = mc.level.getBlockState(gun).getCollisionShape(mc.level, gun);
        var hit = shape.clip(from, to, gun);
        check(hit != null && hit.getDirection() == Direction.EAST
                && Math.abs(hit.getLocation().z - (gun.getZ() + .5 - 1.875)) < .03,
                "expected side of 75mm barrel outside anchor, got " + hit);
        check(mc.hitResult != null && (!(mc.hitResult instanceof BlockHitResult b) || !gun.equals(b.getBlockPos())),
                "vanilla pick must miss the anchor");
        check(!mc.player.isShiftKeyDown() && mc.options.keyUse.matchesMouse(1), "right mouse binding");
        System.out.println("C20_PICK click=" + (useEvents+1) + " rayHit=" + hit.getLocation()
                + " anchor=" + gun + " vanilla=" + mc.hitResult.getType());
        // Queue a real use binding. No hit-result replacement, fabricated packet or direct block call.
        KeyMapping.click(mc.options.keyUse.getKey());
        pickTick = ticks;
    }

    private static void pick(Minecraft mc) {
        if (ticks < 10 || mc.screen != null || !mc.level.getBlockState(gun).is(weapon(7))
                || !(mc.level.getBlockEntity(gun) instanceof AircraftCannonBlockEntity)
                || mc.player.getEyePosition().distanceTo(eye) > .05
                || Math.abs(Mth.wrapDegrees(mc.player.getYRot()-yaw)) > .25
                || Math.abs(mc.player.getXRot()-pitch) > .25) return;
        var held = mc.player.getMainHandItem();
        if (pickPhase == 0 && held.is(APHE.get())) {
            sideClick(mc);
            pickPhase = 1;
        } else if (pickPhase == 1 && useEvents == 1 && held.is(APHE.get()) && held.hasTag()
                && held.getTag().getInt("ammo") == 214) {
            pickPhase = 2;
            pending = CompletableFuture.runAsync(() -> {
                ItemStack box = tester.getMainHandItem();
                check(box.is(APHE.get()) && box.getCount() == 1 && box.hasTag() && box.getTag().getInt("ammo") == 214
                        && feed().rounds() == 36 && feed().nextAmmo() != null && "APHE".equals(feed().nextAmmo().name()),
                        "75mm side reload and supply conservation");
                verifyBelt(4);
                System.out.println("C20_PICK_RELOAD PASS 75mm APHE rounds=36 boxLeft=214");
                tester.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                tester.inventoryMenu.broadcastChanges();
            }, mc.getSingleplayerServer());
        } else if (pickPhase == 2 && ticks - pickTick >= 6 && held.isEmpty()) {
            sideClick(mc);
            pickPhase = 3;
        }
    }

    private static void prepare(Minecraft mc) {
        frames = ticks = 0;
        active = true;
        mc.options.hideGui = view < SUPPLY;
        if (view == ICONS) {
            mc.setScreen(new InventoryScreen(mc.player));
            return;
        }
        if (view == SETTINGS) {
            mc.setScreen(null);
            // Stand on the existing quartz floor, two cells north of the gun, and sight across the tube.
            frame(Vec3.atCenterOf(gun).add(0, 0, -1.875), 2.25, .12, 0, 53);
            var server = mc.getSingleplayerServer();
            pending = CompletableFuture.runAsync(() -> {
                var level = tester.serverLevel();
                install(7);
                setAmmo(0);
                tester.setDeltaMovement(Vec3.ZERO);
                tester.teleportTo(level, eye.x, eye.y - tester.getEyeHeight(), eye.z, yaw, pitch);
                tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(APHE.get()));
                tester.inventoryMenu.broadcastChanges();
                check(!tester.isShiftKeyDown() && tester.distanceToSqr(Vec3.atCenterOf(gun)) < 36, "settings reach");
            }, server);
            return;
        }
        Vec3 base = Vec3.atCenterOf(gun);
        switch (view) {
            case 0 -> frame(base.add(0, .02, .56), 5.25, .95, -.45, 25);
            case 1 -> frame(base.add(0, .02, 11 / 16d), 5.9, 1.13, -1.85, 25);
            case 2 -> frame(base.add(0, .02, .56), 4.2, 1.0, -3.3, 25);
            // A 96 px body extends from -22 px to +74 px about the anchor. Centre the camera on +26.
            case 3 -> frame(base.add(0, 0, 26 / 16d), 9.1, 1.58, -2.25, 25);
            case 4 -> frame(base.add(0, 0, 17 / 16d), 5, 3.2, -4.35, 25);
            case 5 -> frame(base.add(0, .06, 1), 7.3, 1.25, -1.3, 25);
            // Both 102 px assemblies are centred on the midpoint between the model tip and tail.
            case 6 -> frame(base.add(0, .03, 11 / 16d), 9.45, 1.8, -2.5, 25);
            case 7 -> frame(base.add(0, .02, 14 / 16d), 9.6, 1.36, -1.85, 25);
            case EMBEDDED -> frame(base.add(0, .03, -.1), 2.55, 1.03, -3.2, 28);
            case SUPPLY -> frame(base.add(0, 0, -.12), 2, .12, -2.38, 53);
        }
        var server = mc.getSingleplayerServer();
        pending = CompletableFuture.runAsync(() -> {
            var level = tester.serverLevel();
            if (view > 0 && view < WEAPONS) install(view);
            if (view == EMBEDDED) {
                install(0);
                for (int x = -3; x <= 3; x++) for (int z = 1; z <= 3; z++)
                    level.setBlock(gun.offset(x, 0, z), (x == 0 ? Blocks.IRON_BLOCK : Blocks.LIGHT_GRAY_CONCRETE)
                            .defaultBlockState(), 3);
                check(level.getBlockState(gun.south()).is(Blocks.IRON_BLOCK) && feed().rounds() == 250, "embedded");
            } else if (view == SUPPLY) {
                check(tester.setGameMode(GameType.SURVIVAL), "held supply");
                tester.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(HEI.get()));
                for (int i = 0; i < WEAPONS; i++) tester.getInventory().setItem(18 + i, new ItemStack(weapon(i)));
                for (int i = 0; i < SUPPLIES; i++) tester.getInventory().setItem(18 + WEAPONS + i, new ItemStack(supply(i + 1)));
                tester.inventoryMenu.broadcastChanges();
            }
            tester.setDeltaMovement(Vec3.ZERO);
            tester.teleportTo(level, eye.x, eye.y - tester.getEyeHeight(), eye.z, yaw, pitch);
        }, server);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.ClientTickEvent e) throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (done || e.phase != TickEvent.Phase.END || mc.level == null || mc.player == null
                || mc.getSingleplayerServer() == null || mc.getOverlay() != null || mc.isPaused()
                || (mc.screen != null && !(mc.screen instanceof InventoryScreen)
                    && !(mc.screen instanceof CannonSettingsScreen))) return;
        if (pending != null) {
            if (!pending.isDone()) return;
            pending.join();
            pending = null;
        }
        if (++ticks < 0) return;
        if (view == -1) { start(mc); return; }
        if (!completed) return;
        if (view == VIEWS.length) {
            Path dir = mc.gameDirectory.toPath();
            for (String name : VIEWS)
                if (!Files.isRegularFile(dir.resolve("screenshots/" + name + ".png"))) failed = true;
            String status = failed ? "FAIL" : "PASS";
            System.out.println("C20_DONE " + status);
            Path tmp = Files.writeString(dir.resolve("cannon20.tmp"), status);
            Files.move(tmp, dir.resolve("cannon20.done"), StandardCopyOption.ATOMIC_MOVE);
            done = true;
        } else if (!active) prepare(mc);
        else if (view == SETTINGS && pickPhase < 3) pick(mc);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void fov(ViewportEvent.ComputeFov e) {
        if (active && view < ICONS && e.usedConfiguredFov()) e.setFOV(fov);
    }

    private static void icon(GuiGraphics g, ItemStack stack, int cx, int cy, int scale) {
        int r = scale * 8;
        g.fill(cx - r - 6, cy - r - 6, cx + r + 6, cy + r + 6, 0xff575e65);
        g.pose().pushPose();
        try {
            g.pose().translate(cx - r, cy - r, 100);
            g.pose().scale(scale, scale, 1);
            g.renderItem(stack, 0, 0);
        } finally { g.pose().popPose(); }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void inventory(ScreenEvent.Render.Post e) {
        if (!active) return;
        if (view == SETTINGS && e.getScreen() instanceof CannonSettingsScreen) { rendered = true; return; }
        if (view != ICONS || !(e.getScreen() instanceof InventoryScreen)) return;
        var inv = Minecraft.getInstance().player.getInventory();
        GuiGraphics g = e.getGuiGraphics();
        int margin = (g.guiWidth() - 176) / 2;
        for (int i = 0; i < WEAPONS; i++) if (!inv.getItem(18 + i).is(weapon(i).asItem())) return;
        for (int i = 0; i < SUPPLIES; i++) if (!inv.getItem(18 + WEAPONS + i).is(supply(i + 1))) return;
        for (int side = 0; side < 2; side++) {
            int columns = side == 0 ? 2 : 1;
            int rows = side == 0 ? WEAPONS / columns : SUPPLIES;
            int scale = Math.max(1, Math.min((g.guiHeight() / rows - 16) / 16, (margin / columns - 20) / 16));
            for (int i = 0; i < rows * columns; i++) {
                int x = side == 0 ? margin * (2 * (i % 2) + 1) / 4 : g.guiWidth() - margin / 2;
                int y = g.guiHeight() * (2 * (i / columns) + 1) / (rows * 2);
                icon(g, inv.getItem(18 + (side == 0 ? 0 : WEAPONS) + i), x, y, scale);
            }
        }
        rendered = true;
    }

    private static boolean ready(Minecraft mc) {
        if (view == ICONS) return rendered;
        if (view == SETTINGS) return pickPhase == 3 && useEvents == 2 && rendered
                && mc.screen instanceof CannonSettingsScreen && mc.player.getMainHandItem().isEmpty();
        var cam = mc.gameRenderer.getMainCamera();
        if (cam.getPosition().distanceTo(eye) > .09 || Math.abs(Mth.wrapDegrees(cam.getYRot() - yaw)) > .25
                || Math.abs(cam.getXRot() - pitch) > .25) return false;
        return mc.level.getBlockState(gun).is(weapon(view < WEAPONS ? view : 0))
                && mc.level.getBlockEntity(gun) instanceof AircraftCannonBlockEntity
                && (view < WEAPONS || mc.level.getBlockState(gun.south()).is(Blocks.IRON_BLOCK))
                && (view != SUPPLY || mc.player.getMainHandItem().is(HEI.get()));
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void render(TickEvent.RenderTickEvent e) {
        if (!active || pending != null) return;
        if (e.phase == TickEvent.Phase.START) { rendered = false; return; }
        Minecraft mc = Minecraft.getInstance();
        // Smoke particles last 134 client ticks. Wait for old runs to clear before framing the first gun.
        int warmup = view == 0 ? 160 : 8;
        if (ticks < warmup || mc.getOverlay() != null) return;
        if (ready(mc)) {
            if (++frames < (view == 0 ? 14 : 5)) return;
            if (view == SETTINGS) System.out.println("C20_PICK PASS 75mm side=EAST useEvents=2 emptyHand=settings");
        } else {
            frames = 0;
            if (ticks < warmup + (view == SETTINGS ? 220 : 112)) return;
            failed = true;
            System.err.println("C20_FAIL " + VIEWS[view] + " did not settle"
                    + (view == SETTINGS ? " pickPhase=" + pickPhase + " useEvents=" + useEvents
                    + " item=" + mc.player.getMainHandItem() : ""));
        }
        String name = (frames == 0 ? "FAIL-" : "") + VIEWS[view++] + ".png";
        active = false;
        CompletableFuture<Void> saved = new CompletableFuture<>();
        pending = saved;
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> {
            System.out.println("C20_WRITE " + name + " " + message.getString());
            saved.complete(null);
        });
    }
}
