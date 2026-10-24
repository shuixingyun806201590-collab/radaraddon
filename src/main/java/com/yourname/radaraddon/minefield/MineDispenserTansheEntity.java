package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.BombDropSafe;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.bread.BombFallAudio;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModItems;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

import java.util.UUID;

/**
 * 布雷航弹实体（凝固汽油弹外形）。接近地面后抛洒地雷。
 * 类名不含 bomb，避免远距演出当成 LARGE。
 */
@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class MineDispenserTansheEntity extends AbstractArrow implements ItemSupplier {
    private static final EntityDataAccessor<Byte> KIND =
            SynchedEntityData.defineId(MineDispenserTansheEntity.class, EntityDataSerializers.BYTE);

    private int scatterAgl = GhostMineServer.AGL_DEFAULT;
    private boolean scattered;

    public MineDispenserTansheEntity(PlayMessages.SpawnEntity packet, Level world) {
        super(MianbaosModernwarfareModEntities.AIRMINETANSHE.get(), world);
    }

    public MineDispenserTansheEntity(EntityType<? extends MineDispenserTansheEntity> type, Level world) {
        super(type, world);
    }

    public MineDispenserTansheEntity(EntityType<? extends MineDispenserTansheEntity> type, LivingEntity entity, Level world) {
        super(type, entity, world);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(KIND, GhostMineKind.GAS.id);
    }

    public void setMineKind(GhostMineKind kind) {
        this.entityData.set(KIND, kind == null ? GhostMineKind.GAS.id : kind.id);
    }

    public GhostMineKind mineKind() {
        return GhostMineKind.byId(this.entityData.get(KIND));
    }

    public void setScatterAgl(int agl) {
        this.scatterAgl = GhostMineServer.clampAgl(agl);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public ItemStack getItem() {
        return switch (mineKind()) {
            case HE -> new ItemStack(MianbaosModernwarfareModItems.AIRMINE_AT_ITEM.get());
            case FIRE -> new ItemStack(MianbaosModernwarfareModItems.AIRMINE_FIRE_ITEM.get());
            default -> new ItemStack(MianbaosModernwarfareModItems.AIRMINE_AP_ITEM.get());
        };
    }

    @Override
    protected ItemStack getPickupItem() {
        return ItemStack.EMPTY;
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putByte("amk", mineKind().id);
        tag.putInt("agl", scatterAgl);
        tag.putBoolean("scat", scattered);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setMineKind(GhostMineKind.byId(tag.getByte("amk")));
        scatterAgl = GhostMineServer.clampAgl(tag.getInt("agl"));
        scattered = tag.getBoolean("scat");
    }

    @Override
    public void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (!stuckInLaunchAirframe()) {
            tryScatter();
        }
    }

    @Override
    public void onHitBlock(BlockHitResult hit) {
        super.onHitBlock(hit);
        if (!stuckInLaunchAirframe()) {
            tryScatter();
        }
    }

    @Override
    public void tick() {
        com.yourname.radaraddon.munition.BombAero.before(this);
        super.tick();
        com.yourname.radaraddon.munition.BombAero.after(this, this.inGround);
        BombFallAudio.tick(this);
        if (this.level().isClientSide()) {
            return;
        }
        if (this.inGround) {
            if (stuckInLaunchAirframe() && BreadMissileVsSafety.skipLaunchInGround(this)) {
                return;
            }
            tryScatter();
            return;
        }
        maybeScatterByAgl();
    }

    private void maybeScatterByAgl() {
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            return;
        }
        if (BombDropSafe.blockDetonation(this)) {
            return;
        }
        if (stuckInLaunchAirframe()) {
            return;
        }
        if (this.tickCount < 12) {
            return;
        }
        double ground = GhostMineServer.terrainY(sl, this.getX(), this.getZ());
        if (!Double.isFinite(ground)) {
            return;
        }
        if (BreadMissileVsSafety.stillInsideLaunchShip(this) && this.getY() - ground > 6.0) {
            return;
        }
        if (this.getY() - ground <= scatterAgl) {
            tryScatter();
        }
    }

    /** 还嵌在发射机体素里才算卡机；飞机 AABB 罩到地面时仍要抛洒。 */
    private boolean stuckInLaunchAirframe() {
        return BreadMissileVsSafety.occupyingLaunchShip(this)
                || BreadMissileVsSafety.wantsLaunchNoclip(this);
    }

    public void forceScatter() {
        tryScatter();
    }

    private void tryScatter() {
        if (scattered || this.level().isClientSide()) {
            return;
        }
        if (BombDropSafe.blockDetonation(this)) {
            return;
        }
        if (stuckInLaunchAirframe() && this.tickCount < 80) {
            return;
        }
        if (!(this.level() instanceof ServerLevel sl)) {
            return;
        }
        scattered = true;
        UUID owner = this.getOwner() != null ? this.getOwner().getUUID() : new UUID(0L, 0L);
        GhostMineServer.scatter(sl, this.position(), mineKind(), scatterAgl, owner);
        this.discard();
    }
}
