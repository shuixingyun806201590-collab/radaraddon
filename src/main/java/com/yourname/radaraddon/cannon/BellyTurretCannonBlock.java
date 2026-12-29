package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.rcws.RcwsMountPose;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.*;

/** Fixed upper saddle and the portion of the tube outside the receiver. */
public final class BellyTurretCannonBlock extends AircraftCannonBlock {
    static final VoxelShape BASE = box(2,13,2,14,16,14);

    public BellyTurretCannonBlock(Properties props) { super(props, AircraftCannonProfile.BELLY_30); }

    @Override public Vec3 muzzleOffset(BlockState state) {
        float rest = RcwsMountPose.restYaw(state.getValue(FACING));
        return BellyTurretAim.pivot(rest).add(BellyTurretAim.direction(rest,0).scale(BellyTurretAim.MUZZLE));
    }

    static VoxelShape barrel(float heading, float pitch) {
        Vec3 a = BellyTurretAim.pivot(heading).add(.5,.5,.5);
        Vec3 bore = BellyTurretAim.direction(heading,pitch);
        VoxelShape shape = BASE;
        Vec3 prev = a.add(bore.scale(6.0/16));
        // Short overlapping segments keep the sides of a depressed or slewed barrel clear.
        for (int i=1;i<=7;i++) {
            Vec3 end = a.add(bore.scale((6.0+4*i)/16));
            double w = (i<=2 || i>=6 ? 1.65 : 1.05)/16;
            var bounds = new AABB(prev,end).inflate(w*(1-Math.abs(bore.x)),w*(1-Math.abs(bore.y)),w*(1-Math.abs(bore.z)));
            shape = Shapes.joinUnoptimized(shape,Shapes.create(bounds),BooleanOp.OR);
            prev = end;
        }
        return shape;
    }

    @Override public AABB mountBounds(BlockState state) {
        return barrel(RcwsMountPose.restYaw(state.getValue(FACING)),0).bounds().move(-.5,-.5,-.5);
    }
    @Override public AABB embeddedBounds(BlockState state) {
        return new AABB(-.40,-.42,-.40,.40,.50,.40);
    }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        VoxelShape shape = level instanceof net.minecraft.world.level.Level world && ExistingBlockEntities.get(world,pos) instanceof BellyTurretCannonBlockEntity gun
                ? gun.collision() : barrel(RcwsMountPose.restYaw(state.getValue(FACING)),0);
        Vec3 v = RackVisualShift.offset(level,pos);
        return v == Vec3.ZERO ? shape : shape.move(v.x,v.y,v.z);
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return getCollisionShape(state,level,pos,context);
    }
}
