package com.yourname.radaraddon.blueprint;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * VMod 工具枪约束（绳/铰接/滑块/液压）以及 SchemCompat（Trackwork / Clockwork 物理轴承）拷贝。
 * 全部反射，VMod 未装时静默跳过。
 */
public final class BlueprintVModGraph {

    private BlueprintVModGraph() {}

    public static ListTag captureVEntities(ServerLevel level, Collection<Long> shipIds) {
        ListTag out = new ListTag();
        if (level == null || shipIds == null || shipIds.isEmpty()) return out;
        try {
            Object mgr = ventityManager();
            if (mgr == null) return out;
            Method getIds = mgr.getClass().getMethod("getAllVEntitiesIdOfId", long.class);
            Method getVe = mgr.getClass().getMethod("getVEntity", int.class);
            Method serialize = null;
            Set<Integer> seen = new HashSet<>();
            for (Long sid : shipIds) {
                if (sid == null || sid <= 0) continue;
                Object idsObj = getIds.invoke(mgr, sid.longValue());
                if (!(idsObj instanceof List<?> ids)) continue;
                for (Object idObj : ids) {
                    if (!(idObj instanceof Number n)) continue;
                    int id = n.intValue();
                    if (!seen.add(id)) continue;
                    Object ve = getVe.invoke(mgr, id);
                    if (ve == null) continue;
                    if (serialize == null) serialize = ve.getClass().getMethod("nbtSerialize");
                    Object tag = serialize.invoke(ve);
                    if (tag instanceof CompoundTag ct && !ct.isEmpty()) {
                        out.add(ct.copy());
                    }
                }
            }
            if (!out.isEmpty()) {
                System.out.println("[VModGraph] captured vEntities=" + out.size());
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            System.err.println("[VModGraph] capture failed: " + t.getMessage());
        }
        return out;
    }

    public static void deployVEntities(ServerLevel level, ListTag list,
                                       Map<Long, Long> oldToNew, Map<Long, Object> centers) {
        if (level == null || list == null || list.isEmpty()) return;
        try {
            Object mgr = ventityManager();
            if (mgr == null) return;
            Map<Long, Object> vmodCenters = toVmodCenterPairs(centers);
            Method copy = null;
            Method make = mgr.getClass().getMethod("makeVEntity",
                    ServerLevel.class, Class.forName("net.spaceeye.vmod.vEntityManaging.VEntity"),
                    Class.forName("kotlin.jvm.functions.Function1"));
            Method load = mgr.getClass().getMethod("loadVEntityFromTag", CompoundTag.class, Map.class);
            Object unitFn = kotlinUnitFn();
            int ok = 0;
            for (int i = 0; i < list.size(); i++) {
                CompoundTag nbt = list.getCompound(i);
                if (nbt == null || nbt.isEmpty()) continue;
                Object ve = load.invoke(mgr, nbt, Map.of());
                if (ve == null) continue;
                Object pasted = ve;
                try {
                    if (copy == null) {
                        copy = findMethod(ve.getClass(), "copyVEntity");
                    }
                    if (copy != null) {
                        Object c = copy.invoke(ve, level, oldToNew, vmodCenters);
                        if (c != null) pasted = c;
                    }
                } catch (Throwable ignored) {}
                try {
                    make.invoke(mgr, level, pasted, unitFn);
                    ok++;
                } catch (Throwable t) {
                    System.err.println("[VModGraph] makeVEntity failed: " + t.getMessage());
                }
            }
            if (ok > 0) {
                System.out.println("[VModGraph] restored vEntities=" + ok);
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            System.err.println("[VModGraph] deploy failed: " + t.getMessage());
        }
    }

    /** VMod SchemCompatObj.onCopy：Trackwork 履带 / Clockwork 物理轴承 NBT 重写。 */
    public static void onBlockCopy(ServerLevel level, BlockPos pos, BlockState state,
                                   BlockEntity be, CompoundTag tag,
                                   List<Object> ships, Map<Long, Vector3d> centers) {
        if (level == null || pos == null || tag == null || be == null) return;
        try {
            Class<?> obj = Class.forName("net.spaceeye.vmod.compat.schem.SchemCompatObj");
            Object inst = obj.getField("INSTANCE").get(null);
            Method m = obj.getMethod("onCopy",
                    ServerLevel.class, BlockPos.class, BlockState.class,
                    List.class, Map.class, BlockEntity.class, CompoundTag.class);
            m.invoke(inst, level, pos, state, ships == null ? List.of() : ships,
                    centers == null ? Map.of() : centers, be, tag);
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            System.err.println("[VModGraph] onBlockCopy: " + t.getMessage());
        }
    }

    /** VMod SchemCompatObj.onPaste：出库后对 BE 做 Trackwork/Clockwork 回调。 */
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void onBlockPaste(ServerLevel level, BlockPos pos, BlockState state,
                                    BlockEntity be, CompoundTag tag,
                                    Map<Long, Long> oldToNew, Map<Long, Object> centers) {
        if (level == null || pos == null || be == null) return;
        try {
            Class<?> obj = Class.forName("net.spaceeye.vmod.compat.schem.SchemCompatObj");
            Object inst = obj.getField("INSTANCE").get(null);
            Class<?> fn2 = Class.forName("kotlin.jvm.functions.Function2");
            Class<?> fn1 = Class.forName("kotlin.jvm.functions.Function1");
            Method m = obj.getMethod("onPaste",
                    ServerLevel.class, Map.class, Map.class, CompoundTag.class,
                    BlockPos.class, BlockState.class, fn2);
            Object nbtHook = java.lang.reflect.Proxy.newProxyInstance(
                    fn2.getClassLoader(), new Class<?>[]{fn2},
                    (p, method, args) -> kotlinUnit());
            Object after = m.invoke(inst, level,
                    oldToNew == null ? Map.of() : oldToNew,
                    centers == null ? Map.of() : centers,
                    tag == null ? new CompoundTag() : tag,
                    pos, state, nbtHook);
            if (after != null && fn1.isInstance(after)) {
                fn1.getMethod("invoke", Object.class).invoke(after, be);
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Throwable t) {
            System.err.println("[VModGraph] onBlockPaste: " + t.getMessage());
        }
    }

    private static Object ventityManager() throws Exception {
        Class<?> clz = Class.forName("net.spaceeye.vmod.vEntityManaging.VEntityManager");
        Object companion = clz.getField("Companion").get(null);
        Method get = companion.getClass().getMethod("getInstance");
        return get.invoke(companion);
    }

    private static Map<Long, Object> toVmodCenterPairs(Map<Long, Object> centers) {
        Map<Long, Object> out = new HashMap<>();
        if (centers == null) return out;
        Class<?> vmodVec;
        Constructor<?> ctor;
        try {
            vmodVec = Class.forName("net.spaceeye.vmod.utils.Vector3d");
            ctor = vmodVec.getConstructor(Vector3d.class);
        } catch (Exception e) {
            return centers;
        }
        for (Map.Entry<Long, Object> e : centers.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            Object pair = e.getValue();
            Object first = pairComponent(pair, 0, "getFirst", "component1");
            Object second = pairComponent(pair, 1, "getSecond", "component2");
            Object a = toVmodVec(ctor, first);
            Object b = toVmodVec(ctor, second);
            if (a == null || b == null) {
                out.put(e.getKey(), pair);
                continue;
            }
            Object np = makeKotlinPair(a, b);
            out.put(e.getKey(), np != null ? np : pair);
        }
        return out;
    }

    private static Object toVmodVec(Constructor<?> ctor, Object src) {
        if (src == null) return null;
        try {
            if (src instanceof Vector3d j) return ctor.newInstance(j);
            if (src.getClass().getName().equals("net.spaceeye.vmod.utils.Vector3d")) return src;
            if (src instanceof org.joml.Vector3dc dc) {
                return ctor.newInstance(new Vector3d(dc.x(), dc.y(), dc.z()));
            }
        } catch (Exception ignored) {}
        return null;
    }

    private static Object pairComponent(Object pair, int index, String... methods) {
        if (pair == null) return null;
        if (pair instanceof List<?> l && l.size() > index) return l.get(index);
        for (String n : methods) {
            try {
                Method m = pair.getClass().getMethod(n);
                return m.invoke(pair);
            } catch (Exception ignored) {}
        }
        try {
            var f = pair.getClass().getDeclaredField(index == 0 ? "first" : "second");
            f.setAccessible(true);
            return f.get(pair);
        } catch (Exception ignored) {}
        return null;
    }

    private static Object makeKotlinPair(Object a, Object b) {
        try {
            Class<?> pairClz = Class.forName("kotlin.Pair");
            return pairClz.getConstructor(Object.class, Object.class).newInstance(a, b);
        } catch (Exception e) {
            return null;
        }
    }

    private static Object kotlinUnit() {
        try {
            return Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
        } catch (Exception e) {
            return null;
        }
    }

    private static Object kotlinUnitFn() {
        try {
            Class<?> fn1 = Class.forName("kotlin.jvm.functions.Function1");
            return java.lang.reflect.Proxy.newProxyInstance(
                    fn1.getClassLoader(), new Class<?>[]{fn1},
                    (p, m, args) -> kotlinUnit());
        } catch (Exception e) {
            return null;
        }
    }

    private static Method findMethod(Class<?> clz, String name) {
        for (Class<?> c = clz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getMethods()) {
                if (name.equals(m.getName()) && m.getParameterCount() == 3) return m;
            }
        }
        return null;
    }
}
