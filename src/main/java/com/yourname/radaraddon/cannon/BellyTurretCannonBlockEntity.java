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
    private int dispersion;
    private int sentPose=pose.packed(), sentSpray;

    public BellyTurretCannonBlockEntity(BlockPos pos, BlockState state) { super(pos,state); }

    private float rest() { return RcwsMountPose.restYaw(getBlockState().getValue(AircraftCannonBlock.FACING)); }
    private boolean interpolating() { return level!=null && level.isClientSide && level.getGameTime()==updated; }
    // Use the launcher's transmitted angles for the muzzle and effect axes, preserving the continuous servo state.
    private BellyTurretAim firingPose() {
        return level instanceof ServerLevel ? BellyTurretAim.unpack(pose.packed()) : pose;
    }
    public float yawDegrees(float partial) {
        return interpolating() ? Mth.lerp(partial,previousYaw,pose.yaw()) : firingPose().yaw();
    }
    public float pitchDegrees(float partial) {
        return interpolating() ? Mth.lerp(partial,previousPitch,pose.pitch()) : firingPose().pitch();
    }
    public boolean canFire() { return pose.ready(); }
    public String trackingMode() {
        return switch (pose.mode()) { case BellyTurretAim.PT -> "PT"; case BellyTurretAim.AREA -> "AREA"; default -> "MOUSE"; };
    }
    public Vec3 localBore(float partial) {
        return BellyTurretAim.direction(rest()+yawDegrees(partial),pitchDegrees(partial));
    }
    public Vec3 localRight(float partial) { return BellyTurretAim.direction(rest()+yawDegrees(partial)+90,0); }
    @Override public Vec3 localMuzzle() { return localMuzzle(1); }
    private Vec3 mountCenter() { return Vec3.atCenterOf(worldPosition).add(RackVisualShift.offset(this)); }
    private Vec3 localMuzzle(float partial) {
        return BellyTurretAim.muzzle(mountCenter(),rest()+yawDegrees(partial),pitchDegrees(partial));
    }
    public TurretLaunch launch(Object ship,float partial) {
        var ammo=nextAmmo();
        if (ammo==null) return null;
        if (partial==1) return TurretLaunch.fromPose(ship,mountCenter(),rest(),pose,level.isClientSide,ammo,dispersion);
        return TurretLaunch.from(ship,localMuzzle(partial),localBore(partial),level.isClientSide,ammo,dispersion);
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
        int kind=lock==null ? BellyTurretAim.MOUSE :
                lock.target().kind()==OpticalTargetKind.WORLD_POINT ? BellyTurretAim.AREA : BellyTurretAim.PT;
        Vec3 range=lock==null ? input.point() : null;
        var frame=new RcwsShipFrame(ship);
        float restYaw=rest();
        if (range==null && lock==null) return pose.follow(input.view(),frame,restYaw,kind);
        Vec3 center=mountCenter(), target=lock==null ? null : lock.position();
        Vec3 velocity=lock==null ? Vec3.ZERO : lock.velocity().scale(.05);
        double speed=profile.speed(nextAmmo()==null ? CannonAmmo.HEI : nextAmmo());
        return pose.converge(frame,restYaw,kind,candidate -> {
            Vec3 local=BellyTurretAim.muzzle(center,restYaw+candidate.yaw(),candidate.pitch());
            Vec3 muzzle=VsPhysics.pointToWorld(ship,local,false);
            if (muzzle==null) return null;
            Vec3 inherited=VsPhysics.pointVelocity(ship,muzzle).scale(.05);
            return BellyTurretAim.sight(input.view(),range,target,velocity,muzzle,inherited,speed);
        });
    }

    void updateAim(ServerLevel server, boolean mounted) {
        if (!mounted && pose==BellyTurretAim.PARKED) return;
        var next=mounted ? solve(server) : BellyTurretAim.PARKED;
        if (pose.yaw()!=next.yaw() || pose.pitch()!=next.pitch()) shape=null;
        pose=next;
    }

    // The first settled tap follows the bore. Roll sustained dispersion once, ahead
    // of the next round, so the sight never invents an independent random offset.
    void syncShot(ServerLevel server,int burst,boolean fired) {
        if (burst==0) dispersion=0;
        else if (fired) dispersion=TurretLaunch.dispersion(server.random,burst);
        int code=pose.packed();
        if (code==sentPose && dispersion==sentSpray) return;
        new TurretPosePacket(server.dimension().location(),worldPosition,code,dispersion).send(server);
        sentPose=code;
        sentSpray=dispersion;
    }

    public void receivePose(int packed,int spray) {
        dispersion=spray;
        previousYaw=pose.yaw();
        previousPitch=pose.pitch();
        pose=BellyTurretAim.unpack(packed);
        updated=level==null ? Long.MIN_VALUE : level.getGameTime();
        shape=null;
    }
    @Override public CompoundTag getUpdateTag() {
        var tag=super.getUpdateTag();
        tag.putInt("turretPose",pose.packed());
        tag.putInt("turretSpray",dispersion);
        return tag;
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        if (tag.contains("turretPose") && !(level instanceof ServerLevel)) {
            pose=BellyTurretAim.unpack(tag.getInt("turretPose"));
            dispersion=tag.getInt("turretSpray");
            updated=Long.MIN_VALUE;
            shape=null;
        }
    }
}
