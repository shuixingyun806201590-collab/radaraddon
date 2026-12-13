package com.yourname.radaraddon.bread.entity;

import com.yourname.radaraddon.bread.block.BreadHmgAccess;
import com.yourname.radaraddon.bread.block.BreadHmgAim;
import com.yourname.radaraddon.bread.block.BreadHmgBlock;
import com.yourname.radaraddon.bread.block.BreadHmgGun;
import com.yourname.radaraddon.bread.block.BreadHmgRules;
import com.yourname.radaraddon.contraption.weapon.ContraptionWeapons;
import com.yourname.radaraddon.contraption.weapon.WeaponAddress;
import com.yourname.radaraddon.contraption.weapon.WeaponMount;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.entity.IEntityAdditionalSpawnData;
import net.minecraftforge.network.NetworkHooks;

/** Nonpersistent operator seat. A moving gun keeps its entity UUID and local cell, never a nearest-gun lookup. */
public class BreadHmgSeatEntity extends Entity implements IEntityAdditionalSpawnData {
    private BlockPos gun=BlockPos.ZERO;
    private WeaponAddress mounted;
    public BreadHmgSeatEntity(EntityType<? extends BreadHmgSeatEntity> type,Level level) {
        super(type,level);noPhysics=true;setNoGravity(true);
    }
    public void setGun(BlockPos pos) {setGun(pos,null);}
    public void setGun(BlockPos pos,WeaponMount mount) {gun=pos.immutable();mounted=mount==null?null:mount.address();}
    public BlockPos gun() {return gun;}
    public WeaponAddress mountAddress() {return mounted;}
    public BlockEntity weapon() {
        if(mounted==null) return com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level(),gun);
        var mount=ContraptionWeapons.resolve(level(),mounted);return mount==null?null:mount.blockEntity();
    }
    @Override public void writeSpawnData(FriendlyByteBuf buf) {buf.writeBlockPos(gun);buf.writeBoolean(mounted!=null);if(mounted!=null)mounted.write(buf);}
    @Override public void readSpawnData(FriendlyByteBuf buf) {gun=buf.readBlockPos();mounted=buf.readBoolean()?WeaponAddress.read(buf):null;}
    @Override public void tick() {
        super.tick();
        BlockEntity block=weapon();
        boolean present=block instanceof BreadHmgGun&&!block.isRemoved()&&block.getBlockState().getBlock() instanceof BreadHmgBlock;
        if(!level().isClientSide&&(getPassengers().isEmpty()||!present)) {
            if(block instanceof BreadHmgGun g) {
                var operator=g.operator()==null?null:level().getPlayerByUUID(g.operator());
                boolean claimed=present&&operator!=null&&operator.getVehicle() instanceof BreadHmgSeatEntity seat
                        &&!seat.isRemoved()&&seat.weapon()==block;
                // A replacement seat may already own this gun before its empty predecessor ticks.
                if(!claimed) {g.setOperator(null);g.setTriggerUntil(Long.MIN_VALUE);}
            }
            discard();return;
        }
        if(!present)return;
        Vec3 at=BreadHmgAccess.with(block,()->{
            var facing=block.getBlockState().getValue(BreadHmgBlock.FACING);
            Vec3 built=new Vec3(gun.getX()+.5-facing.getStepX()*.9,gun.getY()+BreadHmgRules.seatHeight(BreadHmgAim.kind(level(),gun)),gun.getZ()+.5-facing.getStepZ()*.9);
            return BreadHmgAim.toWorld(level(),gun,built);
        });
        if(at==null||!Double.isFinite(at.x)||!Double.isFinite(at.y)||!Double.isFinite(at.z))return;
        setPos(at.x,at.y,at.z);setDeltaMovement(Vec3.ZERO);
    }
    @Override public boolean shouldBeSaved(){return false;}
    @Override protected void defineSynchedData(){}
    @Override protected void readAdditionalSaveData(CompoundTag tag){if(tag.contains("Gun"))gun=BlockPos.of(tag.getLong("Gun"));}
    @Override protected void addAdditionalSaveData(CompoundTag tag){tag.putLong("Gun",gun.asLong());}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket(){return NetworkHooks.getEntitySpawningPacket(this);}
    @Override public void move(MoverType type,Vec3 motion){}
    @Override public boolean isPickable(){return false;}
}
