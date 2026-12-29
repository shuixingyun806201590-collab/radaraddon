package com.yourname.radaraddon.tank;

import com.yourname.radaraddon.crew.CrewApproach;
import com.yourname.radaraddon.crew.CrewRules;
import com.yourname.radaraddon.crew.CrewSeats;
import com.yourname.radaraddon.turret.TurretFrames;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;

import java.util.Optional;

/** Independent, transient mount. Only the original block cell is synced, even on a rotating turret. */
public final class TankSeatEntity extends Entity {
    private static final EntityDataAccessor<Optional<BlockPos>> ANCHOR=SynchedEntityData.defineId(
            TankSeatEntity.class,EntityDataSerializers.OPTIONAL_BLOCK_POS);
    Vec3 lastWorld;

    public TankSeatEntity(EntityType<? extends TankSeatEntity> type,Level level) {
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
        setInvulnerable(true);
    }
    @Override protected void defineSynchedData() { entityData.define(ANCHOR,Optional.empty()); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override protected boolean canAddPassenger(Entity passenger) {
        return passenger instanceof net.minecraft.world.entity.player.Player && getPassengers().isEmpty();
    }
    @Override public boolean canBeRiddenUnderFluidType(FluidType type,Entity rider) { return true; }
    @Override public double getPassengersRidingOffset() { return .15; }
    @Override public boolean isPickable() { return false; }

    void bind(BlockPos anchor,Vec3 world) {
        entityData.set(ANCHOR,Optional.of(anchor.immutable()));
        lastWorld=world;
        follow();
    }
    public BlockPos seatCell() { return entityData.get(ANCHOR).orElse(null); }
    public Direction seatFacing() {
        var seat=ExistingBlockEntities.get(level(),seatCell());
        return seat instanceof TankSeatBlockEntity ? seat.getBlockState().getValue(TankStationBlock.FACING) : Direction.NORTH;
    }
    private void follow() {
        var pos=seatCell();
        if(pos==null || !VsPhysics.isLiveLevel(level())) return;
        var to=TurretFrames.point(level(),pos,Vec3.atCenterOf(pos).add(0,-.15,0),1);
        if (position().distanceToSqr(to)>1e-8) setPos(to.x,to.y,to.z);
    }
    @Override public void tick() {
        super.tick();
        follow();
        if(!level().isClientSide && tickCount>2 && !isVehicle()) discard();
    }
    @Override protected void removePassenger(Entity rider) {
        super.removePassenger(rider);
        if(rider instanceof ServerPlayer sp) TankSeatSessions.left(sp,this);
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if(!(level() instanceof ServerLevel sl) || lastWorld==null) return super.getDismountLocationForPassenger(passenger);
        Object ship=TankFeed.carrier(sl,seatCell());
        AABB bounds=ship==null?null:VsPhysics.worldBounds(ship);
        if(bounds!=null) {
            double[] lo={bounds.minX,bounds.minY,bounds.minZ},hi={bounds.maxX,bounds.maxY,bounds.maxZ};
            double[] point=CrewApproach.approach(lo,hi,new double[]{lastWorld.x,lastWorld.y,lastWorld.z});
            if(point!=null) {
                Vec3 floor=CrewSeats.stand(sl,point[0],bounds.minY,point[1]);
                if(floor!=null && CrewRules.outsideHull(lo,hi,floor.x,floor.y,floor.z,passenger.getBbWidth()*.5)) return floor;
            }
        }
        return lastWorld.add(0,.6,0);
    }
}
