/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.lua.LuaFunction
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  net.minecraft.core.Direction
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.phys.BlockHitResult
 *  net.minecraft.world.phys.EntityHitResult
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.cctweaked.peripheral;

import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.content.cctweaked.peripheral.AbstractAttachedPeripheral;
import com.verr1.controlcraft.foundation.data.ShipHitResult;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.CCUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import dan200.computercraft.api.lua.LuaFunction;
import dan200.computercraft.api.peripheral.IPeripheral;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CameraPeripheral
extends AbstractAttachedPeripheral<CameraBlockEntity> {
    public CameraPeripheral(CameraBlockEntity target) {
        super(target);
    }

    @Override
    public String getType() {
        return "camera";
    }

    @Override
    public boolean equals(@Nullable IPeripheral iPeripheral) {
        if (!(iPeripheral instanceof CameraPeripheral)) {
            return false;
        }
        CameraPeripheral p = (CameraPeripheral)iPeripheral;
        return ((CameraBlockEntity)this.getTarget()).m_58899_() == ((CameraBlockEntity)p.getTarget()).m_58899_();
    }

    @LuaFunction
    public final Map<String, Double> getAbsViewTransform() {
        return CCUtils.dumpVec4((Quaterniondc)((CameraBlockEntity)this.getTarget()).getAbsViewTransform());
    }

    @LuaFunction
    public final boolean isBeingUsed() {
        return ((CameraBlockEntity)this.getTarget()).isLinkedCamera();
    }

    @LuaFunction
    public final String getDirection() {
        return ((CameraBlockEntity)this.getTarget()).getDirection().m_122433_();
    }

    @LuaFunction
    public final Map<String, Double> getCameraPosition() {
        return CCUtils.dumpVec3((Vector3dc)((CameraBlockEntity)this.getTarget()).getCameraPosition());
    }

    @LuaFunction
    public final Map<String, Double> getAbsViewForward() {
        return CCUtils.dumpVec3((Vector3dc)((CameraBlockEntity)this.getTarget()).getAbsViewForward());
    }

    @LuaFunction
    public final Map<String, Double> getLocViewTransform() {
        return CCUtils.dumpVec4((Quaterniondc)((CameraBlockEntity)this.getTarget()).getLocViewTransform());
    }

    @LuaFunction
    public final Map<String, Double> getLocViewForward() {
        return CCUtils.dumpVec3((Vector3dc)((CameraBlockEntity)this.getTarget()).getLocViewForward());
    }

    @LuaFunction
    public final void outlineToUser(double x, double y, double z, String direction, int color, String slot) {
        ((CameraBlockEntity)this.getTarget()).outlineExtraToUser(new Vec3(x, y, z), Direction.valueOf((String)direction), slot, color);
    }

    @LuaFunction
    public final void forcePitchYaw(double pitch, double yaw) {
        ((CameraBlockEntity)this.getTarget()).setPitchYawForceServer(pitch, yaw);
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clip() {
        BlockHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipBlock(true);
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clipEntity() {
        EntityHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipEntity(Entity::m_6084_);
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clipBlock() {
        BlockHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipBlock(true);
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult, ((CameraBlockEntity)this.getTarget()).m_58904_());
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clipAllEntity() {
        EntityHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipEntity(e -> true);
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clipShip() {
        ShipHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipShip();
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> clipPlayer() {
        EntityHitResult hitResult = ((CameraBlockEntity)this.getTarget()).clipServerPlayer();
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction(mainThread=true)
    public final double getClipDistance() {
        return ((CameraBlockEntity)this.getTarget()).getClipDistance();
    }

    @LuaFunction
    public final void setPitch(double degree) {
        ((CameraBlockEntity)this.getTarget()).setPitch(degree);
    }

    @LuaFunction
    public final void reset() {
        ((CameraBlockEntity)this.getTarget()).resetView();
    }

    @LuaFunction
    public final void setClipRange(double range) {
        ((CameraBlockEntity)this.getTarget()).setClipRange(range);
    }

    @LuaFunction
    public final void setConeAngle(double angle) {
        ((CameraBlockEntity)this.getTarget()).setConeAngle(angle);
    }

    @LuaFunction
    public final void setYaw(double degree) {
        ((CameraBlockEntity)this.getTarget()).setYaw(degree);
    }

    @LuaFunction
    public final double getPitch() {
        return ((CameraBlockEntity)this.getTarget()).getPitch();
    }

    @LuaFunction
    public final double getYaw() {
        return ((CameraBlockEntity)this.getTarget()).getYaw();
    }

    @LuaFunction
    public final double getTransformedPitch() {
        return ((CameraBlockEntity)this.getTarget()).getTransformedPitch();
    }

    @LuaFunction
    public final double getTransformedYaw() {
        return ((CameraBlockEntity)this.getTarget()).getTransformedYaw();
    }

    @LuaFunction
    public final Map<String, Object> latestShip() {
        ShipHitResult hitResult = ((CameraBlockEntity)this.getTarget()).latestShipHitResult;
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction
    public final Map<String, Object> latestPlayer() {
        EntityHitResult hitResult = ((CameraBlockEntity)this.getTarget()).latestServerPlayerHitResult;
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction
    public final Map<String, Object> latestEntity() {
        EntityHitResult hitResult = ((CameraBlockEntity)this.getTarget()).latestEntityHitResult;
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction
    public final Map<String, Object> latestBlock() {
        BlockHitResult hitResult = ((CameraBlockEntity)this.getTarget()).latestBlockHitResult;
        if (hitResult == null) {
            return null;
        }
        return CCUtils.parse(hitResult);
    }

    @LuaFunction
    public final void clipNewShip() {
        ((CameraBlockEntity)this.getTarget()).clipNewShip();
    }

    @LuaFunction
    public final void clipNewServerPlayer() {
        ((CameraBlockEntity)this.getTarget()).clipNewServerPlayer();
    }

    @LuaFunction
    public final void clipNewEntity() {
        ((CameraBlockEntity)this.getTarget()).clipNewEntity();
    }

    @LuaFunction
    public final void clipNewEntityInView() {
        ((CameraBlockEntity)this.getTarget()).clipNewEntityInView();
    }

    @LuaFunction(mainThread=true)
    public final void clipNewBlock() {
        ((CameraBlockEntity)this.getTarget()).clipNewBlock();
    }

    @LuaFunction(mainThread=true)
    public final Map<String, Object> raycast(double x_0, double y_0, double z_0, double x_1, double y_1, double z_1) {
        BlockHitResult p = ((CameraBlockEntity)this.getTarget()).clipBlock(new Vector3d(x_0, y_0, z_0), new Vector3d(x_1, y_1, z_1));
        if (p == null) {
            return null;
        }
        return CCUtils.parse(p);
    }

    @LuaFunction(mainThread=true)
    public final List<Map<String, Object>> getEntities(double radius) {
        Level level = ((CameraBlockEntity)this.getTarget()).m_58904_();
        if (level == null) {
            return List.of();
        }
        return MinecraftUtils.getLivingEntities(ValkyrienSkies.toMinecraft((Vector3dc)((CameraBlockEntity)this.getTarget()).getCameraPosition()), radius, level).stream().map(CCUtils::parse).toList();
    }

    @LuaFunction(mainThread=true)
    public final List<Map<String, Object>> getMobs(double radius) {
        Level level = ((CameraBlockEntity)this.getTarget()).m_58904_();
        if (level == null) {
            return List.of();
        }
        return MinecraftUtils.getMobs(ValkyrienSkies.toMinecraft((Vector3dc)((CameraBlockEntity)this.getTarget()).getCameraPosition()), radius, level).stream().map(CCUtils::parse).toList();
    }
}

