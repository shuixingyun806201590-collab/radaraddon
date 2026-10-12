package com.yourname.radaraddon.minefield;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.network.PlayMessages;

/**
 * 抛洒中的地雷。不是 AbstractArrow，避免 VS 卡 tick。
 * 落地写入幽灵雷场（只渲染、不占方块）。穿飞机、只落在地形上。
 */
@OnlyIn(value = Dist.CLIENT, _interface = ItemSupplier.class)
public class MineCanisterEntity extends Entity implements ItemSupplier {
    private static final EntityDataAccessor<Byte> KIND =
            SynchedEntityData.defineId(MineCanisterEntity.class, EntityDataSerializers.BYTE);
    private static final double GRAVITY = 0.06;
    private boolean planted;

    public MineCanisterEntity(PlayMessages.SpawnEntity packet, Level world) {
        this(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities.AIRMINECANISTER.get(), world);
    }

    public MineCanisterEntity(EntityType<? extends MineCanisterEntity> type, Level world) {
        super(type, world);
        this.noCulling = true;
    }

    public void setMineKind(GhostMineKind kind) {
        this.entityData.set(KIND, kind == null ? GhostMineKind.HE.id : kind.id);
    }

    public GhostMineKind mineKind() {
        return GhostMineKind.byId(this.entityData.get(KIND));
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(KIND, GhostMineKind.HE.id);
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    @Override
    public ItemStack getItem() {
        BlockState st = mineKind().plantState();
        if (st.isAir()) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(st.getBlock().asItem());
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        setMineKind(GhostMineKind.byId(tag.getByte("amk")));
        planted = tag.getBoolean("pl");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putByte("amk", mineKind().id);
        tag.putBoolean("pl", planted);
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 vel = getDeltaMovement();
        vel = new Vec3(vel.x * 0.98, vel.y - GRAVITY, vel.z * 0.98);
        setDeltaMovement(vel);
        if (this.level().isClientSide()) {
            move(MoverType.SELF, vel);
            if ((this.tickCount & 1) == 0) {
                this.level().addParticle(ParticleTypes.SMOKE, getX(), getY(), getZ(), 0.0, 0.02, 0.0);
            }
            if ((this.tickCount % 3) == 0) {
                this.level().addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 0.1, getZ(), 0.0, 0.04, 0.0);
            }
            return;
        }
        if (planted || !isAlive()) {
            return;
        }
        if (!(this.level() instanceof ServerLevel sl) || !VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
            discard();
            return;
        }
        double ground = GhostMineServer.terrainY(sl, getX(), getZ());
        boolean nearGround = Double.isFinite(ground) && getY() <= ground + 2.5;
        this.noPhysics = !nearGround;
        move(MoverType.SELF, vel);
        if (this.tickCount > 220) {
            tryPlant(sl);
            return;
        }
        if (nearGround || this.onGround() || this.verticalCollision) {
            tryPlant(sl);
        }
    }

    private void tryPlant(ServerLevel sl) {
        if (planted) {
            return;
        }
        BlockPos pos = GhostMineServer.findPlantPos(sl, getX(), getY(), getZ());
        if (pos == null) {
            for (int dx = -2; dx <= 2 && pos == null; dx++) {
                for (int dz = -2; dz <= 2 && pos == null; dz++) {
                    if (dx == 0 && dz == 0) {
                        continue;
                    }
                    pos = GhostMineServer.findPlantPos(sl, getX() + dx, getY(), getZ() + dz);
                }
            }
        }
        if (pos == null) {
            if (this.tickCount > 220) {
                planted = true;
                discard();
            }
            return;
        }
        BlockState want = mineKind().plantState();
        if (want.isAir()) {
            planted = true;
            discard();
            return;
        }
        planted = true;
        GhostMineServer.plantGhost(sl, pos, mineKind(), null);
        discard();
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double dist) {
        return dist < 128.0 * 128.0;
    }
}
