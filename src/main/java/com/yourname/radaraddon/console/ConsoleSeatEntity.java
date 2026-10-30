package com.yourname.radaraddon.console;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 席位乘坐实体（TK-007 §5，仿 bread {@code Seat2Entity} 的"坐上去"，但不是 Mob）：无碰撞、无重力、不存档。
 * 只在有人坐时存在（{@link ConsoleSeats#sit} 生成，人离开下一 tick 消失）；椅子方块被拆即消失。
 * 船上：实体与椅子同在船坞坐标（与 Seat2 一样由 VS 负责乘客的渲染/相机变换）。
 * 规则全部在 {@link ConsoleSeats}，这里只放 Minecraft 必需的覆写。
 */
public class ConsoleSeatEntity extends Entity {

    @Nullable private BlockPos seat;
    @Nullable private BlockPos core;
    int emptyTicks;

    public ConsoleSeatEntity(EntityType<? extends ConsoleSeatEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
        setInvulnerable(true);
    }

    void bind(BlockPos seat, BlockPos core) {
        this.seat = seat.immutable();
        this.core = core.immutable();
    }

    @Nullable
    public BlockPos seatPos() {
        return seat;
    }

    @Nullable
    public BlockPos corePos() {
        return core;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) ConsoleSeats.tickSeat(this);
    }

    @Override
    protected void defineSynchedData() {
    }

    /** 不存档：读回来的（例如玩家存档里的 RootVehicle）没有 seat，下一 tick 自行消失。 */
    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public double getPassengersRidingOffset() {
        return ConsoleSeatRules.RIDE_OFFSET;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        if (seat == null) return super.getDismountLocationForPassenger(passenger);
        return new Vec3(seat.getX() + 0.5, seat.getY() + ConsoleSeatRules.SEAT_TOP + 0.01, seat.getZ() + 0.5);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }
}
