/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Position
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.joml.Matrix3d
 *  org.joml.Matrix3dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint
 *  org.valkyrienskies.core.impl.game.ships.ShipDataCommon
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 */
package com.verr1.controlcraft.content.blocks.motor;

import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.ShipConnectorBlockEntity;
import com.verr1.controlcraft.content.compact.vmod.VSchematicCompactCenter;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.constraint.ConnectContext;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.vsapi.ShipAssembler;
import com.verr1.controlcraft.foundation.vsapi.VSJointPose;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Position;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix3d;
import org.joml.Matrix3dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;
import org.valkyrienskies.core.impl.game.ships.ShipDataCommon;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

public abstract class AbstractMotor
extends ShipConnectorBlockEntity
implements IBruteConnectable {
    public static final NetworkKey ANIMATED_ANGLE = NetworkKey.create("animated_angle");
    protected float clientAngle = 0.0f;
    protected final LerpedFloat clientLerpedAngle = LerpedFloat.angular();
    public ConnectContext context = ConnectContext.EMPTY;
    protected Vector3d selfOffset = new Vector3d();
    protected Vector3d compOffset = new Vector3d();
    private final SynchronizedField<Double> cachedAngle = new SynchronizedField<Double>(0.0);
    private final SynchronizedField<Double> cachedVelocity = new SynchronizedField<Double>(0.0);
    private double latestAngle = 0.0;

    public AbstractMotor(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(ANIMATED_ANGLE).withBasic(SerializePort.of(this::getServoAngle, this::setClientAngle, SerializeUtils.DOUBLE)).dispatchToSync().runtimeOnly().register();
        this.buildRegistry(SharedKeys.SELF_OFFSET).withBasic(SerializePort.of(() -> new Vector3d(this.getSelfOffset()), this::setSelfOffset, SerializeUtils.VECTOR3D)).withClient(ClientBuffer.VECTOR3D.get()).dispatchToSync().register();
        this.buildRegistry(SharedKeys.COMP_OFFSET).withBasic(SerializePort.of(() -> new Vector3d((Vector3dc)this.getCompOffset()), this::setCompOffset, SerializeUtils.VECTOR3D)).withClient(ClientBuffer.VECTOR3D.get()).register();
        this.buildRegistry(SharedKeys.CONNECT_CONTEXT).withBasic(SerializePort.of(() -> this.context, ctx -> {
            this.context = ctx;
        }, SerializeUtils.CONNECT_CONTEXT)).register();
        this.panel().registerUnit(SharedKeys.ASSEMBLE, this::assemble);
        this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::destroyConstraints);
        this.registerConstraintKey("revolute");
        this.registerConstraintKey("attach_1");
        this.registerConstraintKey("attach_2");
    }

    public void validateJoint() {
        if (this.getConstraint("attach_1") == null || this.getConstraint("attach_2") == null || this.getConstraint("revolute") == null) {
            this.destroyConstraints();
        }
    }

    public float getAnimatedAngle(float partialTicks) {
        return this.clientLerpedAngle.getValue(partialTicks);
    }

    public void setClientAngle(double clientAngle) {
        this.clientAngle = (float)clientAngle;
    }

    @Override
    public Direction getAlign() {
        return MinecraftUtils.getVerticalDirectionSimple(this.getForward());
    }

    @Override
    public Direction getForward() {
        return this.getServoDirection();
    }

    public abstract Direction getServoDirection();

    public Vector3d getServoDirectionJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getServoDirection().m_122436_());
    }

    public abstract BlockPos getAssembleBlockPos();

    public abstract Vector3d getRotationCenterPosJOML();

    public double getServoAngle() {
        if (this.noCompanionShip()) {
            return 0.0;
        }
        Matrix3d own = this.readSelf().rotationMatrix().transpose(new Matrix3d());
        Matrix3d cmp = this.readComp().rotationMatrix().transpose(new Matrix3d());
        return VSMathUtils.get_yc2xc((Matrix3dc)own, (Matrix3dc)cmp, this.getServoDirection(), this.getCompanionShipAlign());
    }

    public double getServoAngularVelocity() {
        if (this.noCompanionShip()) {
            return 0.0;
        }
        ShipPhysics own = this.readSelf();
        ShipPhysics cmp = this.readComp();
        Matrix3d m_own = own.rotationMatrix().transpose(new Matrix3d());
        Vector3dc w_own = own.omega();
        Vector3dc w_cmp = cmp.omega();
        return VSMathUtils.get_dyc2xc((Matrix3dc)m_own, w_own, w_cmp, this.getServoDirection(), this.getCompanionShipAlign());
    }

    public double getCachedServoAngle() {
        return this.cachedAngle.read();
    }

    public double getCachedServoAngularVelocity() {
        return this.cachedVelocity.read();
    }

    public void setCachedServoAngle(double value) {
        this.cachedAngle.write(value);
    }

    public void setCachedServoAngularVelocity(double value) {
        this.cachedVelocity.write(value);
    }

    public void decideAnimationUpdate() {
        if (Math.abs(MathUtils.radianReset(this.latestAngle - this.cachedAngle.read())) < 0.001) {
            return;
        }
        this.latestAngle = this.cachedAngle.read();
        this.queueUpdate(ANIMATED_ANGLE);
    }

    public Vector3d getCompOffset() {
        return this.compOffset;
    }

    public void setCompOffset(Vector3dc compOffset) {
        this.compOffset = new Vector3d(compOffset);
    }

    public void assemble() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        ServerLevel serverLevel = (ServerLevel)this.f_58857_;
        List<BlockPos> collected = List.of(this.getAssembleBlockPos());
        ServerShip comp = ShipAssembler.INSTANCE.assembleToShip(serverLevel, collected.get(0), true, 1.0, true);
        if (comp == null) {
            return;
        }
        Vector3d comp_at_sc = ValkyrienSkies.toJOML(this.getAssembleBlockPos().m_252807_());
        Vector3d comp_at_wc = this.getShipOn() != null ? this.getShipOn().getShipToWorld().transformPosition((Vector3dc)comp_at_sc, new Vector3d()) : new Vector3d((Vector3dc)comp_at_sc);
        ((ShipDataCommon)comp).setTransform((ShipTransform)new ShipTransformImpl((Vector3dc)comp_at_wc, comp.getInertiaData().getCenterOfMassInShip(), this.readSelf().quaternion(), (Vector3dc)new Vector3d(1.0, 1.0, 1.0)));
        long compId = comp.getId();
        long selfId = this.getShipOrGroundID();
        Vector3d p_self = this.getRotationCenterPosJOML();
        Vector3d p_comp = comp.getTransform().getPositionInShip().add((Vector3dc)new Vector3d(0.5, 0.5, 0.5).add((Vector3dc)this.compOffset), new Vector3d());
        Quaterniond q_self = VSMathUtils.getQuaternionToEast_(this.getServoDirection());
        Quaterniond q_comp = VSMathUtils.getQuaternionToEast_(this.getServoDirection());
        Vector3d direction = this.getServoDirectionJOML();
        VSHingeOrientationConstraint hingeConstraint = new VSHingeOrientationConstraint(selfId, compId, 1.0E-20, (Quaterniondc)q_self, (Quaterniondc)q_comp, 1.0E20);
        VSAttachmentConstraint attachment_1 = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)new Vector3d((Vector3dc)p_self).fma(0.0, (Vector3dc)direction), (Vector3dc)new Vector3d((Vector3dc)p_comp).fma(0.0, (Vector3dc)direction), 1.0E20, 0.0);
        VSAttachmentConstraint attachment_2 = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)new Vector3d((Vector3dc)p_self).fma(-2.0, (Vector3dc)direction), (Vector3dc)new Vector3d((Vector3dc)p_comp).fma(-2.0, (Vector3dc)direction), 1.0E20, 0.0);
        this.recreateRevoluteConstraints(new VSConstraint[]{hingeConstraint, attachment_1, attachment_2});
        this.setCompanionShipID(compId);
        this.setCompanionShipDirection(this.getServoDirection().m_122424_());
        this.setBlockConnectContext(BlockPos.m_274446_((Position)ValkyrienSkies.toMinecraft((Vector3dc)p_comp)));
        this.setStartingAngleOfCompanionShip();
        this.m_6596_();
    }

    public void invalidateConnectContext() {
        this.context = ConnectContext.EMPTY;
    }

    public void updateConnectContext() {
        Optional.ofNullable(this.getConstraint("revolute")).ifPresentOrElse(rvl -> Optional.ofNullable(this.getConstraint("attach_1")).ifPresentOrElse(att -> {
            VSHingeOrientationConstraint revolute = (VSHingeOrientationConstraint)rvl;
            VSAttachmentConstraint attach = (VSAttachmentConstraint)att;
            Vector3dc p_0 = attach.getLocalPos0();
            Vector3dc p_1 = attach.getLocalPos1();
            Quaterniondc q_0 = revolute.getLocalRot0();
            Quaterniondc q_1 = revolute.getLocalRot1();
            this.context = new ConnectContext(new VSJointPose(p_0, q_0), new VSJointPose(p_1, q_1), false);
        }, this::invalidateConnectContext), this::invalidateConnectContext);
    }

    public void recreateRevoluteConstraints(VSConstraint ... joint) {
        if (joint.length < 3) {
            ControlCraft.LOGGER.error("Failed to recreate revolute constraints: invalid joint data");
            return;
        }
        this.overrideConstraint("revolute", joint[0]);
        this.overrideConstraint("attach_1", joint[1]);
        this.overrideConstraint("attach_2", joint[2]);
        this.updateConnectContext();
    }

    @Override
    public void destroyConstraints() {
        this.clearCompanionShipInfo();
        this.removeConstraint("revolute");
        this.removeConstraint("attach_1");
        this.removeConstraint("attach_2");
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos bp_comp, Direction align, Direction direction_comp) {
        Direction direction_serv = this.getServoDirection();
        Ship compShip = ValkyrienSkies.getShipManagingBlock(this.f_58857_, bp_comp);
        if (compShip == null) {
            return;
        }
        long selfId = this.getShipOrGroundID();
        long compId = compShip.getId();
        Quaterniond q_self = VSMathUtils.getQuaternionToEast_(direction_serv);
        Quaterniond q_comp = VSMathUtils.getQuaternionToEast_(direction_comp.m_122424_());
        Vector3d p_self = this.getRotationCenterPosJOML();
        Vector3d p_comp = ValkyrienSkies.set(new Vector3d(), bp_comp.m_252807_()).add((Vector3dc)this.compOffset);
        Vector3d dir_self = this.getServoDirectionJOML();
        Vector3d dir_comp = ValkyrienSkies.set(new Vector3d(), direction_comp.m_122436_());
        VSHingeOrientationConstraint hingeConstraint = new VSHingeOrientationConstraint(selfId, compId, 1.0E-20, (Quaterniondc)q_self, (Quaterniondc)q_comp, 1.0E20);
        VSAttachmentConstraint attachment_1 = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)new Vector3d((Vector3dc)p_self).fma(0.0, (Vector3dc)dir_self), (Vector3dc)new Vector3d((Vector3dc)p_comp).fma(0.0, (Vector3dc)dir_comp), 1.0E20, 0.0);
        VSAttachmentConstraint attachment_2 = new VSAttachmentConstraint(selfId, compId, 1.0E-20, (Vector3dc)new Vector3d((Vector3dc)p_self).fma(-2.0, (Vector3dc)dir_self), (Vector3dc)new Vector3d((Vector3dc)p_comp).fma(2.0, (Vector3dc)dir_comp), 1.0E20, 0.0);
        this.recreateRevoluteConstraints(new VSConstraint[]{hingeConstraint, attachment_1, attachment_2});
        this.setCompanionShipID(compId);
        this.setCompanionShipDirection(direction_comp);
        this.setBlockConnectContext(bp_comp);
        this.setStartingAngleOfCompanionShip();
        this.m_6596_();
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.decideAnimationUpdate();
    }

    public void setSelfOffset(Vector3dc selfOffset) {
        this.selfOffset = new Vector3d(selfOffset);
        this.queueUpdate(SharedKeys.SELF_OFFSET);
        this.m_6596_();
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.tickAnimation();
    }

    public void tickAnimation() {
        this.clientLerpedAngle.chase(Math.toDegrees(this.clientAngle), 0.5, LerpedFloat.Chaser.EXP);
        this.clientLerpedAngle.tickChaser();
    }

    public Vector3dc getSelfOffset() {
        return this.selfOffset;
    }

    public abstract void setStartingAngleOfCompanionShip();

    @Override
    protected void readExtra(CompoundTag compound) {
        VSchematicCompactCenter.PostMotorReadVModCompact(this, compound);
    }
}

