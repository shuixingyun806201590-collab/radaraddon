/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.config.BlockPropertyConfig
 *  com.verr1.controlcraft.content.valkyrienskies.attachments.Observer
 *  com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls$1
 *  com.verr1.controlcraft.foundation.data.ShipPhysics
 *  com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose
 *  com.verr1.controlcraft.foundation.data.logical.LogicalAnchor
 *  com.verr1.controlcraft.foundation.data.logical.LogicalDynamicMotor
 *  com.verr1.controlcraft.foundation.data.logical.LogicalFlap
 *  com.verr1.controlcraft.foundation.data.logical.LogicalKinematicMotor
 *  com.verr1.controlcraft.foundation.data.logical.LogicalPropeller
 *  com.verr1.controlcraft.foundation.data.logical.LogicalSlider
 *  com.verr1.controlcraft.foundation.data.logical.LogicalSpatial
 *  com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper
 *  com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies
 *  com.verr1.controlcraft.utils.MathUtils
 *  com.verr1.controlcraft.utils.VSMathUtils
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$AxisDirection
 *  net.minecraft.core.Vec3i
 *  net.minecraft.world.phys.Vec3
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.impl.game.ships.PhysShipImpl
 *  org.valkyrienskies.physics_api.PoseVel
 */
package com.verr1.controlcraft.content.valkyrienskies.controls;

import com.verr1.controlcraft.config.BlockPropertyConfig;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.content.valkyrienskies.controls.InducerControls;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.control.ImmutablePhysPose;
import com.verr1.controlcraft.foundation.data.logical.LogicalAnchor;
import com.verr1.controlcraft.foundation.data.logical.LogicalDynamicMotor;
import com.verr1.controlcraft.foundation.data.logical.LogicalFlap;
import com.verr1.controlcraft.foundation.data.logical.LogicalJet;
import com.verr1.controlcraft.foundation.data.logical.LogicalKinematicMotor;
import com.verr1.controlcraft.foundation.data.logical.LogicalPropeller;
import com.verr1.controlcraft.foundation.data.logical.LogicalSlider;
import com.verr1.controlcraft.foundation.data.logical.LogicalSpatial;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.impl.game.ships.PhysShipImpl;
import org.valkyrienskies.physics_api.PoseVel;

public class InducerControls {
    public static void anchorTickControls(LogicalAnchor anchor, @NotNull PhysShipWrapper physShip) {
        Vector3d p_sc = ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3)anchor.pos().pos().m_252807_());
        Vector3dc s_sc = physShip.getTransform().getPositionInShip();
        Vector3d r_sc = p_sc.sub(s_sc, new Vector3d());
        Vector3d r_sc_resistance = anchor.airResistAtPos() ? r_sc : new Vector3d();
        Vector3d r_sc_gravity = anchor.extraGravityAtPos() ? r_sc : new Vector3d();
        Vector3dc velocity = physShip.getVelocity();
        Vector3dc omega = physShip.getOmega();
        Vector3d abs_velocity = velocity.add((Vector3dc)omega.cross((Vector3dc)r_sc_resistance, new Vector3d()), new Vector3d());
        Vector3d v_dir = MathUtils.safeNormalize((Vector3dc)abs_velocity);
        double v_scale = abs_velocity.length();
        double scale = anchor.squareDrag() ? v_scale * v_scale : v_scale;
        Vector3d fAirResistance = v_dir.mul(scale, new Vector3d()).mul(-anchor.airResist() * physShip.getMass());
        Vector3d fExtraGravity = new Vector3d(0.0, -physShip.getMass(), 0.0).mul(anchor.extraGravity());
        double ts = 0.01667;
        int id = physShip.getTransform().getShipToWorldScaling().minComponent();
        double inertia = physShip.getMomentOfInertia().m00();
        Vector3dc q_d = physShip.getAngularVelocity();
        Vector3d accel_d = new Vector3d(q_d.x(), q_d.y(), q_d.z()).mul(-2.0 / ts).mul(anchor.rotDamp());
        Vector3d tRotationalResistance = new Vector3d((Vector3dc)accel_d).mul(inertia);
        physShip.applyInvariantForceToPos((Vector3dc)fExtraGravity, (Vector3dc)r_sc_gravity);
        physShip.applyInvariantForceToPos((Vector3dc)fAirResistance, (Vector3dc)r_sc_resistance);
        physShip.applyInvariantTorque((Vector3dc)tRotationalResistance);
    }

    private static double scaleOf(Vector3dc scaleVector) {
        return scaleVector.get(scaleVector.minComponent());
    }

    public static void dynamicMotorTickControls(LogicalDynamicMotor motor, @NotNull PhysShipWrapper motorShip, @NotNull PhysShipWrapper compShip) {
        if (!motor.free()) {
            return;
        }
        double angle = VSMathUtils.get_yc2xc((Ship)motorShip, (Ship)compShip, (Direction)motor.motorDir(), (Direction)motor.compDir());
        double speed = VSMathUtils.get_dyc2xc((Ship)motorShip, (Ship)compShip, (Vector3dc)motorShip.getOmega(), (Vector3dc)compShip.getOmega(), (Direction)motor.motorDir(), (Direction)motor.compDir());
        motor.speedCallBack().accept(speed);
        motor.angleCallBack().accept(angle);
        double metric = motor.angleOrSpeed() ? angle : speed;
        double accel_clamp = 1000.0;
        double accel_scale = VSMathUtils.clamp((double)motor.controller().calculateWithLimitContext(motor.angleOrSpeed(), motor.speedLimit(), speed), (double)accel_clamp);
        double control_torque = motor.torque();
        double internal_torque = compShip.getMomentOfInertia().m00() * accel_scale;
        Vector3d direction = ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3i)motor.motorDir().m_122436_());
        Vector3d controlTorque_sc = direction.mul((-control_torque + internal_torque) * -1.0, new Vector3d());
        Vector3d controlTorque_wc = VSMathUtils.get_sc2wc((Ship)motorShip).transform((Vector3dc)controlTorque_sc, new Vector3d());
        motor.controller().overrideError(metric);
        compShip.applyInvariantTorque((Vector3dc)controlTorque_wc);
        if (motor.eliminateGravity()) {
            compShip.applyInvariantForce((Vector3dc)new Vector3d(0.0, compShip.getMass() * 10.0, 0.0));
        }
        if (motor.shouldCounter()) {
            motorShip.applyInvariantTorque((Vector3dc)controlTorque_wc.mul(-1.0, new Vector3d()));
        }
    }

    public static void sliderTickControls(LogicalSlider slider, @NotNull PhysShipWrapper selfShip, @NotNull PhysShipWrapper compShip) {
        if (!slider.free()) {
            return;
        }
        Vector3dc own_local_pos = slider.selfContact();
        Vector3dc cmp_local_pos = slider.compContact();
        Matrix4dc own_s2w = selfShip.getTransform().getShipToWorld();
        Matrix4dc own_w2s = selfShip.getTransform().getWorldToShip();
        Matrix4dc cmp_s2w = compShip.getTransform().getShipToWorld();
        Vector3d own_wc = own_s2w.transformPosition(own_local_pos, new Vector3d());
        Vector3d cmp_wc = cmp_s2w.transformPosition(cmp_local_pos, new Vector3d());
        Vector3d sub_sc = own_w2s.transformDirection((Vector3dc)cmp_wc.sub((Vector3dc)own_wc, new Vector3d()), new Vector3d());
        Direction dir = slider.slideDir();
        double sign = dir.m_122421_() == Direction.AxisDirection.POSITIVE ? 1.0 : -1.0;
        double distance = switch (1.$SwitchMap$net$minecraft$core$Direction$Axis[dir.m_122434_().ordinal()]) {
            default -> throw new IncompatibleClassChangeError();
            case 1 -> sign * sub_sc.x();
            case 2 -> sign * sub_sc.y();
            case 3 -> sign * sub_sc.z();
        };
        double metric = slider.positionOrSpeed() ? distance : VSMathUtils.get_dy2x_sc((Ship)selfShip, (Ship)compShip, (Direction)slider.slideDir());
        double extra = slider.force();
        double mass = compShip.getMass();
        double scale = slider.controller().calculateControlValueScaleLinear();
        double clampedScale = VSMathUtils.clamp((double)scale, (double)1000.0);
        double m_scale = InducerControls.scaleOf(compShip.getTransform().getShipToWorldScaling());
        double scale_5 = Math.pow(m_scale, 5.0);
        double scale_3 = Math.pow(m_scale, 3.0);
        slider.controller().overrideError(metric);
        Vector3d dirJOML = ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3i)dir.m_122436_());
        Vector3d dirJOML_wc = own_s2w.transformDirection(new Vector3d((Vector3dc)dirJOML));
        double cos = dirJOML_wc.angleCos((Vector3dc)new Vector3d(0.0, 1.0, 0.0));
        Vector3d controlForce_sc = dirJOML.mul((clampedScale + cos * 10.0) * mass + extra, new Vector3d()).mul(scale_3);
        Vector3d controlForce_wc = own_s2w.transformDirection((Vector3dc)controlForce_sc, new Vector3d());
        Vector3d own_r = new Vector3d(own_local_pos).sub(selfShip.getTransform().getPositionInShip());
        Vector3d cmp_r = new Vector3d(cmp_local_pos).sub(compShip.getTransform().getPositionInShip());
        compShip.applyInvariantForceToPos((Vector3dc)controlForce_wc.mul(1.0, new Vector3d()), (Vector3dc)cmp_r);
        if (!slider.shouldCounter()) {
            return;
        }
        selfShip.applyInvariantForceToPos((Vector3dc)controlForce_wc.mul(-1.0, new Vector3d()), (Vector3dc)own_r);
    }

    public static void spatialTickControls(LogicalSpatial spatial, @NotNull PhysShipWrapper physShip) {
        if (!spatial.shouldDrive()) {
            return;
        }
        spatial.schedule().overridePhysics(physShip);
        Vector3dc controlTorque = spatial.schedule().calcControlTorque();
        Vector3dc controlForce = spatial.schedule().calcControlForce();
        physShip.applyInvariantForce(controlForce);
        physShip.applyInvariantTorque(controlTorque);
    }

    public static void jetTickControls(LogicalJet jet, @NotNull PhysShipWrapper physShip) {
        Vector3d dir = jet.direction();
        double thrust = MathUtils.clamp((double)jet.thrust(), (double)BlockPropertyConfig._JET_MAX_THRUST);
        if (!BlockPropertyConfig._CAN_JET_THRUST_BACK) {
            thrust = MathUtils.relu((double)thrust);
        }
        Vector3d force_sc = dir.mul(thrust, new Vector3d());
        Vector3d force_wc = physShip.getTransform().getShipToWorld().transformDirection((Vector3dc)force_sc, new Vector3d());
        Vector3dc ship_sc = physShip.getTransform().getPositionInShip();
        Vector3d jet_sc = ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3)jet.pos().pos().m_252807_());
        Vector3d relativeRadius_sc = jet_sc.sub(ship_sc, new Vector3d());
        physShip.applyInvariantForceToPos((Vector3dc)force_wc, (Vector3dc)relativeRadius_sc);
    }

    public static void propellerTickControls(LogicalPropeller propeller, @NotNull PhysShipWrapper physShip) {
        if (!propeller.canDrive()) {
            return;
        }
        Vector3d p_sc = ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3)propeller.pos().pos().m_252807_());
        Vector3dc s_sc = physShip.getTransform().getPositionInShip();
        Vector3d r_sc = p_sc.sub(s_sc, new Vector3d());
        double thrust_abs = MathUtils.clamp((double)(propeller.speed() * propeller.THRUST_RATIO()), (double)BlockPropertyConfig._PROPELLER_MAX_THRUST);
        double torque_abs = MathUtils.clamp((double)(propeller.speed() * propeller.TORQUE_RATIO()), (double)BlockPropertyConfig._PROPELLER_MAX_TORQUE);
        Vector3d torque = new Vector3d((Vector3dc)propeller.direction()).mul(torque_abs);
        Vector3d thrust = new Vector3d((Vector3dc)propeller.direction()).mul(thrust_abs);
        Vector3d torque_wc = physShip.getTransform().getShipToWorld().transformDirection((Vector3dc)torque, new Vector3d());
        Vector3d thrust_wc = physShip.getTransform().getShipToWorld().transformDirection((Vector3dc)thrust, new Vector3d());
        physShip.applyInvariantForceToPos((Vector3dc)thrust_wc, (Vector3dc)r_sc);
        physShip.applyInvariantTorque((Vector3dc)torque_wc);
    }

    public static ImmutablePhysPose kinematicMotorTickControls(LogicalKinematicMotor motor, Ship motorShip, ServerShip compShip) {
        Quaterniondc q_m = motorShip.getTransform().getShipToWorldRotation();
        Quaterniondc q_m_c = motor.context().self().getRot();
        Quaterniondc q_c_c = motor.context().comp().getRot();
        double AngleFix = VSMathUtils.getDumbFixOfLockMode((Direction)motor.servoDir(), (Direction)motor.compAlign());
        double target = motor.controller().getTarget();
        Quaterniond q_e = new Quaterniond().rotateAxis(AngleFix - target, (Vector3dc)ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3i)motor.compAlign().m_122436_()));
        Quaterniond q_t = new Quaterniond(q_m).mul((Quaterniondc)q_m_c.conjugate(new Quaterniond())).mul(q_c_c).mul((Quaterniondc)q_e).normalize();
        ShipPhysics comp_sp = Observer.getOrCreate((ServerShip)compShip).read();
        Vector3dc p_m_contact_s = motor.context().self().getPos();
        Vector3d p_m_contact_w = motorShip.getTransform().getShipToWorld().transformPosition(p_m_contact_s, new Vector3d());
        Vector3dc p_c_contact_s = motor.context().comp().getPos();
        Vector3d r_c_contact_s = p_c_contact_s.sub((Vector3dc)compShip.getInertiaData().getCenterOfMassInShip().add((Vector3dc)new Vector3d(0.5, 0.5, 0.5), new Vector3d()), new Vector3d());
        Vector3d r_c_contact_w = q_t.transform((Vector3dc)r_c_contact_s, new Vector3d());
        Vector3d p_t = p_m_contact_w.sub((Vector3dc)r_c_contact_w, new Vector3d());
        if (motor.angleOrSpeed()) {
            motor.controller().updateForcedTarget();
        } else {
            motor.controller().updateTargetAngular(0.016666666666666666);
        }
        return ImmutablePhysPose.of((Vector3dc)p_t, (Quaterniondc)q_t);
    }

    public static void kinematicMotorTickControls(LogicalKinematicMotor motor, PhysShipWrapper motorShip, PhysShipWrapper compShip) {
        Quaterniondc q_m = motorShip.getTransform().getShipToWorldRotation();
        Quaterniondc q_m_c = motor.context().self().getRot();
        Quaterniondc q_c_c = motor.context().comp().getRot();
        double AngleFix = VSMathUtils.getDumbFixOfLockMode((Direction)motor.servoDir(), (Direction)motor.compAlign());
        double target = motor.controller().getTarget();
        Quaterniond q_e = new Quaterniond().rotateAxis(AngleFix - target, (Vector3dc)ValkyrienSkies.set((Vector3d)new Vector3d(), (Vec3i)motor.compAlign().m_122436_()));
        Quaterniond q_t = new Quaterniond(q_m).mul((Quaterniondc)q_m_c.conjugate(new Quaterniond())).mul(q_c_c).mul((Quaterniondc)q_e).normalize();
        Vector3dc p_m_contact_s = motor.context().self().getPos();
        Vector3d p_m_contact_w = motorShip.getTransform().getShipToWorld().transformPosition(p_m_contact_s, new Vector3d());
        Vector3dc p_c_contact_s = motor.context().comp().getPos();
        Vector3d r_c_contact_s = p_c_contact_s.sub((Vector3dc)compShip.getTransform().getPositionInShip().add((Vector3dc)new Vector3d(0.5, 0.5, 0.5), new Vector3d()), new Vector3d());
        Vector3d r_c_contact_w = q_t.transform((Vector3dc)r_c_contact_s, new Vector3d());
        Vector3d p_t = p_m_contact_w.sub((Vector3dc)r_c_contact_w, new Vector3d());
        if (motor.angleOrSpeed()) {
            motor.controller().updateForcedTarget();
        } else {
            motor.controller().updateTargetAngular(0.016666666666666666);
        }
        compShip.implOptional().ifPresent(arg_0 -> InducerControls.lambda$kinematicMotorTickControls$0((Vector3dc)p_t, (Quaterniondc)q_t, arg_0));
    }

    public static Vector3dc[] flapTickControls(LogicalFlap flap, PhysShipWrapper ship) {
        double lift = flap.lift();
        double drag = flap.drag();
        boolean legacy = flap.legacyAerodynamics();
        Vector3dc p_sc = ship.getTransform().getPositionInShip();
        Vector3d r_sc = ValkyrienSkies.toJOML((Vec3)flap.posInShip().m_252807_()).sub(p_sc, new Vector3d());
        Vector3dc v_wc = ship.getVelocity();
        Vector3dc w_wc = ship.getAngularVelocity();
        Vector3d r_wc = ship.getTransform().getShipToWorld().transformDirection((Vector3dc)r_sc, new Vector3d());
        Vector3d n_wc = ship.getTransform().getShipToWorld().transformDirection((Vector3dc)flap.normal(), new Vector3d()).normalize();
        Vector3d rv_wc = v_wc.add((Vector3dc)w_wc.cross((Vector3dc)r_wc, new Vector3d()), new Vector3d());
        Vector3d pj_wc = rv_wc.sub((Vector3dc)n_wc.mul(n_wc.dot((Vector3dc)rv_wc), new Vector3d()), new Vector3d());
        if (pj_wc.lengthSquared() < 1.0E-12 || rv_wc.lengthSquared() < 1.0E-12) {
            return null;
        }
        Vector3d lift_d_wc = legacy ? n_wc : MathUtils.tangent((Vector3dc)n_wc, (Vector3dc)rv_wc).normalize();
        Vector3d pj_d_wc = pj_wc.normalize(new Vector3d());
        double angle = pj_d_wc.angle((Vector3dc)rv_wc) * -Math.signum(n_wc.dot((Vector3dc)rv_wc));
        Vector3d drag_d_wc = new Vector3d((Vector3dc)rv_wc).mul(-1.0).normalize();
        double s2a = Math.sin(2.0 * angle);
        double lift_scale = MathUtils.clamp((double)(lift * s2a * pj_wc.lengthSquared()), (double)1.0E12);
        Vector3d lift_wc = lift_d_wc.mul(lift_scale, new Vector3d());
        double c2a = 1.0 - Math.cos(2.0 * angle);
        double drag_scale = MathUtils.clamp((double)(drag * c2a * rv_wc.lengthSquared()), (double)1.0E12);
        Vector3d drag_wc = drag_d_wc.mul(drag_scale, new Vector3d());
        Vector3d combine_wc = lift_wc.add((Vector3dc)drag_wc, new Vector3d());
        Vector3d torque_wc = r_wc.cross((Vector3dc)combine_wc, new Vector3d());
        ship.applyInvariantForce((Vector3dc)combine_wc);
        ship.applyInvariantTorque((Vector3dc)torque_wc);
        return new Vector3dc[]{combine_wc, torque_wc};
    }

    private static /* synthetic */ void lambda$kinematicMotorTickControls$0(Vector3dc p_t, Quaterniondc q_t, PhysShipImpl impl) {
        impl.setEnableKinematicVelocity(true);
        impl.setStatic(true);
        impl.setPoseVel(new PoseVel(p_t, q_t, (Vector3dc)new Vector3d(), (Vector3dc)new Vector3d()));
    }
}
