/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.cimulink.game.peripheral;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.content.blocks.camera.CameraBlockEntity;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.MutablePlant;
import net.minecraft.core.BlockPos;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class CameraPlant
extends MutablePlant {
    private final BlockPos posToken;
    private final CameraBlockEntity cbe;
    private final Vector3d cachedPosition = new Vector3d();
    private final Vector3d cachedVelocity = new Vector3d();
    private boolean toggle = false;

    public CameraPlant(CameraBlockEntity cbe) {
        super(new MutablePlant.builder().in("clipNewBlock", (self, v) -> CameraPlant.schedule(CameraPlant.cast(self).token("Block"), () -> {
            if (CameraPlant.cast(self).toggle((double)v)) {
                CameraPlant.cast(self).clipNewBlock();
            }
        })).in("clipNewEntity", (self, v) -> CameraPlant.schedule(CameraPlant.cast(self).token("Entity"), () -> {
            if (CameraPlant.cast(self).toggle((double)v)) {
                CameraPlant.cast(self).clipNewEntity();
            }
        })).in("clipNewShip", (self, v) -> CameraPlant.schedule(CameraPlant.cast(self).token("Ship"), () -> {
            if (CameraPlant.cast(self).toggle((double)v)) {
                CameraPlant.cast(self).clipNewShip();
            }
        })).in("clipNewPlayer", (self, v) -> CameraPlant.schedule(CameraPlant.cast(self).token("Player"), () -> {
            if (CameraPlant.cast(self).toggle((double)v)) {
                CameraPlant.cast(self).clipNewServerPlayer();
            }
        })).in("set_pitch", (self, v) -> cbe.setPitch((double)v)).in("set_yaw", (self, v) -> cbe.setYaw((double)v)).out("latest_x", self -> CameraPlant.cast(self).cachedPosition().x()).out("latest_y", self -> CameraPlant.cast(self).cachedPosition().y()).out("latest_z", self -> CameraPlant.cast(self).cachedPosition().z()).out("latest_vx", self -> CameraPlant.cast(self).cachedVelocity().x()).out("latest_vy", self -> CameraPlant.cast(self).cachedVelocity().y()).out("latest_vz", self -> CameraPlant.cast(self).cachedVelocity().z()).out("yaw", self -> cbe.getTransformedYaw()).out("pitch", self -> cbe.getTransformedPitch()).out("abs_yaw", self -> cbe.getYaw()).out("abs_pitch", self -> cbe.getPitch()).out("abs_view_x", self -> cbe.getAbsViewForward().x()).out("abs_view_y", self -> cbe.getAbsViewForward().y()).out("abs_view_z", self -> cbe.getAbsViewForward().z()).out("used", self -> cbe.isBeingUsed() ? 1.0 : 0.0));
        this.posToken = cbe.m_58899_();
        this.cbe = cbe;
    }

    public boolean toggle(double v) {
        this.toggle = v > 0.5 && !this.toggle;
        return this.toggle;
    }

    public String token(String extra) {
        return this.posToken.m_123344_() + "-" + extra;
    }

    public void clipNewBlock() {
        CameraPlant.schedule(this.token("block"), this.cbe::clipNewBlock);
    }

    public void clipNewEntity() {
        CameraPlant.schedule(this.token("block"), this.cbe::clipNewEntityInView);
    }

    public void clipNewServerPlayer() {
        CameraPlant.schedule(this.token("block"), this.cbe::clipNewServerPlayer);
    }

    public void clipNewShip() {
        CameraPlant.schedule(this.token("block"), this.cbe::clipNewShip);
    }

    public Vector3dc cachedVelocity() {
        return this.cachedVelocity;
    }

    public Vector3dc cachedPosition() {
        return this.cachedPosition;
    }

    @Override
    protected void prePositiveEdge() {
        this.cachedPosition.set(this.cbe.latestClipPosition());
        this.cachedVelocity.set(this.cbe.latestClipVelocity());
    }

    public static CameraPlant cast(MutablePlant _super) {
        return (CameraPlant)_super;
    }

    public static void schedule(String token, Runnable task) {
        if (ControlCraftServer.onMainThread()) {
            task.run();
        } else {
            ControlCraftServer.SERVER_EXECUTOR.executeLaterIfAbsent(token, task, 1);
        }
    }
}

