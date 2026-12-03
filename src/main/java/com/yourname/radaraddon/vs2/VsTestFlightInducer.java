package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.testflight.TestFlightMath;
import java.lang.reflect.Method;
import java.util.concurrent.ConcurrentHashMap;
import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3dc;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/**
 * Explicit, temporary seated-player test control. The game thread publishes one immutable target;
 * VS applies forces at its own physics rate. Nothing teleports, freezes, or writes a ship's pose/velocity.
 * A missing heartbeat or unreadable physical state releases both this controller and its CC force gate.
 * All state is transient: loading a saved ship must never resume a test or suppress native controls.
 */
public final class VsTestFlightInducer implements ShipForcesInducer {
    static final long LEASE_NANOS = 1_000_000_000L;
    private static final ConcurrentHashMap<Long, VsTestFlightInducer> ACTIVE = new ConcurrentHashMap<>();
    private transient volatile VsTestFlightTarget target;
    private transient volatile String failure = "";
    private transient long shipId;
    private transient long ownerToken;

    static {
        VsPhysics.onShipDeleting(ship -> revoke(VsPhysics.shipId(ship), "船体已卸除"));
        VsPhysics.onShipPooled(id -> revoke(id, "船体已回收"));
    }

    public VsTestFlightInducer() {}

    @Nullable
    static VsTestFlightInducer getOrCreate(@Nullable Object ship) {
        Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
        if (!(loaded instanceof LoadedServerShip s)) return null;
        try {
            VsTestFlightInducer found = s.getAttachment(VsTestFlightInducer.class);
            if (found != null) return found;
            VsTestFlightInducer created = new VsTestFlightInducer();
            s.setAttachment(VsTestFlightInducer.class, created);
            return created;
        } catch (RuntimeException | LinkageError e) {
            RadarAddonMod.LOGGER.warn("[RadarFly] cannot attach test controller to ship {}", VsPhysics.shipId(ship), e);
            return null;
        }
    }

    @Nullable
    static VsTestFlightInducer peek(@Nullable Object ship) {
        Object loaded = ship == null ? null : VS2ReflectionHelper.asLoadedServerShip(ship);
        if (!(loaded instanceof LoadedServerShip s)) return null;
        try {
            return s.getAttachment(VsTestFlightInducer.class);
        } catch (RuntimeException | LinkageError e) {
            RadarAddonMod.LOGGER.warn("[RadarFly] cannot read test controller on ship {}", VsPhysics.shipId(ship), e);
            return null;
        }
    }

    /** Server thread only. A retired/expired token can never start again; a new explicit command gets a new token. */
    synchronized boolean command(long id, long token, Vec3 velocity, Quaterniondc attitude, @Nullable Vec3 hold) {
        long now = System.nanoTime();
        if (id <= 0 || token <= 0 || velocity == null || attitude == null
                || !TestFlightMath.finite(velocity.x, velocity.y, velocity.z)
                || TestFlightMath.norm(velocity.x, velocity.y, velocity.z) > 1000.000001
                || (hold != null && !TestFlightMath.finite(hold.x, hold.y, hold.z))) return false;
        double[] q = TestFlightMath.normalizeQuaternion(new double[]{attitude.x(), attitude.y(), attitude.z(), attitude.w()});
        if (q == null) return false;
        if (token < ownerToken) return false;
        if (ownerToken == token && (target == null || !target.fresh(now))) {
            fail(token, "控制心跳已失效，请重新执行 /radar_fly on", null);
            return false;
        }
        if (ownerToken != token && target != null && target.fresh(now)) return false;
        VsTestFlightInducer other = ACTIVE.putIfAbsent(id, this);
        if (other != null && other != this) {
            if (other.isActiveAt(now) || !ACTIVE.replace(id, other, this)) return false;
        }
        shipId = id;
        ownerToken = token;
        failure = "";
        target = new VsTestFlightTarget(token, now + LEASE_NANOS, velocity.x, velocity.y, velocity.z,
                q[0], q[1], q[2], q[3], hold != null,
                hold == null ? 0 : hold.x, hold == null ? 0 : hold.y, hold == null ? 0 : hold.z);
        return true;
    }

    synchronized boolean stop(long token) {
        if (ownerToken != token) return false;
        boolean was = target != null;
        target = null;
        ACTIVE.remove(shipId, this);
        return was;
    }

    String error(long token) {
        if (ownerToken != token) return "此船已有其他测试驾驶员";
        VsTestFlightTarget t = target;
        if (t != null && !t.fresh(System.nanoTime())) return "控制心跳已超时";
        return failure == null ? "" : failure;
    }

    private boolean isActiveAt(long now) {
        VsTestFlightTarget t = target;
        return t != null && t.fresh(now);
    }

    /** Read by ControlCraft on the physics thread: only this explicit lease can mute native forces. */
    static boolean active(long id) {
        VsTestFlightInducer controller = ACTIVE.get(id);
        return controller != null && controller.isActiveAt(System.nanoTime());
    }

    static void clear() {
        for (VsTestFlightInducer controller : ACTIVE.values()) controller.revoke("服务器已停止");
        ACTIVE.clear();
    }

    private static void revoke(long id, String reason) {
        VsTestFlightInducer controller = ACTIVE.get(id);
        if (controller != null) controller.revoke(reason);
    }

    private synchronized void revoke(String reason) { fail(ownerToken, reason, null); }

    private synchronized void fail(long token, String reason, @Nullable Throwable error) {
        if (ownerToken != token) return;
        boolean was = target != null;
        failure = reason;
        target = null;
        ACTIVE.remove(shipId, this);
        if (was && error != null) RadarAddonMod.LOGGER.warn("[RadarFly] stopped ship {}: {}", shipId, reason, error);
        else if (was) RadarAddonMod.LOGGER.warn("[RadarFly] stopped ship {}: {}", shipId, reason);
    }

    @Override
    public void applyForces(PhysShip ship) {
        VsTestFlightTarget t = target;
        if (t == null) return;
        if (!t.fresh(System.nanoTime())) { fail(t.token(), "控制心跳已超时", null); return; }
        if (ship == null) { fail(t.token(), "VS 物理船体不可用", null); return; }
        try {
            if (ship.isStatic()) { fail(t.token(), "船体被固定或运动学控制器锁定，请先解除固定", null); return; }
            if (ShipQosManager.shouldBlockForces(shipId) || VsPhysics.isStaticHeld(shipId)) {
                fail(t.token(), "船体已被冻结或隔离", null); return;
            }
            var transform = ship.getTransform();
            Quaterniondc orientation = transform == null ? null : transform.getShipToWorldRotation();
            Vector3dc position = transform == null ? null : transform.getPositionInWorld();
            Vector3dc[] motion = VsWheelInducer.kinematics(ship);
            VsTestFlightInertia body = inertia(ship);
            double mass = body == null ? Double.NaN : body.mass();
            if (orientation == null || position == null || motion == null || motion.length < 2
                    || motion[0] == null || motion[1] == null || !(mass > 0) || !Double.isFinite(mass)
                    || !TestFlightMath.finite(position.x(), position.y(), position.z())) {
                fail(t.token(), "无法读取真实质量、位姿或速度，已退出测试控制", null); return;
            }
            double[] q = {orientation.x(), orientation.y(), orientation.z(), orientation.w()};
            Vector3dc v = motion[0], w = motion[1];
            double[] velocity = t.holding()
                    ? TestFlightMath.hoverVelocity(position.x(), position.y(), position.z(), t.hx(), t.hy(), t.hz())
                    : new double[]{t.vx(), t.vy(), t.vz()};
            if (velocity == null) { fail(t.token(), "悬停位置无效", null); return; }
            double[] acceleration = TestFlightMath.acceleration(velocity[0], velocity[1], velocity[2], v.x(), v.y(), v.z());
            double[] alpha = TestFlightMath.angularAcceleration(t.attitude(), q, w.x(), w.y(), w.z());
            double[] torque = TestFlightMath.torque(q, body == null ? null : body.tensor(), alpha);
            if (acceleration == null || torque == null) {
                fail(t.token(), "速度或转动惯量无效，已退出测试控制", null); return;
            }
            Vector3d force = new Vector3d(acceleration[0] * mass, acceleration[1] * mass, acceleration[2] * mass);
            if (!TestFlightMath.finite(force.x(), force.y(), force.z())) {
                fail(t.token(), "测试推力超出有效范围", null); return;
            }
            // Serialize only the final two submissions with stop/publish. After off returns, no older snapshot can apply.
            synchronized (this) {
                if (target != t || !t.fresh(System.nanoTime())) return;
                ship.applyInvariantForce(force);
                ship.applyInvariantTorque(new Vector3d(torque[0], torque[1], torque[2]));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            fail(t.token(), "VS 物理接口异常，已退出测试控制（详见日志）", e);
        }
    }

    /** Body-space moment tensor, row-major. Never approximate a long thin airframe by its largest inertia. */
    @Nullable
    private static VsTestFlightInertia inertia(PhysShip ship) throws ReflectiveOperationException {
        // Real beta.10 / CC wrappers use get_inertia; some bundled cores expose getInertia instead.
        Method getter = ReflectCache.publicMethod(ship.getClass(), "get_inertia");
        if (getter == null) getter = ReflectCache.publicMethod(ship.getClass(), "getInertia");
        Object inertia = getter == null ? null : getter.invoke(ship);
        Method massGetter = inertia == null ? null : ReflectCache.publicMethod(inertia.getClass(), "getShipMass");
        if (massGetter == null && inertia != null) massGetter = ReflectCache.publicMethod(inertia.getClass(), "getMass");
        Object mass = massGetter == null ? null : massGetter.invoke(inertia);
        if (!(mass instanceof Number n) || !(n.doubleValue() > 0) || !Double.isFinite(n.doubleValue())) return null;
        Method tensor = inertia == null ? null : ReflectCache.publicMethod(inertia.getClass(), "getMomentOfInertiaTensor");
        Object value = tensor == null ? null : tensor.invoke(inertia);
        if (!(value instanceof Matrix3dc matrix)) return null;
        return new VsTestFlightInertia(n.doubleValue(), new double[]{matrix.m00(), matrix.m10(), matrix.m20(),
                matrix.m01(), matrix.m11(), matrix.m21(), matrix.m02(), matrix.m12(), matrix.m22()});
    }
}
