/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.core.Direction$AxisDirection
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.network.PacketDistributor
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.api.ships.properties.ShipTransform
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSSlideConstraint
 *  org.valkyrienskies.core.impl.game.ships.ShipDataCommon
 *  org.valkyrienskies.core.impl.game.ships.ShipTransformImpl
 */
package com.verr1.controlcraft.content.blocks.slider;

import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.blocks.SharedKeys;
import com.verr1.controlcraft.content.blocks.ShipConnectorBlockEntity;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.api.operatable.IConstraintHolder;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.constraint.ConnectContext;
import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.vsapi.ShipAssembler;
import com.verr1.controlcraft.foundation.vsapi.VSJointPose;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSSlideConstraint;
import org.valkyrienskies.core.impl.game.ships.ShipDataCommon;
import org.valkyrienskies.core.impl.game.ships.ShipTransformImpl;

public abstract class AbstractSlider
extends ShipConnectorBlockEntity
implements IConstraintHolder,
IBruteConnectable {
    public static NetworkKey ANIMATED_DISTANCE = NetworkKey.create("animated_distance");
    protected double MAX_SLIDE_DISTANCE = BlockPropertyConfig._PHYSICS_MAX_SLIDE_DISTANCE;
    protected ConnectContext context = ConnectContext.EMPTY;
    private final LerpedFloat clientLerpedDistance = LerpedFloat.linear();
    private Vector3d selfOffset = new Vector3d();
    private double latestDistance = 0.0;
    private Vector3d compOffset = new Vector3d();
    public float clientDistance = 0.0f;

    public AbstractSlider(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(ANIMATED_DISTANCE).withBasic(SerializePort.of(this::getSlideDistance, this::setClientDistance, SerializeUtils.DOUBLE)).dispatchToSync().runtimeOnly().register();
        this.buildRegistry(SharedKeys.SELF_OFFSET).withBasic(SerializePort.of(() -> new Vector3d(this.getSelfOffset()), this::setSelfOffset, SerializeUtils.VECTOR3D)).withClient(ClientBuffer.VECTOR3D.get()).register();
        this.buildRegistry(SharedKeys.COMP_OFFSET).withBasic(SerializePort.of(() -> new Vector3d((Vector3dc)this.getCompOffset()), this::setCompOffset, SerializeUtils.VECTOR3D)).withClient(ClientBuffer.VECTOR3D.get()).register();
        this.buildRegistry(SharedKeys.CONNECT_CONTEXT).withBasic(SerializePort.of(() -> this.context, ctx -> {
            this.context = ctx;
        }, SerializeUtils.CONNECT_CONTEXT)).register();
        this.panel().registerUnit(SharedKeys.ASSEMBLE, this::assemble);
        this.panel().registerUnit(SharedKeys.DISASSEMBLE, this::destroyConstraints);
        this.registerConstraintKey("slide");
        this.registerConstraintKey("orient");
    }

    @Override
    public void tickClient() {
        super.tickClient();
        this.tickAnimation();
    }

    public Vector3d getCompOffset() {
        return this.compOffset;
    }

    public void setCompOffset(Vector3dc compOffset) {
        this.compOffset = new Vector3d(compOffset);
    }

    public void setClientDistance(double clientDistance) {
        this.clientDistance = (float)clientDistance;
    }

    @Override
    public void tickServer() {
        super.tickServer();
        this.decideAnimationUpdate();
    }

    public void decideAnimationUpdate() {
        double d = this.getSlideDistance();
        if (Math.abs(this.latestDistance - d) < 0.001) {
            return;
        }
        this.latestDistance = d;
        this.queueUpdate(ANIMATED_DISTANCE);
    }

    public Vector3dc getSelfOffset() {
        return new Vector3d();
    }

    public void setSelfOffset(Vector3dc selfOffset) {
    }

    public void syncClient() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_0).withDouble(this.getSlideDistance()).build();
        ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), (Object)p);
    }

    public void tickAnimation() {
        this.clientLerpedDistance.chase((double)this.clientDistance, 0.5, LerpedFloat.Chaser.EXP);
        this.clientLerpedDistance.tickChaser();
    }

    public void setAnimatedDistance(float d) {
        this.clientDistance = (float)VSMathUtils.clamp0(d, this.MAX_SLIDE_DISTANCE);
    }

    public double getAnimatedTargetDistance(float partialTicks) {
        return this.clientLerpedDistance.getValue(partialTicks);
    }

    @Override
    public void destroyConstraints() {
        this.clearCompanionShipInfo();
        this.removeConstraint("slide");
        this.removeConstraint("orient");
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos bp_comp, Direction align_comp, Direction forward_comp) {
        if (!VSMathUtils.isVertical(align_comp, forward_comp)) {
            return;
        }
        Direction align_self = this.getAlign();
        Direction forward_self = this.getForward();
        Ship compShip = ValkyrienSkies.getShipManagingBlock(this.f_58857_, bp_comp);
        if (compShip == null) {
            return;
        }
        long selfId = this.getShipOrGroundID();
        long compId = compShip.getId();
        float m = (float)this.MAX_SLIDE_DISTANCE;
        Quaterniond q_self = VSMathUtils.getQuaternionOfPlacement(align_self, forward_self).conjugate();
        Quaterniond q_comp = VSMathUtils.getQuaternionOfPlacement(align_comp.m_122424_(), forward_comp).conjugate();
        Vector3d p_self = this.getAssembleBlockPosJOML();
        Vector3d p_comp = ValkyrienSkies.set(new Vector3d(), bp_comp.m_252807_());
        VSFixedOrientationConstraint orientation = new VSFixedOrientationConstraint(selfId, compId, 1.0E-20, (Quaterniondc)q_self, (Quaterniondc)q_comp, 1.0E20);
        VSSlideConstraint slide = new VSSlideConstraint(selfId, compId, 1.0E-20, (Vector3dc)p_self, (Vector3dc)p_comp, 1.0E20, (Vector3dc)this.frontLocal(), this.MAX_SLIDE_DISTANCE);
        this.recreateConstrains(new VSConstraint[]{orientation, slide});
        this.setCompanionShipID(compId);
        this.setCompanionShipDirection(align_comp);
        this.m_6596_();
    }

    public void recreateConstrains(VSConstraint ... joint) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        if (joint.length < 2) {
            ControlCraft.LOGGER.error("invalid constraint data for slider");
            return;
        }
        this.overrideConstraint("orient", joint[0]);
        this.overrideConstraint("slide", joint[1]);
        this.updateConnectContext();
    }

    public void invalidateConnectContext() {
        this.context = ConnectContext.EMPTY;
    }

    public void updateConnectContext() {
        Optional.ofNullable(this.getConstraint("slide")).ifPresentOrElse(sld -> Optional.ofNullable(this.getConstraint("orient")).ifPresentOrElse(fx -> {
            VSSlideConstraint slide = (VSSlideConstraint)sld;
            VSFixedOrientationConstraint fix = (VSFixedOrientationConstraint)fx;
            Vector3dc p0 = slide.getLocalPos0();
            Vector3dc p1 = slide.getLocalPos1();
            Quaterniondc q0 = fix.getLocalRot0();
            Quaterniondc q1 = fix.getLocalRot1();
            this.context = new ConnectContext(new VSJointPose(p0, q0), new VSJointPose(p1, q1), false);
        }, this::invalidateConnectContext), this::invalidateConnectContext);
    }

    public double getSlideDistance() {
        if (this.noCompanionShip()) {
            return 0.0;
        }
        if (this.readComp().mass() < 0.01) {
            return 0.0;
        }
        Vector3dc own_local_pos = this.context.self().getPos();
        Vector3dc cmp_local_pos = this.context.comp().getPos();
        ShipPhysics own_sp = this.readSelf();
        ShipPhysics cmp_sp = this.readComp();
        Matrix4dc own_s2w = own_sp.s2wTransform();
        Matrix4dc own_w2s = own_sp.w2sTransform();
        Matrix4dc cmp_s2w = cmp_sp.s2wTransform();
        Vector3d own_wc = own_s2w.transformPosition(own_local_pos, new Vector3d());
        Vector3d cmp_wc = cmp_s2w.transformPosition(cmp_local_pos, new Vector3d());
        Vector3d sub_sc = own_w2s.transformDirection((Vector3dc)cmp_wc.sub((Vector3dc)own_wc, new Vector3d()), new Vector3d());
        Direction dir = this.getAlign();
        double sign = dir.m_122421_() == Direction.AxisDirection.POSITIVE ? 1.0 : -1.0;
        return switch (dir.m_122434_()) {
            default -> throw new IncompatibleClassChangeError();
            case Direction.Axis.X -> sign * sub_sc.x();
            case Direction.Axis.Y -> sign * sub_sc.y();
            case Direction.Axis.Z -> sign * sub_sc.z();
        };
    }

    public void assemble() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        Ship self = this.getShipOn();
        ServerLevel serverLevel = (ServerLevel)this.f_58857_;
        List<BlockPos> collected = List.of(this.getAssembleBlockPos());
        ServerShip comp = ShipAssembler.INSTANCE.assembleToShip(serverLevel, collected.get(0), true, 1.0, true);
        Vector3d comp_at_sc = ValkyrienSkies.toJOML(this.getAssembleBlockPos().m_252807_());
        Vector3d comp_at_wc = this.getShipOn() != null ? this.getShipOn().getShipToWorld().transformPosition((Vector3dc)comp_at_sc, new Vector3d()) : new Vector3d((Vector3dc)comp_at_sc);
        ((ShipDataCommon)comp).setTransform((ShipTransform)new ShipTransformImpl((Vector3dc)comp_at_wc, comp.getInertiaData().getCenterOfMassInShip(), this.readSelf().quaternion(), (Vector3dc)new Vector3d(1.0, 1.0, 1.0)));
        long compId = comp.getId();
        long selfId = this.getShipOrGroundID();
        Vector3d selfContact = this.getAssembleBlockPosJOML();
        Vector3d compContact = comp.getInertiaData().getCenterOfMassInShip().add((Vector3dc)new Vector3d(0.5, 0.5, 0.5), new Vector3d());
        Quaterniond selfQuaternion = new Quaterniond();
        Quaterniond compQuaternion = new Quaterniond();
        VSFixedOrientationConstraint orientation = new VSFixedOrientationConstraint(selfId, compId, 1.0E-20, (Quaterniondc)selfQuaternion, (Quaterniondc)compQuaternion, 1.0E20);
        VSSlideConstraint slide = new VSSlideConstraint(selfId, compId, 1.0E-20, (Vector3dc)selfContact, (Vector3dc)compContact, 1.0E20, (Vector3dc)this.frontLocal(), this.MAX_SLIDE_DISTANCE);
        this.recreateConstrains(new VSConstraint[]{orientation, slide});
        this.setCompanionShipID(compId);
        this.setCompanionShipDirection(this.getDirection().m_122424_());
        this.m_6596_();
    }

    @NotNull
    public abstract Direction getSlideDirection();

    @Override
    public Direction getAlign() {
        return this.getSlideDirection();
    }

    @Override
    public Direction getForward() {
        return this.getVertical().m_122424_();
    }

    public Direction getVertical() {
        if (this.getAlign().m_122434_() != Direction.Axis.Y) {
            return Direction.UP;
        }
        return Direction.SOUTH;
    }

    public BlockPos getAssembleBlockPos() {
        return this.m_58899_().m_121945_(this.getDirection());
    }

    public Vector3d getAssembleBlockPosJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getAssembleBlockPos().m_252807_());
    }
}

