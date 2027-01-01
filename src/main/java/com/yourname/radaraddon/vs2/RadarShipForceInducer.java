package com.yourname.radaraddon.vs2;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.joml.Vector3d;
import org.valkyrienskies.core.api.ships.LoadedServerShip;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

/**
 * VS 2.3 推力必须挂在 {@link LoadedServerShip}（{@code ShipObjectServer}）上。
 * <p>
 * 社区/源码结论（Eureka、ControlCraft、vsanchors、KubeVS、VSGameUtilsKt）：
 * <ul>
 *   <li>{@code getShipManagingPos} → {@code ShipData}，{@code saveAttachment} 只进存档 map</li>
 *   <li>{@code getShipObjectManagingPos} / {@code getLoadedShips()} → {@code ShipObjectServer.forceInducers}</li>
 *   <li>客户端/单人改速度看起来像有推力；专用服物理线程每步覆盖速度，必须在 {@link #applyForces} 里施力</li>
 * </ul>
 */
public final class RadarShipForceInducer implements ShipForcesInducer {

    /** 游戏 tick 之间保持设定值，避免 20TPS 写入、60Hz 物理只吃到 1/3。 */
    private static final long HOLD_NANOS = 100_000_000L;
    private static final AtomicBoolean LOAD_HOOKED = new AtomicBoolean();
    private static final Set<Long> SKIP_LOGGED = ConcurrentHashMap.newKeySet();

    private final transient Object lock = new Object();
    private transient double pendingFx, pendingFy, pendingFz;
    private transient double blastX, blastY, blastZ;
    private transient double pendingTx, pendingTy, pendingTz;
    private transient double holdFx, holdFy, holdFz;
    private transient double holdTx, holdTy, holdTz;
    private transient long holdExpireNanos;
    private transient boolean attachedLogged;
    private transient boolean applyLogged;

    public RadarShipForceInducer() {}

    public static void register() {
        if (!LOAD_HOOKED.compareAndSet(false, true)) return;
        try {
            Class<?> ev = Class.forName("org.valkyrienskies.core.impl.hooks.VSEvents$ShipLoadEvent");
            Object companion = ev.getField("Companion").get(null);
            Method on = companion.getClass().getMethod("on", Consumer.class);
            on.invoke(companion, (Consumer<Object>) event -> {
                try {
                    Object loaded = event.getClass().getMethod("getShip").invoke(event);
                    getOrCreate(loaded);
                    GiantTerrain.activated(loaded);
                } catch (Throwable t) {
                    System.err.println("[RadarForce] ShipLoadEvent attach failed: " + t.getMessage());
                }
            });
            System.out.println("[RadarForce] hooked VSEvents.ShipLoadEvent");
        } catch (Throwable t) {
            System.err.println("[RadarForce] ShipLoadEvent hook failed: " + t);
        }
    }

    public static boolean addForce(Object ship, double x, double y, double z) {
        RadarShipForceInducer ind = getOrCreate(ship);
        if (ind == null) return false;
        synchronized (ind.lock) {
            ind.pendingFx += x;
            ind.pendingFy += y;
            ind.pendingFz += z;
        }
        return true;
    }

    static void addBlast(Object ship, double x, double y, double z) {
        RadarShipForceInducer ind = getOrCreate(ship);
        if (ind == null) return;
        synchronized (ind.lock) {
            ind.blastX += x;
            ind.blastY += y;
            ind.blastZ += z;
        }
    }

    // Preserve the old 100 ms force integral for large hulls. Bound the resultant, not each axis.
    static double blastScale(double magnitude, double kg, double dt) {
        if (!(kg > 0 && magnitude > 0 && dt > 0) || !Double.isFinite(kg)
                || !Double.isFinite(magnitude) || !Double.isFinite(dt)) return 0;
        return Math.min(HOLD_NANOS * 1e-9, 8 * kg / magnitude) / dt;
    }

    public static boolean addTorque(Object ship, double x, double y, double z) {
        RadarShipForceInducer ind = getOrCreate(ship);
        if (ind == null) return false;
        synchronized (ind.lock) {
            ind.pendingTx += x;
            ind.pendingTy += y;
            ind.pendingTz += z;
        }
        return true;
    }

    public static RadarShipForceInducer getOrCreate(Object ship) {
        if (ship == null) return null;
        Object loaded = VS2ReflectionHelper.asLoadedServerShip(ship);
        if (loaded == null) {
            logSkip(ship);
            return null;
        }
        try {
            if (loaded instanceof LoadedServerShip serverShip) {
                RadarShipForceInducer existing = serverShip.getAttachment(RadarShipForceInducer.class);
                if (existing != null) {
                    wireIfNeeded(serverShip, existing);
                    return existing;
                }
                RadarShipForceInducer created = new RadarShipForceInducer();
                serverShip.saveAttachment(RadarShipForceInducer.class, created);
                logAttached(serverShip, created, loaded);
                return created;
            }
            return getOrCreateReflect(loaded);
        } catch (Throwable t) {
            System.err.println("[RadarForce] attach failed: " + t.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static RadarShipForceInducer getOrCreateReflect(Object ship) {
        try {
            Object existing = ship.getClass().getMethod("getAttachment", Class.class)
                    .invoke(ship, RadarShipForceInducer.class);
            if (existing instanceof RadarShipForceInducer ind) {
                wireIfNeeded(ship, ind);
                return ind;
            }
            RadarShipForceInducer created = new RadarShipForceInducer();
            ship.getClass().getMethod("saveAttachment", Class.class, Object.class)
                    .invoke(ship, RadarShipForceInducer.class, created);
            logAttached(null, created, ship);
            return created;
        } catch (Throwable t) {
            return null;
        }
    }

    private static void wireIfNeeded(Object loaded, RadarShipForceInducer ind) {
        if (ind == null || loaded == null) return;
        if (isInForceInducers(loaded, ind)) return;
        try {
            loaded.getClass().getMethod("saveAttachment", Class.class, Object.class)
                    .invoke(loaded, RadarShipForceInducer.class, ind);
            logAttached(null, ind, loaded);
        } catch (Throwable t) {
            System.err.println("[RadarForce] rewire failed: " + t.getMessage());
        }
    }

    private static boolean isInForceInducers(Object loaded, RadarShipForceInducer ind) {
        try {
            Object list = loaded.getClass().getMethod("getForceInducers").invoke(loaded);
            return list instanceof Collection<?> c && c.contains(ind);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void logAttached(LoadedServerShip typed, RadarShipForceInducer created, Object loaded) {
        if (created == null || created.attachedLogged) return;
        created.attachedLogged = true;
        long id = typed != null ? typed.getId() : VS2ReflectionHelper.getShipId(loaded);
        System.out.println("[RadarForce] ShipForcesInducer wired ship#" + id
                + " class=" + loaded.getClass().getSimpleName());
    }

    private static void logSkip(Object ship) {
        long id = VS2ReflectionHelper.getShipId(ship);
        if (!SKIP_LOGGED.add(id)) return;
        System.err.println("[RadarForce] skip " + ship.getClass().getSimpleName() + "#" + id
                + " (need LoadedServerShip / getShipObjectManagingPos)");
    }

    @Override
    public void applyForces(PhysShip physShip) {
        if (physShip == null) return;
        long now = System.nanoTime();
        double fx, fy, fz, tx, ty, tz, bx, by, bz;
        synchronized (lock) {
            boolean fresh = pendingFx != 0.0 || pendingFy != 0.0 || pendingFz != 0.0
                    || pendingTx != 0.0 || pendingTy != 0.0 || pendingTz != 0.0;
            if (fresh) {
                holdFx = pendingFx;
                holdFy = pendingFy;
                holdFz = pendingFz;
                holdTx = pendingTx;
                holdTy = pendingTy;
                holdTz = pendingTz;
                pendingFx = pendingFy = pendingFz = 0.0;
                pendingTx = pendingTy = pendingTz = 0.0;
                holdExpireNanos = now + HOLD_NANOS;
            }
            boolean held = now <= holdExpireNanos;
            if (!held && blastX == 0 && blastY == 0 && blastZ == 0) return;
            fx = held ? holdFx : 0;
            fy = held ? holdFy : 0;
            fz = held ? holdFz : 0;
            tx = held ? holdTx : 0;
            ty = held ? holdTy : 0;
            tz = held ? holdTz : 0;
            bx = blastX; by = blastY; bz = blastZ;
            blastX = blastY = blastZ = 0;
        }
        // Only the next physics step receives the blast, through the centre of mass (no angular kick).
        if (bx != 0 || by != 0 || bz != 0) {
            double scale = blastScale(Math.sqrt(bx * bx + by * by + bz * bz),
                    VsWheelInducer.massOf(physShip, 0), VsWheelInducer.physicsDt(now));
            if (scale > 0) {
                fx += bx * scale;
                fy += by * scale;
                fz += bz * scale;
            }
        }
        if (fx != 0.0 || fy != 0.0 || fz != 0.0 || tx != 0.0 || ty != 0.0 || tz != 0.0) {
            physShip.setStatic(false);
            if (!applyLogged) {
                applyLogged = true;
                System.out.println("[RadarForce] applyForces running fx=" + fx + " fy=" + fy + " fz=" + fz);
            }
        }
        if (fx != 0.0 || fy != 0.0 || fz != 0.0) {
            physShip.applyInvariantForce(new Vector3d(fx, fy, fz));
        }
        if (tx != 0.0 || ty != 0.0 || tz != 0.0) {
            physShip.applyInvariantTorque(new Vector3d(tx, ty, tz));
        }
    }
}
