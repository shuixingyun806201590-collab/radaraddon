/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.LoadedServerShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 */
package com.verr1.controlcraft.foundation.executor.executables;

import com.verr1.controlcraft.content.valkyrienskies.attachments.QueueForceInducer;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.executor.executables.IntervalExecutable;
import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.controlcraft.utils.VSGetterUtils;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.ServerShip;

public class ShipQPNavigationSchedule
extends IntervalExecutable {
    protected WorldBlockPos shipPos;
    protected Quaterniondc q_tar = new Quaterniond();
    protected Vector3dc p_tar = new Vector3d();
    protected Quaterniondc q_err_prev = new Quaterniond();
    protected Quaterniondc q_err = new Quaterniond();
    protected Quaterniondc q_curr = new Quaterniond();
    protected Vector3dc p_err_prev = new Vector3d();
    protected Vector3dc p_err = new Vector3d();
    protected Vector3dc p_int = new Vector3d();
    protected Vector3dc p_curr = new Vector3d();
    protected double p = 12.0;
    protected double d = 12.0;
    protected double i = 1.0;
    protected double mass;
    protected double inertia;
    protected double scale;
    protected double ts = 0.05;
    protected double MAX_INTEGRAL = 10.0;

    public ShipQPNavigationSchedule(WorldBlockPos levelPos, Quaterniond quaterniond, Vector3d vector3d, int timeBeforeExpired) {
        super(() -> {}, 1, timeBeforeExpired * 20);
        this.shipPos = levelPos;
        this.q_tar = quaterniond;
        this.p_tar = vector3d;
    }

    public ShipQPNavigationSchedule setPID(double p, double i, double d, double MAX_INTEGRAL) {
        this.p = p;
        this.i = i;
        this.d = d;
        this.MAX_INTEGRAL = MAX_INTEGRAL;
        return this;
    }

    public Vector3dc calcControlForce() {
        Vector3d accel_p = new Vector3d(this.p_err).mul(this.p);
        Vector3d accel_d = new Vector3d(this.p_err).sub(this.p_err_prev, new Vector3d()).mul(this.d / this.ts);
        Vector3d accel_i = new Vector3d(0.0, this.p_int.y(), 0.0).mul(this.i);
        return new Vector3d((Vector3dc)accel_p).add((Vector3dc)accel_d).add((Vector3dc)accel_i).add((Vector3dc)new Vector3d(0.0, 10.0, 0.0)).mul(this.mass * Math.pow(this.scale, 3.0));
    }

    public Vector3dc calcControlTorque() {
        Quaterniond q_d = new Quaterniond(this.q_err).conjugate().mul(this.q_err_prev);
        double sign = this.q_err.w() > 0.0 ? 1.0 : -1.0;
        Vector3d accel_p = new Vector3d(this.q_err.x(), this.q_err.y(), this.q_err.z()).mul(sign * this.p);
        Vector3d accel_d = new Vector3d(q_d.x(), q_d.y(), q_d.z()).mul(-2.0 / this.ts).mul(this.d);
        return new Vector3d((Vector3dc)accel_p).add((Vector3dc)accel_d).mul(this.inertia * Math.pow(this.scale, 5.0));
    }

    @Override
    public void onRemove() {
        this.onExpired();
    }

    public void onExpired() {
    }

    @Override
    public void run() {
        LoadedServerShip ship = VSGetterUtils.getLoadedServerShip(this.shipPos).orElse(null);
        if (ship == null) {
            return;
        }
        QueueForceInducer qfi = QueueForceInducer.getOrCreate((ServerShip)ship);
        this.mass = ship.getInertiaData().getMass();
        this.inertia = ship.getInertiaData().getMomentOfInertiaTensor().m00();
        int id = ship.getTransform().getShipToWorldScaling().minComponent();
        this.scale = ship.getTransform().getShipToWorldScaling().get(id);
        this.q_curr = ship.getTransform().getShipToWorldRotation();
        this.p_curr = ship.getTransform().getPositionInWorld();
        this.q_err_prev = new Quaterniond(this.q_err);
        this.p_err_prev = new Vector3d(this.p_err);
        this.p_err = new Vector3d(this.p_tar).sub(this.p_curr, new Vector3d());
        this.q_err = new Quaterniond(this.q_tar).mul((Quaterniondc)new Quaterniond(this.q_curr).conjugate());
        this.p_int = MathUtils.clamp((Vector3dc)this.p_int.add((Vector3dc)new Vector3d(this.p_err).mul(this.ts), new Vector3d()), this.MAX_INTEGRAL);
        Vector3dc force = this.calcControlForce();
        Vector3dc torque = this.calcControlTorque();
        qfi.applyInvariantTorque(torque);
        qfi.applyInvariantForce(force);
    }
}

