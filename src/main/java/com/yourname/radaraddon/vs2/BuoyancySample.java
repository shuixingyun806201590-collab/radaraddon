package com.yourname.radaraddon.vs2;

import kotlin.jvm.functions.Function1;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.api.ships.properties.ShipTransform;

/** Runs inside the existing safety wrapper. Preserve native point-force lever arms and body-space rotations. */
final class BuoyancySample implements PhysShip, ShipForcesInducer, Function1<Long,PhysShip> {
    private final ShipForcesInducer source;
    private final GiantBuoyancy state;
    private final Vector3d v = new Vector3d(), w = new Vector3d(), force = new Vector3d(), torque = new Vector3d();
    private final Vector3d localForce = new Vector3d(), localTorque = new Vector3d();
    private final Quaterniond rotation = new Quaterniond();
    private final Vector3d[] points = new Vector3d[64];
    private int count, remaining;
    private long local, last;
    private boolean valid, modified;
    private PhysShip target;
    private Function1<? super Long,? extends PhysShip> lookup;

    BuoyancySample(ShipForcesInducer source, GiantBuoyancy state) {
        this.source = source;
        this.state = state;
    }

    ShipForcesInducer select(PhysShip ship, long step, int stride, Vector3dc vel, Vector3dc omega, Quaterniondc rot) {
        if (valid && remaining > 0 && last+1 == step && target == ship) {
            if (v.distanceSquared(vel) <= .25 && w.distanceSquared(omega) <= .0225
                    && Math.abs(rotation.dot(rot)) >= .99985) {
                remaining--;
                last = step;
                if (force.lengthSquared()>0) ship.applyInvariantForce(force);
                if (torque.lengthSquared()>0) ship.applyInvariantTorque(torque);
                if (localForce.lengthSquared()>0) ship.applyRotDependentForce(localForce);
                if (localTorque.lengthSquared()>0) ship.applyRotDependentTorque(localTorque);
                for (int i=0;i<count;i+=2) {
                    if ((local & (1L<<i)) == 0) ship.applyInvariantForceToPos(points[i],points[i+1]);
                    else ship.applyRotDependentForceToPos(points[i],points[i+1]);
                }
                GiantBuoyancy.hits.increment();
                return null;
            }
            GiantBuoyancy.changes.increment();
        }
        valid = modified = false;
        remaining = stride - 1;
        last = step;
        target = ship;
        v.set(vel); w.set(omega); rotation.set(rot);
        force.zero(); torque.zero(); localForce.zero(); localTorque.zero();
        count = 0; local = 0;
        return this;
    }

    @Override public void applyForces(PhysShip ship) { record(ship,null); }
    @Override public void applyForcesAndLookupPhysShips(PhysShip ship, Function1<? super Long,? extends PhysShip> fn) {
        record(ship,fn);
    }

    private void record(PhysShip ship, Function1<? super Long,? extends PhysShip> fn) {
        lookup = fn;
        try {
            if (fn == null) source.applyForces(this);
            else source.applyForcesAndLookupPhysShips(this,this);
            valid = modified && !state.direct(source.getClass()) && force.isFinite() && torque.isFinite() && localForce.isFinite() && localTorque.isFinite();
            if (valid) GiantBuoyancy.samples.increment();
            else if (modified && !state.direct(source.getClass())) bypass("non-finite force");
        } catch (Throwable error) {
            if (error instanceof VirtualMachineError fatal) throw fatal;
            bypass(error.toString());
            // Retry only a failed concrete-type cast before the first side effect.
            if (!modified && error instanceof ClassCastException) {
                if (fn == null) source.applyForces(ship);
                else source.applyForcesAndLookupPhysShips(ship,fn);
            }
        } finally { lookup = null; }
    }

    private void bypass(String why) { state.bypass(source.getClass(),getId(),why); }
    @Override public PhysShip invoke(Long id) {
        bypass("cross-ship lookup");
        return lookup.invoke(id);
    }

    private void point(Vector3dc f, Vector3dc pos, boolean body) {
        modified = true;
        if (count == points.length || !f.isFinite() || !pos.isFinite()) { bypass("point force"); return; }
        if (body) local |= 1L<<count;
        if (points[count] == null) {
            points[count] = new Vector3d();
            points[count+1] = new Vector3d();
        }
        points[count++].set(f);
        points[count++].set(pos);
    }

    @Override public void applyInvariantForce(Vector3dc f) { modified=true; force.add(f); target.applyInvariantForce(f); }
    @Override public void applyInvariantTorque(Vector3dc f) { modified=true; torque.add(f); target.applyInvariantTorque(f); }
    @Override public void applyRotDependentForce(Vector3dc f) { modified=true; localForce.add(f); target.applyRotDependentForce(f); }
    @Override public void applyRotDependentTorque(Vector3dc f) { modified=true; localTorque.add(f); target.applyRotDependentTorque(f); }
    @Override public void applyInvariantForceToPos(Vector3dc f, Vector3dc p) { point(f,p,false); target.applyInvariantForceToPos(f,p); }
    @Override public void applyRotDependentForceToPos(Vector3dc f, Vector3dc p) { point(f,p,true); target.applyRotDependentForceToPos(f,p); }
    @Override public long getId() { return target.getId(); }
    @Override public boolean isStatic() { return target.isStatic(); }
    @Override public ShipTransform getTransform() { return target.getTransform(); }
    @Override public double getBuoyantFactor() { return target.getBuoyantFactor(); }
    @Override public boolean getDoFluidDrag() { return target.getDoFluidDrag(); }
    @Override public boolean getEnableKinematicVelocity() { return target.getEnableKinematicVelocity(); }
    @Override public void setStatic(boolean b) { modified=true; bypass("static"); target.setStatic(b); }
    @Override public void setBuoyantFactor(double b) { modified=true; bypass("factor"); target.setBuoyantFactor(b); }
    @Override public void setDoFluidDrag(boolean b) { modified=true; bypass("drag"); target.setDoFluidDrag(b); }
    @Override public void setEnableKinematicVelocity(boolean b) { modified=true; bypass("kinematic"); target.setEnableKinematicVelocity(b); }
}
