package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.vs2.WorldShipRayClip;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.yourname.radaraddon.munitions.WeaponSolids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Offline MC 1.20.1 geometry check. The fixture supplies only loaded solid voxels, no game world. */
public final class ThinBarrierTest {
    private static int shots, misses, realDoors, checks;
    private static final double EPS = 1e-7;
    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
        ++checks;
    }

    private record Wall(BlockPos cell, VoxelShape plate, BlockPos backstop, BlockState state) implements BlockGetter {
        Wall(BlockPos cell, VoxelShape plate, BlockPos backstop) {
            this(cell, plate, backstop, Blocks.STONE.defaultBlockState());
        }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) {
            return cell.equals(pos) ? state : (pos.equals(backstop) ? Blocks.STONE : Blocks.AIR).defaultBlockState();
        }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }

        VoxelShape shape(BlockPos p) {
            BlockState st = getBlockState(p);
            if (WeaponSolids.passesThrough(st)) return Shapes.empty();
            return plate != null && cell.equals(p) ? plate : st.getCollisionShape(this, p, CollisionContext.empty());
        }

        BlockHitResult vanilla(Vec3 a, Vec3 b) {
            if (plate == null) return clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null));
            return clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, null) {
                @Override public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos p) {
                    return shape(p);
                }
                @Override public VoxelShape getFluidShape(FluidState state, BlockGetter level, BlockPos p) {
                    return Shapes.empty();
                }
            });
        }

        // WorldShipRayClip.clipBlocksDirect walks section-local endpoints but clips the original segment.
        BlockHitResult dda(Vec3 walkA, Vec3 walkB, Vec3 a, Vec3 b) {
            return BlockGetter.traverseBlocks(walkA, walkB, this, (wall, pos) -> {
                VoxelShape s = wall.shape(pos);
                return s.isEmpty() ? null : s.clip(a, b, pos);
            }, wall -> null);
        }
    }

    private static void hit(BlockHitResult h, BlockPos p, Direction face, Vec3 at) {
        check(h != null && h.getType() == HitResult.Type.BLOCK, "tunnel at " + at + " face=" + face);
        check(p.equals(h.getBlockPos()), "backstop before plate " + h.getBlockPos());
        check(h.getDirection() == face && !h.isInside(), "wrong face " + h.getDirection() + " at " + at);
        check(h.getLocation().distanceToSqr(at) < EPS*EPS, "entry " + h.getLocation() + " != " + at);
    }

    private static VoxelShape plate(Direction.Axis axis, double start, double depth) {
        double end = start + depth;
        return switch (axis) {
            case X -> Shapes.box(start, .125, .125, end, .875, .875);
            case Y -> Shapes.box(.125, start, .125, .875, end, .875);
            case Z -> Shapes.box(.125, .125, start, .875, .875, end);
        };
    }

    private static void exercise(Method yardClip, BlockPos p, Direction travel, double speed) throws Exception {
        Vec3 normal = Vec3.atLowerCornerOf(travel.getNormal());
        Vec3 tangent = travel.getAxis() == Direction.Axis.X ? new Vec3(0,0,1) : new Vec3(1,0,0);
        Vec3 cross = normal.cross(tangent);
        Vec3 center = Vec3.atCenterOf(p);
        // Native waterlogged trapdoor with the actual COLLIDER shape, including horizontal plates.
        BlockState door = Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.WATERLOGGED, true);
        if (travel.getAxis().isVertical()) {
            door = door.setValue(TrapDoorBlock.HALF, travel == Direction.UP ? Half.BOTTOM : Half.TOP);
        } else {
            door = door.setValue(TrapDoorBlock.OPEN, true).setValue(TrapDoorBlock.FACING, travel);
        }
        Wall trap = new Wall(p, null, p.relative(travel), door);
        Vec3 start = center.subtract(normal.scale(speed*.5)), end = center.add(normal.scale(speed*.5));
        Vec3 facePoint = center.subtract(normal.scale(.5));
        hit(trap.vanilla(start,end), p, travel.getOpposite(), facePoint);
        hit(trap.dda(start,end,start,end), p, travel.getOpposite(), facePoint);
        realDoors++;
        double depth = 1.0 / 16;
        for (double low : new double[]{0, 7.5/16, 15.0/16}) {
            VoxelShape shell = plate(travel.getAxis(), low, depth);
            Wall wall = new Wall(p, shell, p.relative(travel));
            double front = travel.getAxisDirection() == Direction.AxisDirection.POSITIVE ? low-.5 : .5-low-depth;
            Vec3 entry = center.add(normal.scale(front));
            for (double angle : new double[]{0, .28, -.49}) {
                Vec3 delta = normal.add(tangent.scale(angle)).add(cross.scale(-.63*angle)).normalize().scale(speed);
                for (double fraction : new double[]{.18, .51, .81}) {
                    Vec3 a = entry.subtract(delta.scale(fraction)), b = a.add(delta);
                    check(Math.abs(a.distanceTo(b)-speed) < EPS, "wrong velocity");
                    check(!p.equals(BlockPos.containing(a)) && !p.equals(BlockPos.containing(b)), "endpoints must miss");
                    Direction face = travel.getOpposite();
                    hit(wall.vanilla(a,b), p, face, entry);
                    hit(wall.dda(a,b,a,b), p, face, entry);
                    // Restrict the walk to the locally occupied part while preserving the complete shot.
                    Vec3 d = delta.normalize().scale(.20);
                    hit(wall.dda(entry.subtract(d),entry.add(d),a,b), p, face, entry);
                    Vec3[] seg = (Vec3[]) yardClip.invoke(null, a, b, new AABB(p));
                    check(seg != null && seg[0].distanceTo(seg[1]) < speed, "yard broadphase");
                    hit(wall.dda(seg[0],seg[1],seg[0],seg[1]), p, face, entry);
                    shots++;
                }
            }
            Wall noBackstop = new Wall(p, shell, null);
            Vec3 beside = entry.add(tangent.scale(.45));
            Vec3 a = beside.subtract(normal.scale(speed*.5)), b = a.add(normal.scale(speed));
            check(noBackstop.vanilla(a,b).getType() == HitResult.Type.MISS, "near miss falsely blocked");
            check(noBackstop.dda(a,b,a,b) == null, "empty part of the cell must be clear");
            misses++;
        }
    }

    // A full-speed pass, one missing column, then a thin ship voxel in a rotated storage frame.
    private static void mixedPass(Method yardClip, boolean entityFirst) {
        BlockPos cell = new BlockPos(28_672_001, 95, -28_671_999);
        Wall wall = new Wall(cell, plate(Direction.Axis.Z, .5, 1./16), null);
        Vec3 center = Vec3.atCenterOf(cell);
        var space = new CannonFlight.Space() {
            Vec3 point;
            int runs, gaps;
            public boolean loaded(int x, int z) { return x != 2; }
            public boolean far(AutocannonShot shot, Vec3 a, Vec3 b) {
                check(Math.abs(a.x-32)<EPS && Math.abs(b.x-48)<EPS,"gap boundaries " + a + " to " + b);
                gaps++;
                return false;
            }
            public boolean sweep(AutocannonShot shot, Vec3 a, Vec3 b) {
                runs++;
                Vec3 first=center.add(0,0,a.x-60), last=center.add(0,0,b.x-60);
                Vec3[] seg;
                try {
                    seg=(Vec3[])yardClip.invoke(null,first,last,new AABB(cell));
                } catch (ReflectiveOperationException e) {
                    throw new AssertionError(e);
                }
                if (seg==null) return false;
                var hull=wall.dda(seg[0],seg[1],seg[0],seg[1]);
                hit(hull,cell,Direction.NORTH,center);
                Vec3 stop=new Vec3(60+hull.getLocation().z-center.z,a.y,a.z);
                double x=entityFirst ? 52 : 64;
                Vec3 entry=CannonContact.entityEntry(new AABB(x,63,0,x+1./64,65,1),a,stop);
                check((entry!=null)==entityFirst,"entity behind armour");
                point=entry==null ? stop : entry;
                return true;
            }
        };
        var manager=new AutocannonBallisticsManager(null);
        var gun=AircraftCannonProfile.ROTARY_20;
        Vec3 v=new Vec3(gun.speed(CannonAmmo.APDS)+12.5,0,0);
        var shot=manager.launch(new Vec3(13,64,.5),v,0,null,gun,CannonAmmo.APDS,true);
        check(manager.advance(space,-64)==0 && shot.tickCount==1,"single step");
        check(space.runs==2 && space.gaps==1,"loaded runs");
        check(Math.abs(space.point.x-(entityFirst ? 52.0-.06 : 60))<EPS,"first contact " + space.point);
    }

    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        Method yardClip = WorldShipRayClip.class.getDeclaredMethod("clipSegmentToBox", Vec3.class, Vec3.class, AABB.class);
        yardClip.setAccessible(true);
        mixedPass(yardClip,true);
        mixedPass(yardClip,false);
        System.out.println("PASS 65 blocks/tick with a 16-block gap, entity before/behind rotated ship voxel");
        Set<Double> speeds = new HashSet<>();
        for (AircraftCannonProfile gun : AircraftCannonProfile.values())
            for (CannonAmmo ammo : CannonAmmo.values()) if (gun.accepts(ammo)) speeds.add(gun.speed(ammo));
        check(speeds.contains(7.2) && speeds.contains(52.5), "speed endpoints");
        speeds.add(AircraftCannonProfile.ROTARY_20.speed(CannonAmmo.APDS)+250./20);
        for (double speed : speeds) for (Direction d : Direction.values()) {
            exercise(yardClip, new BlockPos(-16, 64, 31), d, speed);
            exercise(yardClip, new BlockPos(28_672_001, 95, -28_671_999), d, speed);
        }
        System.out.printf("ThinBarrierTest PASS speeds=%d (7.2..65) directions=6 thickness=1/16 hits=%d clear=%d waterlogged_doors=%d checks=%d%n",
                speeds.size(), shots, misses, realDoors, checks);
    }
}
