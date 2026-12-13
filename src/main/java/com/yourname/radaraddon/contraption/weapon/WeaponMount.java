package com.yourname.radaraddon.contraption.weapon;

import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A short-lived view of exactly one admitted entity/local cell. Never store this in a static index. */
public final class WeaponMount {
    private final AbstractContraptionEntity entity;
    private final BlockPos local;
    private final BlockEntity blockEntity;

    WeaponMount(AbstractContraptionEntity entity, BlockPos local, BlockEntity blockEntity) {
        this.entity = entity; this.local = local.immutable(); this.blockEntity = blockEntity;
    }
    public AbstractContraptionEntity entity() { return entity; }
    public BlockPos local() { return local; }
    public BlockPos original() { return entity.getContraption().anchor.offset(local); }
    public Level level() { return entity.level(); }
    public BlockEntity blockEntity() { return blockEntity; }
    public BlockState state() { return entity.getContraption().getBlocks().get(local).state(); }
    public WeaponAddress address() { return new WeaponAddress(entity.getId(),entity.getUUID(),local); }
    public Object motherShip() {
        if (!VsPhysics.isLiveLevel(level()) || entity.getContraption() == null) return null;
        return ContraptionWeapons.motherShip(entity);
    }
    public long motherShipId() { Object ship=motherShip(); return ship == null ? 0L : VS2ReflectionHelper.getShipId(ship); }
    public Vec3 point(Vec3 built) {
        return localPoint(built.subtract(Vec3.atLowerCornerOf(entity.getContraption().anchor)));
    }
    public Vec3 localPoint(Vec3 point) {
        return localPoint(entity,point);
    }
    static Vec3 localPoint(AbstractContraptionEntity entity,Vec3 point) {
        Vec3 carried = entity.toGlobalVector(point,1);
        Level level=entity.level();
        Object ship=ContraptionWeapons.motherShip(entity);
        // VS can already put an entity in world coordinates; never transform those a second time.
        Object carriedShip=VS2ReflectionHelper.getShipManagingPos(level,BlockPos.containing(carried));
        if (ship != null && carriedShip!=null && VS2ReflectionHelper.getShipId(ship)==VS2ReflectionHelper.getShipId(carriedShip)) {
            Vec3 world=VsPhysics.pointToWorld(ship,carried,level.isClientSide);
            if (world != null) return world;
        }
        return carried;
    }
    public Vec3 direction(Vec3 builtDirection) {
        Vec3 center=Vec3.atCenterOf(local);
        return localPoint(center.add(builtDirection)).subtract(localPoint(center));
    }
    public Vec3 worldToBuilt(Vec3 point) {
        return worldToLocal(entity,point).add(Vec3.atLowerCornerOf(entity.getContraption().anchor));
    }
    static Vec3 worldToLocal(AbstractContraptionEntity entity,Vec3 point) {
        Level level=entity.level();
        Vec3 carried=point; Object ship=ContraptionWeapons.motherShip(entity);
        Object carriedShip=VS2ReflectionHelper.getShipManagingPos(level,BlockPos.containing(entity.getAnchorVec()));
        if (ship != null && carriedShip!=null && VS2ReflectionHelper.getShipId(ship)==VS2ReflectionHelper.getShipId(carriedShip)) {
            Vec3 inShip=VsPhysics.pointToLocal(ship,point,level.isClientSide);
            if (inShip != null) carried=inShip;
        }
        return entity.toLocalVector(carried,1);
    }
    public Vec3 directionToBuilt(Vec3 direction) {
        Vec3 center=localPoint(Vec3.atCenterOf(local));
        return worldToBuilt(center.add(direction)).subtract(worldToBuilt(center));
    }
}

