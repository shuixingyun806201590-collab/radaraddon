/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Vec3i
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.foundation.executor.executables;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.executables.ShipQPNavigationSchedule;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class FaceAlignmentSchedule
extends ShipQPNavigationSchedule {
    private boolean force_connect = false;
    private final BlockPos xPos;
    private final BlockPos yPos;
    private final Direction xAlign;
    private final Direction yAlign;
    private final Direction xForward;
    private final Direction yForward;
    private final ServerLevel level;
    private Runnable onExpiredTask = () -> {};

    @Override
    public void onExpired() {
        if (!this.alignmentDone()) {
            return;
        }
        this.onExpiredTask.run();
    }

    public boolean alignmentDone() {
        Vector3d yp;
        if (this.force_connect) {
            return true;
        }
        Vector3d xp = VSMathUtils.getFaceCenterPos((Level)this.level, this.xPos, this.xAlign);
        return xp.sub((Vector3dc)(yp = VSMathUtils.getFaceCenterPos((Level)this.level, this.yPos, this.yAlign))).lengthSquared() < 4.0;
    }

    public Vector3dc getXFacePos() {
        LoadedServerShip xShip = VSGameUtilsKt.getShipObjectManagingPos((ServerLevel)this.level, (Vec3i)this.xPos);
        if (xShip == null) {
            return ValkyrienSkies.set(new Vector3d(), this.xPos.m_121945_(this.xAlign).m_252807_());
        }
        Vector3d xFace_sc = ValkyrienSkies.set(new Vector3d(), this.xPos.m_121945_(this.xAlign).m_252807_());
        Vector3d xFace_wc = xShip.getTransform().getShipToWorld().transformPosition((Vector3dc)xFace_sc, new Vector3d());
        return xFace_wc;
    }

    public Quaterniondc getXBaseQuaternion() {
        LoadedServerShip xShip = VSGameUtilsKt.getShipObjectManagingPos((ServerLevel)this.level, (Vec3i)this.xPos);
        if (xShip == null) {
            return new Quaterniond();
        }
        Quaterniondc xBaseQuaternion = xShip.getTransform().getShipToWorldRotation();
        return xBaseQuaternion;
    }

    public Quaterniondc getYTargetQuaternion() {
        Quaterniondc xBase = this.getXBaseQuaternion();
        Quaterniond alignExtra = VSMathUtils.rotationToAlign(this.xAlign, this.xForward, this.yAlign, this.yForward);
        return xBase.mul((Quaterniondc)alignExtra, new Quaterniond());
    }

    public Vector3dc getYTargetPosition() {
        LoadedServerShip yShip = VSGameUtilsKt.getShipObjectManagingPos((ServerLevel)this.level, (Vec3i)this.yPos);
        if (yShip == null) {
            return new Vector3d(0.0, 0.0, 0.0);
        }
        Vector3d dir = ValkyrienSkies.set(new Vector3d(), this.yAlign.m_122436_()).mul(0.2);
        Vector3d yFace_sc = ValkyrienSkies.set(new Vector3d(), (Vec3i)this.yPos).add((Vector3dc)dir);
        Vector3dc yCenter_sc = yShip.getInertiaData().getCenterOfMassInShip();
        Vector3d relative_r_sc = new Vector3d((Vector3dc)yFace_sc).sub(yCenter_sc, new Vector3d());
        Quaterniondc targetQuaternion = this.getYTargetQuaternion();
        Vector3d relative_r_wc = targetQuaternion.transform((Vector3dc)relative_r_sc, new Vector3d());
        Vector3dc xFace_wc = this.getXFacePos();
        Vector3d yCenter_target = new Vector3d(xFace_wc).sub((Vector3dc)relative_r_wc, new Vector3d());
        return yCenter_target;
    }

    public FaceAlignmentSchedule(BlockPos xPos, Direction xAlign, Direction xForward, BlockPos yPos, Direction yAlign, Direction yForward, ServerLevel level, boolean forced, int timeBeforeExpired, Runnable onExpiredTask) {
        super(WorldBlockPos.of((Level)level, yPos), new Quaterniond(), new Vector3d(), timeBeforeExpired);
        this.xPos = xPos;
        this.yPos = yPos;
        this.force_connect = forced;
        this.xAlign = xAlign;
        this.yAlign = yAlign;
        this.xForward = xForward;
        this.yForward = yForward;
        this.level = level;
        this.onExpiredTask = onExpiredTask;
    }

    public FaceAlignmentSchedule setTarget() {
        this.q_tar = this.getYTargetQuaternion();
        this.p_tar = this.getYTargetPosition();
        return this;
    }

    public static class builder {
        private final BlockPos xPos;
        private final BlockPos yPos;
        private final Direction xAlign;
        private final Direction yAlign;
        private Direction xForward;
        private Direction yForward;
        private final ServerLevel level;
        private int timeBeforeExpired = 10;
        private boolean force_connect = false;
        private Runnable onExpiredTask = () -> {};

        public builder(BlockPos xPos, Direction xAlign, BlockPos yPos, Direction yAlign, ServerLevel level) {
            this.xPos = xPos;
            this.yPos = yPos;
            this.xAlign = xAlign;
            this.yAlign = yAlign;
            this.level = level;
            this.xForward = MinecraftUtils.getVerticalDirectionSimple(xAlign);
            this.yForward = MinecraftUtils.getVerticalDirectionSimple(yAlign);
        }

        public builder withOnExpiredTask(Runnable task) {
            this.onExpiredTask = task;
            return this;
        }

        public builder withGivenXForward(Direction xForward) {
            this.xForward = xForward;
            return this;
        }

        public builder withGivenYForward(Direction yForward) {
            this.yForward = yForward;
            return this;
        }

        public builder withTimeBeforeExpired(int timeBeforeExpired) {
            this.timeBeforeExpired = timeBeforeExpired;
            return this;
        }

        public FaceAlignmentSchedule build() {
            return new FaceAlignmentSchedule(this.xPos, this.xAlign, this.xForward, this.yPos, this.yAlign, this.yForward, this.level, this.force_connect, this.timeBeforeExpired, this.onExpiredTask).setTarget();
        }

        public builder withForced() {
            this.force_connect = true;
            return this;
        }
    }
}

