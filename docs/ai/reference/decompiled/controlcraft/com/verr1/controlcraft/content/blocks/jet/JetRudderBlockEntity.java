/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.utility.Couple
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat
 *  com.simibubi.create.foundation.utility.animation.LerpedFloat$Chaser
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Vec3i
 *  net.minecraft.core.particles.ParticleOptions
 *  net.minecraft.core.particles.ParticleTypes
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  net.minecraftforge.network.NetworkEvent$Context
 *  net.minecraftforge.network.PacketDistributor
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedShip
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 */
package com.verr1.controlcraft.content.blocks.jet;

import com.simibubi.create.foundation.utility.Couple;
import com.simibubi.create.foundation.utility.animation.LerpedFloat;
import com.verr1.controlcraft.content.blocks.OnShipBlockEntity;
import com.verr1.controlcraft.content.blocks.jet.JetBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.IPacketHandler;
import com.verr1.controlcraft.foundation.data.NetworkKey;
import com.verr1.controlcraft.foundation.network.executors.SerializePort;
import com.verr1.controlcraft.foundation.network.packets.BlockBoundClientPacket;
import com.verr1.controlcraft.foundation.type.RegisteredPacketType;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public class JetRudderBlockEntity
extends OnShipBlockEntity
implements IPacketHandler {
    private boolean validJet = true;
    private boolean lastValidJet = true;
    public static NetworkKey THRUST = NetworkKey.create("thrust");
    public static NetworkKey HORIZONTAL = NetworkKey.create("horizontal");
    public static NetworkKey VERTICAL = NetworkKey.create("vertical");
    public LerpedFloat animatedHorizontalAngle = LerpedFloat.angular();
    private Vector3dc lastTickDirection = new Vector3d();
    private Vector3dc thisTickDirection = new Vector3d();
    public float targetHorizontalAngle = 0.0f;
    public LerpedFloat animatedVerticalAngle = LerpedFloat.angular();
    public float targetVerticalAngle = 0.0f;
    public LerpedFloat animatedThrust = LerpedFloat.linear();
    public float targetThrust = 0.0f;
    private Direction vertical = Direction.UP;
    private Direction horizontal = Direction.NORTH;

    public float getTargetThrust() {
        return this.targetThrust;
    }

    @OnlyIn(value=Dist.CLIENT)
    public float getAnimatedThrust(float partialTick) {
        return this.animatedThrust.getValue(partialTick);
    }

    public float getTargetVerticalAngle() {
        return this.targetVerticalAngle;
    }

    public float getTargetHorizontalAngle() {
        return this.targetHorizontalAngle;
    }

    public void setTargetHorizontalAngle(float targetHorizontalAngle) {
        float clamped = (float)VSMathUtils.clamp(targetHorizontalAngle, Math.toRadians(90.0));
        if (Float.compare(this.targetHorizontalAngle, clamped) == 0) {
            return;
        }
        this.targetHorizontalAngle = clamped;
        this.queueUpdate(HORIZONTAL);
    }

    public void setTargetVerticalAngle(float targetVerticalAngle) {
        float clamped = (float)VSMathUtils.clamp(targetVerticalAngle, Math.toRadians(90.0));
        if (Float.compare(this.targetVerticalAngle, clamped) == 0) {
            return;
        }
        this.targetVerticalAngle = clamped;
        this.queueUpdate(VERTICAL);
    }

    public void setTargetThrust(float targetThrust) {
        if (Float.compare(this.targetThrust, targetThrust) == 0) {
            return;
        }
        this.targetThrust = targetThrust;
        this.queueUpdate(THRUST);
    }

    public Direction getFiexdDirection() {
        return this.getDirection().m_122424_();
    }

    public void updateVertical() {
        this.vertical = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), JetBlockEntity.class).map(JetBlockEntity::getVertical).orElse(Direction.UP);
    }

    public void updateHorizontal() {
        this.horizontal = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, this.m_58899_().m_121945_(this.getDirection().m_122424_()), JetBlockEntity.class).map(JetBlockEntity::getHorizontal).orElse(Direction.NORTH);
    }

    public Direction getVertical() {
        return this.vertical;
    }

    public Direction getHorizontal() {
        return this.horizontal;
    }

    public Vector3d getVerticalJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getVertical().m_122436_());
    }

    public Vector3d getHorizontalJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.getHorizontal().m_122436_());
    }

    public JetRudderBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.buildRegistry(THRUST).withBasic(SerializePort.of(this::getTargetThrust, this::setTargetThrust, SerializeUtils.FLOAT)).dispatchToSync().runtimeOnly().register();
        this.buildRegistry(HORIZONTAL).withBasic(SerializePort.of(this::getTargetHorizontalAngle, this::setTargetHorizontalAngle, SerializeUtils.FLOAT)).dispatchToSync().runtimeOnly().register();
        this.buildRegistry(VERTICAL).withBasic(SerializePort.of(this::getTargetVerticalAngle, this::setTargetVerticalAngle, SerializeUtils.FLOAT)).dispatchToSync().runtimeOnly().register();
    }

    public void setAnimatedAngles(double horizontal, double vertical, double thrust) {
        this.setTargetHorizontalAngle((float)horizontal);
        this.setTargetVerticalAngle((float)vertical);
        this.setTargetThrust((float)thrust);
    }

    private void updateValidJet() {
        if (this.f_58857_ == null) {
            return;
        }
        BlockPos jetPos = this.m_58899_().m_121945_(this.getDirection().m_122424_());
        this.validJet = this.f_58857_.getExistingBlockEntity(jetPos) instanceof JetBlockEntity;
        if (this.validJet != this.lastValidJet) {
            this.lastValidJet = this.validJet;
            if (!this.validJet) {
                this.setAnimatedAngles(0.0, 0.0, 0.0);
            }
        }
    }

    public Couple<Double> getRenderAngles() {
        int sign_fix = this.getDirection() == Direction.SOUTH || this.getDirection() == Direction.EAST || this.getDirection() == Direction.UP ? -1 : 1;
        float h = this.animatedHorizontalAngle.getValue(1.0f) * (float)sign_fix;
        float v = this.animatedVerticalAngle.getValue(1.0f);
        double sh = Math.sin(h) / Math.sqrt(2.0);
        double sv = Math.sin(v) / Math.sqrt(2.0);
        double st = Math.sqrt(Math.abs(1.0 - (sh * sh + sv * sv)));
        double rh = Math.atan2(sh, st);
        double rv = Math.atan2(sv, st);
        return Couple.create((Object)rh, (Object)rv);
    }

    private void tickDirections() {
        this.lastTickDirection = this.thisTickDirection;
        this.thisTickDirection = this.getRenderThrustDir();
    }

    public Vector3dc getRenderDirection(float partialTick) {
        return this.lastTickDirection.lerp(this.thisTickDirection, (double)partialTick, new Vector3d()).normalize();
    }

    @Override
    public void tickClient() {
        if (!this.validJet) {
            return;
        }
        super.tickClient();
        this.tickAnimation();
        this.tickDirections();
    }

    @Override
    public void lazyTickClient() {
        super.lazyTickClient();
        this.checkDrivenJet();
    }

    @Override
    public void tickServer() {
        if (!this.validJet) {
            return;
        }
        super.tickServer();
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        this.checkDrivenJet();
    }

    @Override
    public void initializeServer() {
        super.initializeServer();
        this.updateValidJet();
    }

    @Override
    public void initializeClient() {
        super.initializeClient();
        this.updateValidJet();
    }

    public void checkDrivenJet() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.updateValidJet();
    }

    @Override
    public void tickCommon() {
        if (!this.validJet && this.f_58857_ != null && !this.f_58857_.f_46443_) {
            return;
        }
        super.tickCommon();
    }

    public void tickParticles() {
        if (this.f_58857_ == null || !this.f_58857_.f_46443_) {
            return;
        }
        LoadedShip ship = VSGameUtilsKt.getShipObjectManagingPos((Level)this.f_58857_, (Vec3i)this.m_58899_());
        Vector3d dir = this.getRenderThrustDir().mul(-1.0);
        Vector3d p_wc = ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_()).fma(0.2, (Vector3dc)this.frontLocal());
        Vector3d v_wc = dir.mul(MathUtils.clamp1((double)this.targetThrust * 0.001) * 3.0, new Vector3d());
        if (v_wc.lengthSquared() < 0.01) {
            return;
        }
        Vector3d extraVelocity = new Vector3d();
        if (ship != null) {
            ship.getTransform().getShipToWorld().transformPosition(p_wc);
            ship.getTransform().getShipToWorld().transformDirection(v_wc);
            Vector3d r_sc = ValkyrienSkies.set(new Vector3d(), (Vec3i)this.m_58899_().m_121945_(this.getDirection())).sub(ship.getTransform().getPositionInShip());
            Vector3d r_wc = ship.getTransform().getShipToWorld().transformDirection(r_sc);
            extraVelocity = ship.getOmega().cross((Vector3dc)r_wc, new Vector3d()).add(ship.getVelocity());
        }
        v_wc.add((Vector3dc)extraVelocity.mul(0.05));
        this.addParticles((Vector3dc)p_wc, (Vector3dc)v_wc);
    }

    private void addParticles(Vector3dc p_wc, Vector3dc v_wc) {
        if (this.f_58857_ == null) {
            return;
        }
        double scale = v_wc.length();
        Vector3d dir = v_wc.normalize(new Vector3d()).mul(scale);
        double spread = 0.1;
        this.f_58857_.m_7106_((ParticleOptions)ParticleTypes.f_123796_, p_wc.x() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread, p_wc.y() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread, p_wc.z() + (2.0 * this.f_58857_.f_46441_.m_188500_() - 1.0) * spread, dir.x(), dir.y(), dir.z());
    }

    private Vector3d getRenderThrustDir() {
        Vector3d basis_h = this.getHorizontalJOML();
        Vector3d basis_v = this.getVerticalJOML();
        Vector3d basis_t = this.frontLocal().mul(-1.0);
        float h = this.targetHorizontalAngle;
        float v = this.targetVerticalAngle;
        return JetBlockEntity.getThrustDir(h, v, (Vector3dc)basis_h, (Vector3dc)basis_v, (Vector3dc)basis_t);
    }

    public void syncClient() {
        if (!this.f_58857_.f_46443_) {
            BlockBoundClientPacket p = new BlockBoundClientPacket.builder(this.m_58899_(), RegisteredPacketType.SYNC_0).withDouble(this.targetHorizontalAngle).withDouble(this.targetVerticalAngle).withDouble(this.targetThrust).build();
            ControlCraftPackets.getChannel().send(PacketDistributor.ALL.noArg(), (Object)p);
        }
    }

    @OnlyIn(value=Dist.CLIENT)
    private void tickAnimation() {
        this.animatedHorizontalAngle.chase((double)this.targetHorizontalAngle, 0.05, LerpedFloat.Chaser.EXP);
        this.animatedVerticalAngle.chase((double)this.targetVerticalAngle, 0.05, LerpedFloat.Chaser.EXP);
        this.animatedThrust.chase((double)this.targetThrust, 0.05, LerpedFloat.Chaser.EXP);
        this.animatedHorizontalAngle.tickChaser();
        this.animatedVerticalAngle.tickChaser();
        this.animatedThrust.tickChaser();
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void handleClient(NetworkEvent.Context context, BlockBoundClientPacket packet) {
    }
}

