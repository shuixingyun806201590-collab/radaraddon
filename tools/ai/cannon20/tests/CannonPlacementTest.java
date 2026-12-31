package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.IWrenchTunableMount;
import com.yourname.radaraddon.aam.MountShiftMath;
import com.yourname.radaraddon.aam.RackVisualShift;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/** Real MC placement and collision math with a single empty cell, no client or server startup. */
public final class CannonPlacementTest {
    private static final BlockPos POS = new BlockPos(2, 64, -5);
    private static final Vec3 CENTER = new Vec3(.5, .5, .5);
    private static int checks;

    // BlockPlaceContext requires a Level to check if the target is replaceable.
    // Allocate only a test double, so no server, chunk manager or save folder is constructed.
    private static final class Cell extends ServerLevel {
        private Cell() { super(null,null,null,null,Level.OVERWORLD,null,null,false,0L,List.of(),false,null); }
        @Override public BlockState getBlockState(BlockPos pos) { return Blocks.AIR.defaultBlockState(); }

        static Cell empty() throws ReflectiveOperationException {
            var unsafe = Class.forName("sun.misc.Unsafe");
            var field = unsafe.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            return (Cell) unsafe.getMethod("allocateInstance", Class.class).invoke(field.get(null), Cell.class);
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 1.0e-7; }

    private static void placement(AircraftCannonBlock gun, Cell level, Direction player, Direction clicked) {
        var ctx = new DirectionalPlaceContext(level, POS, player, ItemStack.EMPTY, clicked);
        var state = gun.getStateForPlacement(ctx);
        String at = gun.profile + " player=" + player + " clicked=" + clicked;
        Direction front = player.getOpposite();
        check(state != null && state.getValue(AircraftCannonBlock.FACING) == front, "facing " + at);
        Vec3 forward = Vec3.atLowerCornerOf(front.getNormal());
        Vec3 right = Vec3.atLowerCornerOf(front.getClockWise().getNormal());
        check(IWrenchTunableMount.facing(state) == front &&
              IWrenchTunableMount.right(front) == front.getClockWise(), "wrench basis " + at);
        check(gun.syncCollision() && gun.syncMuzzle(), "wrench flags " + at);
        double half = gun.profile.halfLength / 16.0;
        Vec3 muzzle = gun.muzzleOffset(state);
        boolean turret=gun.profile==AircraftCannonProfile.BELLY_30;
        check(muzzle.distanceToSqr(forward.scale(half).add(0,turret?-2.8/16:0,0)) < 1.e-12, "muzzle " + at);
        var axis = front.getAxis();
        AABB barrel = gun.mountBounds(state);
        if (turret) {
            check(near(front.getAxisDirection()==Direction.AxisDirection.POSITIVE ? barrel.max(axis) : -barrel.min(axis),half),
                    "turret muzzle bounds "+at);
            check(near(barrel.maxY,.5),"upper flange "+at);
        } else {
        check(near(barrel.min(axis), -half) && near(barrel.max(axis), half), "axial bounds " + at);
        check(gun.embeddedBounds(state).getCenter().dot(forward) < -half, "rear housing " + at);
        }
        int overflow = MountShiftMath.pack(145, -145, 145);
        int diagonal = RackVisualShift.clamp(state, gun, overflow);
        check(diagonal != overflow && diagonal == RackVisualShift.pack(72, -72, 72),
                "reject excess half pixel " + at);
        // Use a registered holder for ForgeData without starting the mod registration lifecycle.
        var holder = new net.minecraft.world.level.block.entity.BarrelBlockEntity(BlockPos.ZERO, state);
        RackVisualShift.writeForge(holder, overflow);
        check(RackVisualShift.readForge(holder) == diagonal, "limit stored offset " + at);
        for (var d : Direction.Axis.values()) {
            check(gun.range(state, d) == 72 && Math.abs(MountShiftMath.half(diagonal, d.ordinal())) == 144,
                    "wrench range on " + d + " " + at);
        }
        Vec3 up = right.cross(forward);
        for (int travel : new int[]{0, 31, -31, 143, -143, 144, -144}) {
            Vec3 halfPixels = forward.scale(travel).add(right.scale(travel)).add(up.scale(-travel));
            int requested = MountShiftMath.pack((int)halfPixels.x, (int)halfPixels.y, (int)halfPixels.z);
            int packed = RackVisualShift.clamp(state, gun, requested);
            check(packed == requested, "valid diagonal shift " + at);
            RackVisualShift.writeForge(holder, packed);
            check(RackVisualShift.readForge(holder) == packed, "ForgeData round trip " + at);
            RackVisualShift.remember(POS, packed);
            Vec3 shift = halfPixels.scale(1.0 / 32);
            check(RackVisualShift.offset(EmptyBlockGetter.INSTANCE, POS).distanceToSqr(shift) < 1.e-12,
                    "shift direction " + at);
            var shape = gun.getCollisionShape(state, EmptyBlockGetter.INSTANCE, POS, CollisionContext.empty());
            AABB expected = barrel.move(CENTER).move(shift);
            for (var d : Direction.Axis.values()) {
                check(near(shape.min(d), expected.min(d)) && near(shape.max(d), expected.max(d)),
                        "barrel collision along " + d + " " + at);
            }
            double[] bores = gun.profile == AircraftCannonProfile.TWIN ? new double[]{-1.7, 1.7} : new double[]{0};
            for (double offset : bores) {
                Vec3 tip = CENTER.add(shift).add(muzzle).add(right.scale(offset / 16));
                var hit = shape.clip(tip.add(forward.scale(.25)), tip.subtract(forward.scale(.25)), BlockPos.ZERO);
                check(hit != null && hit.getDirection() == front && hit.getLocation().distanceToSqr(tip) < 1.e-12,
                        "front hit at shifted muzzle " + at);
            }
        }
        RackVisualShift.remember(POS, 0);
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // This standalone test JVM has no Forge registration phase. Open its block
        // registry for the intrusive holders created by the real Block constructor.
        ((MappedRegistry<?>) BuiltInRegistries.BLOCK).unfreeze();
        Cell level = Cell.empty();
        int cases = 0;
        for (var profile : AircraftCannonProfile.values()) {
            var props=BlockBehaviour.Properties.of().dynamicShape().noOcclusion();
            var gun=profile==AircraftCannonProfile.BELLY_30 ? new BellyTurretCannonBlock(props) : new AircraftCannonBlock(props,profile);
            for (Direction player : Direction.Plane.HORIZONTAL) {
                for (Direction clicked : Direction.values()) {
                    placement(gun, level, player, clicked);
                    cases++;
                }
            }
        }
        check(cases == 10 * 4 * 6, "missing profiles or directions");
        System.out.printf("CannonPlacementTest PASS guns=10 headings=4 clicked_faces=6 placements=%d checks=%d%n",
                cases, checks);
    }
}
