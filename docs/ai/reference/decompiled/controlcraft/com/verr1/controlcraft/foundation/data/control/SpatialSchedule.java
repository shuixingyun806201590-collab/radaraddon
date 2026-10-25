/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.foundation.data.control;

import com.verr1.controlcraft.content.gui.layouts.api.ISerializableSchedule;
import com.verr1.controlcraft.foundation.data.control.PID;
import com.verr1.controlcraft.foundation.vsapi.PhysShipWrapper;
import com.verr1.controlcraft.utils.InputChecker;
import com.verr1.controlcraft.utils.VSMathUtils;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public class SpatialSchedule
implements ISerializableSchedule {
    protected Quaterniondc q_tar = new Quaterniond();
    protected Vector3dc p_tar = new Vector3d();
    protected Quaterniondc q_err_prev = new Quaterniond();
    protected Quaterniondc q_err = new Quaterniond();
    protected Quaterniondc q_curr = new Quaterniond();
    protected Vector3dc p_err_prev = new Vector3d();
    protected Vector3dc p_err = new Vector3d();
    protected Vector3dc p_int = new Vector3d();
    protected Vector3dc p_curr = new Vector3d();
    protected double pp = 18.0;
    protected double dp = 12.0;
    protected double pq = 25.0;
    protected double dq = 8.0;
    protected double ip = 0.0;
    protected double iq = 0.0;
    protected double mass;
    protected double inertia;
    protected double scale;
    protected double ts = 0.01667;
    protected double MAX_INTEGRAL_P = 10.0;
    protected double MAX_INTEGRAL_Q = 10.0;

    public Vector3dc calcControlForce() {
        Vector3d accel_p = new Vector3d(this.p_err).mul(this.pp);
        Vector3d accel_d = new Vector3d(this.p_err).sub(this.p_err_prev, new Vector3d()).mul(this.dp / this.ts);
        Vector3d accel_i = new Vector3d(0.0, this.p_int.y(), 0.0).mul(this.ip);
        Vector3d force_pid = new Vector3d((Vector3dc)accel_p).add((Vector3dc)accel_d).add((Vector3dc)accel_i).add((Vector3dc)new Vector3d(0.0, 10.0, 0.0)).mul(this.mass * Math.pow(this.scale, 3.0));
        return force_pid;
    }

    public Vector3dc calcControlTorque() {
        Quaterniond q_d = new Quaterniond(this.q_err).conjugate().mul(this.q_err_prev);
        double sign = this.q_err.w() < 0.0 ? -1.0 : 1.0;
        Vector3d accel_p = new Vector3d(this.q_err.x(), this.q_err.y(), this.q_err.z()).mul(sign * this.pq);
        Vector3d accel_d = new Vector3d(q_d.x(), q_d.y(), q_d.z()).mul(-2.0 / this.ts).mul(this.dq);
        Vector3d torque_pd = new Vector3d((Vector3dc)accel_p).add((Vector3dc)accel_d).mul(this.inertia * Math.pow(this.scale, 5.0));
        return torque_pd;
    }

    public void overridePhysics(PhysShipWrapper ship) {
        this.mass = ship.getMass();
        this.inertia = ship.getMomentOfInertia().m00();
        int id = ship.getTransform().getShipToWorldScaling().minComponent();
        this.scale = 1.0;
        this.q_curr = ship.getTransform().getShipToWorldRotation();
        this.p_curr = ship.getTransform().getPositionInWorld();
        this.q_err_prev = new Quaterniond(this.q_err);
        this.p_err_prev = new Vector3d(this.p_err);
        this.p_err = new Vector3d(this.p_tar).sub(this.p_curr, new Vector3d());
        this.q_err = new Quaterniond(this.q_tar).mul((Quaterniondc)new Quaterniond(this.q_curr).conjugate());
        this.p_int = VSMathUtils.clamp(this.p_int.add((Vector3dc)new Vector3d(this.p_err).mul(this.ts), new Vector3d()), this.MAX_INTEGRAL_P);
    }

    public void overrideTarget(Quaterniondc q_tar, Vector3dc p_tar) {
        this.q_tar = q_tar;
        this.p_tar = p_tar;
        this.q_curr = q_tar;
        this.p_curr = p_tar;
    }

    public SpatialSchedule setPq(double pq) {
        this.pq = InputChecker.clampPIDInput(pq);
        return this;
    }

    public SpatialSchedule setDq(double dq) {
        this.dq = InputChecker.clampPIDInput(dq);
        return this;
    }

    public SpatialSchedule setIq(double iq) {
        this.iq = InputChecker.clampPIDInput(iq);
        return this;
    }

    public SpatialSchedule setMAX_INTEGRAL_P(double MAX_INTEGRAL_P) {
        this.MAX_INTEGRAL_P = MAX_INTEGRAL_P;
        return this;
    }

    public SpatialSchedule setMAX_INTEGRAL_Q(double MAX_INTEGRAL_Q) {
        this.MAX_INTEGRAL_Q = MAX_INTEGRAL_Q;
        return this;
    }

    public double getIp() {
        return this.ip;
    }

    public SpatialSchedule setIp(double ip) {
        this.ip = InputChecker.clampPIDInput(ip);
        return this;
    }

    public double getDp() {
        return this.dp;
    }

    public SpatialSchedule setDp(double dp) {
        this.dp = InputChecker.clampPIDInput(dp);
        return this;
    }

    public double getPp() {
        return this.pp;
    }

    public SpatialSchedule setPp(double pp) {
        this.pp = InputChecker.clampPIDInput(pp);
        return this;
    }

    public SpatialSchedule withQPID(double p, double i, double d, double MAX_INTEGRAL) {
        this.setPq(p);
        this.setIq(i);
        this.setDq(d);
        this.MAX_INTEGRAL_Q = MAX_INTEGRAL;
        return this;
    }

    public SpatialSchedule withPPID(double p, double i, double d, double MAX_INTEGRAL) {
        this.setPp(p);
        this.setIp(i);
        this.setDp(d);
        this.MAX_INTEGRAL_P = MAX_INTEGRAL;
        return this;
    }

    @Override
    public PID QPID() {
        return new PID(this.pq, this.iq, this.dq);
    }

    @Override
    public PID PPID() {
        return new PID(this.pp, this.ip, this.dp);
    }

    @Override
    public void QPID(PID pid) {
        this.setPq(pid.p());
        this.setIq(pid.i());
        this.setDq(pid.d());
    }

    @Override
    public void PPID(PID pid) {
        this.setPp(pid.p());
        this.setIp(pid.i());
        this.setDp(pid.d());
    }
}

