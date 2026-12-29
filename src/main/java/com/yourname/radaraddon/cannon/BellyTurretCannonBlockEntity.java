package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.aam.RackVisualShift;
import com.yourname.radaraddon.cannon.seat.TurretControl;
import com.yourname.radaraddon.cannon.seat.TurretPosePacket;
import com.yourname.radaraddon.eo.EoStations;
import com.yourname.radaraddon.eo.OpticalTargetKind;
import com.yourname.radaraddon.rcws.RcwsMountPose;
import com.yourname.radaraddon.rcws.RcwsShipFrame;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class BellyTurretCannonBlockEntity extends AircraftCannonBlockEntity {
    private BellyTurretAim pose=BellyTurretAim.PARKED;
    private float previousYaw, previousPitch;
    private long updated=Long.MIN_VALUE;
    private VoxelShape shape;
    private float shapeYaw;

    public BellyTurretCannonBlockEntity(BlockPos pos, BlockState state) { super(pos,state); }

    private float rest() { return RcwsMountPose.restYaw(getBlockState().getValue(AircraftCannonBlock.FACING)); }
    private boolean interpolating() { return level!=null && level.isClientSide && level.getGameTime()==updated; }
    public float yawDegrees(float partial) {
        return interpolating() ? Mth.lerp(partial,previousYaw,pose.yaw()) : pose.yaw();
    }
    public float pitchDegrees(float partial) {
        return interpolating() ? Mth.lerp(partial,previousPitch,pose.pitch()) : pose.pitch();
    }
    public boolean canFire() { return pose.ready(); }
    public String trackingMode() {
        return switch (pose.mode()) { case BellyTurretAim.PT -> "PT"; case BellyTurretAim.AREA -> "AREA"; default -> "MOUSE"; };
    }
    public Vec3 localBore(float partial) {
        return BellyTurretAim.direction(rest()+yawDegrees(partial),pitchDegrees(partial));
    }
    public Vec3 localRight(float partial) { return BellyTurretAim.direction(rest()+yawDegrees(partial)+90,0); }
    @Override public Vec3 localMuzzle() {
        return Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this))
                .add(BellyTurretAim.pivot(rest()+pose.yaw())).add(localBore(1).scale(BellyTurretAim.MUZZLE));
    }
    VoxelShape collision() {
        float heading=rest()+pose.yaw();
        if (shape==null || shapeYaw!=heading) {
            shape=BellyTurretCannonBlock.barrel(heading,pose.pitch());
            shapeYaw=heading;
        }
        return shape;
    }

    private BellyTurretAim solve(ServerLevel server) {
        Object ship=VsPhysics.shipAt(server,worldPosition);
        var input=ship==null ? null : TurretControl.current(server,ship);
        if (input==null) {
            var park=pose.step(0,0,BellyTurretAim.MOUSE);
            return new BellyTurretAim(park.yaw(),park.pitch(),false,BellyTurretAim.MOUSE);
        }
        var lock=EoStations.turretLock(server,input.pilot(),VsPhysics.shipId(ship));
        Vec3 muzzle=VsPhysics.pointToWorld(ship,localMuzzle(),false);
        if (muzzle==null) return new BellyTurretAim(pose.yaw(),pose.pitch(),false,BellyTurretAim.MOUSE);
        Vec3 inherited=VsPhysics.pointVelocity(ship,muzzle).scale(.05);
        int kind=lock==null ? BellyTurretAim.MOUSE :
                lock.target().kind()==OpticalTargetKind.WORLD_POINT ? BellyTurretAim.AREA : BellyTurretAim.PT;
        Vec3 world=BellyTurretAim.sight(input.view(),lock==null ? input.point() : null,
                lock==null ? null : lock.position(),lock==null ? Vec3.ZERO : lock.velocity().scale(.05),
                muzzle,inherited,profile.speed(nextAmmo()==null ? CannonAmmo.HEI : nextAmmo()));
        return pose.follow(world,new RcwsShipFrame(ship),rest(),kind);
    }

    void updateAim(ServerLevel server, boolean mounted) {
        if (!mounted && pose==BellyTurretAim.PARKED) return;
        var next=mounted ? solve(server) : BellyTurretAim.PARKED;
        int code=next.packed();
        if (code!=pose.packed()) {
            if (pose.yaw()!=next.yaw() || pose.pitch()!=next.pitch()) shape=null;
            new TurretPosePacket(server.dimension().location(),worldPosition,code).send(server);
        }
        pose=next;
    }

    public void receivePose(int packed) {
        previousYaw=pose.yaw();
        previousPitch=pose.pitch();
        pose=BellyTurretAim.unpack(packed);
        updated=level==null ? Long.MIN_VALUE : level.getGameTime();
        shape=null;
    }
    @Override public CompoundTag getUpdateTag() {
        var tag=super.getUpdateTag();
        tag.putInt("turretPose",pose.packed());
        return tag;
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("turretPose") && !(level instanceof ServerLevel)) {
            pose=BellyTurretAim.unpack(tag.getInt("turretPose"));
            updated=Long.MIN_VALUE;
            shape=null;
        }
    }
}
