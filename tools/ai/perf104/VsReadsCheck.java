package com.yourname.radaraddon.vs2;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Map;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import static com.yourname.radaraddon.vs2.VS2ReflectionHelper.*;

/** Run with -ea [before|after], real VS core API and joml-primitives before the Ship compile stub. */
public final class VsReadsCheck {
    private static boolean after;

    private static Field field(String name) throws Exception {
        Field f = VS2ReflectionHelper.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    // Substitute other API signatures only after exercising the real Ship interface and production init.
    private static void bind(Class<?> type, boolean direct) throws Exception {
        Method id = type.getMethod("getId"), velocity = type.getMethod("getVelocity");
        field("m_getId").set(null, id);
        field("m_getVelocity").set(null, velocity);
        if (after) {
            Method bind = VS2ReflectionHelper.class.getDeclaredMethod("bindShipGetters");
            bind.setAccessible(true);
            bind.invoke(null);
            assert direct == field("directShipId").getBoolean(null);
            assert direct == (field("velocityGetter").get(null) != null);
        }
    }

    public static final class AlternateVector extends Vector3d {
        public double x = 11; // field takes precedence over the inherited coordinate
    }

    public static final class LegacyId {
        public long toLong() { return 401; }
    }

    public static final class LegacyVector {
        public double x = 3;
        public double y() { return 4; }
        public int z = 5;
    }

    public static final class Legacy {
        Object id = new LegacyId();
        public Object getId() { return id; }
        public LegacyVector getVelocity() { return new LegacyVector(); }
    }

    // Compiled with the project's Ship stub, then exercised through the installed API.
    public static final class Mutable implements org.valkyrienskies.core.api.ships.Ship {
        long id = 317;
        Vector3dc v = new Vector3d(1, 2, -3);
        public long getId() { return id; }
        public Vector3dc getVelocity() { return v; }
    }

    public static void main(String[] args) throws Exception {
        if (!VsReadsCheck.class.desiredAssertionStatus()) throw new AssertionError("use -ea");
        if (args[0].equals("missing")) {
            assert !isVS2Present();
            assert getShipId(new Object()) == -1 && getShipVelocity(new Object()) == Vec3.ZERO;
            System.out.println("PASS no VS on classpath");
            return;
        }
        after = args[0].equals("after");
        assert after || args[0].equals("before");
        assert isVS2Present();
        Class<?> api = Class.forName("org.valkyrienskies.core.api.ships.Ship");
        if (after) {
            assert field("directShipId").getBoolean(null);
            assert field("velocityGetter").get(null) != null;
        }
        Mutable state = new Mutable();
        int[] calls = new int[2];
        Object ship = Proxy.newProxyInstance(api.getClassLoader(), new Class<?>[]{api}, (p,m,a) -> {
            if ("getId".equals(m.getName())) {
                calls[0]++;
                if (state.id < 0) throw new IllegalStateException();
                return state.id;
            }
            if ("getVelocity".equals(m.getName())) {
                calls[1]++;
                if (state.id < 0) throw new IllegalStateException();
                return state.v;
            }
            throw new AssertionError(m);
        });
        assert getShipId(ship) == 317;
        Vec3 first = getShipVelocity(ship);
        ((Vector3d) state.v).set(-1, 0, 7);
        assert first.equals(new Vec3(1, 2, -3)) && getShipVelocity(ship).equals(new Vec3(-1, 0, 7));
        ClassValue<?> table = (ClassValue<?>) field("NUM_ACCESS").get(null);
        assert ((Map<?,?>) table.get(Vector3d.class)).isEmpty() == after;
        Vec3 overridden = new Vec3(10, 20, 30);
        KinematicShipVelocity.put(317, overridden);
        assert getShipVelocity(ship) == overridden && calls[1] == 2;
        state.id = 318;
        assert getShipVelocity(ship).equals(new Vec3(-1, 0, 7)) && calls[1] == 3;
        state.id = 317;
        KinematicShipVelocity.remove(317);
        state.v = new AlternateVector();
        assert getShipVelocity(ship).equals(new Vec3(11, 0, 0));
        state.v = null;
        assert getShipVelocity(ship) == Vec3.ZERO;
        state.id = -1;
        assert getShipId(ship) == -1 && getShipVelocity(ship) == Vec3.ZERO;
        assert calls[0] == 4 && calls[1] == 6; // no retry of a failing target
        assert getShipId(null) == -1 && getShipVelocity(null) == Vec3.ZERO;
        assert getShipId(new Object()) == -1 && getShipVelocity(new Object()) == Vec3.ZERO;
        bind(Legacy.class, false);
        Legacy legacy = new Legacy();
        assert getShipId(legacy) == 401 && getShipVelocity(legacy).equals(new Vec3(3, 4, 5));
        legacy.id = Integer.valueOf(402);
        assert getShipId(legacy) == 402;
        legacy.id = "Ship(403)";
        assert getShipId(legacy) == 403;
        bind(api, true);
        field("present").set(null, false);
        assert getShipId(new Mutable()) == -1 && getShipVelocity(new Mutable()) == Vec3.ZERO;
        field("present").set(null, true);
        System.out.println("PASS " + args[0] + " real API proxy, mutable vector, kinematic, errors, alternate and legacy");
        measure(false);
        measure(true);
    }

    // Mutable test target avoids Proxy boxing. Keep results live to account for the returned Vec3.
    private static final Vec3[] ring = new Vec3[64];
    private static void measure(boolean velocity) {
        ThreadMXBean bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        assert bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled();
        long tid = Thread.currentThread().getId();
        Mutable ship = new Mutable();
        Vector3d v = (Vector3d) ship.v;
        int n = 500_000;
        long[] nanos = new long[7], bytes = new long[7];
        for (int round = -5; round < nanos.length; round++) {
            long sum = 0, allocated = bean.getThreadAllocatedBytes(tid), start = System.nanoTime();
            for (int i = 0; i < n; i++) {
                if (velocity) {
                    v.x = i + 317;
                    Vec3 out = getShipVelocity(ship);
                    ring[i & 63] = out;
                    sum += (long) out.x;
                } else {
                    ship.id = i + 317;
                    sum += getShipId(ship);
                }
            }
            long duration = System.nanoTime() - start;
            long used = bean.getThreadAllocatedBytes(tid) - allocated;
            assert sum == (n - 1L + 634) * n / 2;
            if (round >= 0) { nanos[round] = duration; bytes[round] = used; }
        }
        Arrays.sort(nanos);
        Arrays.sort(bytes);
        System.out.printf("%s median of 7 x %d: %.2f ns/read, %.2f bytes/read%n",
                velocity ? "velocity" : "id", n, nanos[3] / (double)n, bytes[3] / (double)n);
    }
}
