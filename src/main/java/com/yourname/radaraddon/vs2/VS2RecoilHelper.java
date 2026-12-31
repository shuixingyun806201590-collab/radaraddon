package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

/**
 * VS2 后坐力辅助类 —— 通过反射给 VS2 Ship 施加反冲力。
 * 优先尝试 applyInvariantImpulse（冲量，物理引擎自动按质量处理），
 * 回退到 applyInvariantVel / setVelocity / applyImpulse 兼容不同版本。
 */
public class VS2RecoilHelper {
    private static Class<?> vector3dClass;
    private static Constructor<?> vector3dCtor;

    static {
        try {
            vector3dClass = Class.forName("org.joml.Vector3d");
            vector3dCtor = vector3dClass.getConstructor(double.class, double.class, double.class);
        } catch (Exception e) {
            System.err.println("[VS2Recoil] JOML Vector3d not found: " + e.getMessage());
        }
    }

    public static void applyRecoil(Object ship, Vec3 recoil) {
        applyRecoil(ship, recoil, true);
    }

    /** 压测/推力高频路径：静默；返回是否真正施加成功 */
    public static boolean applyRecoilQuiet(Object ship, Vec3 recoil) {
        return applyRecoil(ship, recoil, false);
    }

    private static boolean applyRecoil(Object ship, Vec3 recoil, boolean log) {
        if (ship == null || recoil == null || !Double.isFinite(recoil.x) || !Double.isFinite(recoil.y)
                || !Double.isFinite(recoil.z) || recoil.lengthSqr() < 1.0e-18) {
            return false;
        }
        long shipId = VS2ReflectionHelper.getShipId(ship);
        GiantBuoyancy.shock(shipId);
        if (!ShipQosManager.ensureAwakeForControl(shipId)) return false;
        if (ShipQosManager.shouldBlockForces(shipId)) return false;

        double mass = VS2ReflectionHelper.getMass(ship);
        if (!Double.isFinite(mass) || mass < 1.0) mass = 1000.0;
        // 冲量 = Δv × 质量
        Vec3 impulse = recoil.scale(mass);

        boolean applied = tryApplyInvariantImpulse(ship, impulse);
        if (applied) {
            if (log) System.out.println("[VS2Recoil] applyInvariantImpulse OK, mass=" + mass + " impulse=" + impulse);
            return true;
        }

        applied = tryApplyImpulse(ship, impulse);
        if (applied) {
            if (log) System.out.println("[VS2Recoil] applyImpulse OK, mass=" + mass + " impulse=" + impulse);
            return true;
        }

        applied = tryApplyInvariantVel(ship, recoil);
        if (applied) {
            if (log) System.out.println("[VS2Recoil] applyInvariantVel OK, recoil=" + recoil);
            return true;
        }

        applied = trySetVelocity(ship, recoil);
        if (applied) {
            if (log) System.out.println("[VS2Recoil] setVelocity OK, recoil=" + recoil);
            return true;
        }

        applied = tryApplyInvariantVelRaw(ship, recoil);
        if (applied) {
            if (log) System.out.println("[VS2Recoil] applyInvariantVel(raw) OK, recoil=" + recoil);
            return true;
        }

        if (log) System.err.println("[VS2Recoil] Failed to apply recoil to ship, no applicable method found");
        return false;
    }

    // ---------- 冲量 API（优先） ----------

    private static boolean tryApplyInvariantImpulse(Object ship, Vec3 impulse) {
        if (vector3dClass == null || vector3dCtor == null) return false;
        try {
            Object vec = vector3dCtor.newInstance(impulse.x, impulse.y, impulse.z);
            // 尝试 1 参数：applyInvariantImpulse(Vector3dc)
            Method m = findMethod(ship.getClass(), "applyInvariantImpulse", new Class[]{vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vec);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyInvariantImpulse 1-arg failed: " + e.getMessage());
        }
        // 尝试 2 参数：applyInvariantImpulse(Vector3dc impulse, Vector3dc pos)
        try {
            Object vecImpulse = vector3dCtor.newInstance(impulse.x, impulse.y, impulse.z);
            Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
            if (shipPos == null) shipPos = Vec3.ZERO;
            Object vecPos = vector3dCtor.newInstance(shipPos.x, shipPos.y, shipPos.z);
            Method m = findMethod(ship.getClass(), "applyInvariantImpulse",
                    new Class[]{vector3dClass, vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vecImpulse, vecPos);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyInvariantImpulse 2-arg failed: " + e.getMessage());
        }
        return false;
    }

    private static boolean tryApplyImpulse(Object ship, Vec3 impulse) {
        if (vector3dClass == null || vector3dCtor == null) return false;
        try {
            Object vec = vector3dCtor.newInstance(impulse.x, impulse.y, impulse.z);
            // 尝试 1 参数：applyImpulse(Vector3dc)
            Method m = findMethod(ship.getClass(), "applyImpulse", new Class[]{vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vec);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyImpulse 1-arg failed: " + e.getMessage());
        }
        // 尝试 2 参数：applyImpulse(Vector3dc impulse, Vector3dc pos)
        try {
            Object vecImpulse = vector3dCtor.newInstance(impulse.x, impulse.y, impulse.z);
            Vec3 shipPos = VS2ReflectionHelper.getShipPos(ship);
            if (shipPos == null) shipPos = Vec3.ZERO;
            Object vecPos = vector3dCtor.newInstance(shipPos.x, shipPos.y, shipPos.z);
            Method m = findMethod(ship.getClass(), "applyImpulse",
                    new Class[]{vector3dClass, vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vecImpulse, vecPos);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyImpulse 2-arg failed: " + e.getMessage());
        }
        return false;
    }

    // ---------- 速度 API（回退） ----------

    private static boolean tryApplyInvariantVel(Object ship, Vec3 recoil) {
        if (vector3dClass == null || vector3dCtor == null) return false;
        try {
            Object vec = vector3dCtor.newInstance(recoil.x, recoil.y, recoil.z);
            Method m = findMethod(ship.getClass(), "applyInvariantVel", new Class[]{vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vec);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyInvariantVel vec failed: " + e.getMessage());
        }
        return false;
    }

    private static boolean trySetVelocity(Object ship, Vec3 recoil) {
        Vec3 current = VS2ReflectionHelper.getShipVelocity(ship);
        if (current == null) current = Vec3.ZERO;
        Vec3 newVel = current.add(recoil);

        if (vector3dClass == null || vector3dCtor == null) return false;
        try {
            Object vec = vector3dCtor.newInstance(newVel.x, newVel.y, newVel.z);
            Method m = findMethod(ship.getClass(), "setVelocity", new Class[]{vector3dClass});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, vec);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] setVelocity failed: " + e.getMessage());
        }
        return false;
    }

    private static boolean tryApplyInvariantVelRaw(Object ship, Vec3 recoil) {
        try {
            Method m = findMethod(ship.getClass(), "applyInvariantVel",
                    new Class[]{double.class, double.class, double.class});
            if (m != null) {
                m.setAccessible(true);
                m.invoke(ship, recoil.x, recoil.y, recoil.z);
                return true;
            }
        } catch (Exception e) {
            System.out.println("[VS2Recoil] applyInvariantVel raw failed: " + e.getMessage());
        }
        return false;
    }

    // ---------- 反射工具 ----------

    /**
     * 使用 getMethods() 搜索 public 方法，包括接口继承的方法。
     * 之前 getDeclaredMethods() 只能搜到当前类声明的方法，无法搜到接口 default 方法。
     */
    private static Method findMethod(Class<?> clazz, String name, Class<?>[] paramTypes) {
        while (clazz != null) {
            for (Method m : clazz.getMethods()) {
                if (m.getName().equals(name) && matchParams(m.getParameterTypes(), paramTypes)) {
                    return m;
                }
            }
            clazz = clazz.getSuperclass();
        }
        return null;
    }

    /**
     * actual = 方法实际参数类型，expected = 我们想传入的参数类型。
     * 要求 expected[i] 可以赋值给 actual[i]（即 actual 是 expected 的父类/接口）。
     */
    private static boolean matchParams(Class<?>[] actual, Class<?>[] expected) {
        if (actual.length != expected.length) return false;
        for (int i = 0; i < actual.length; i++) {
            if (!actual[i].isAssignableFrom(expected[i])) return false;
        }
        return true;
    }
}
