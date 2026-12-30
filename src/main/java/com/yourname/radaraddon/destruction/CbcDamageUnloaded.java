package com.yourname.radaraddon.destruction;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * CBC's partial block damage never loads a chunk (PERF-1, spark w3zWH1LOrx 10-27: PartialBlockDamageManager.tick 1.24 % of
 * the server thread, every sample inside Level.getChunkAt → getChunkBlocking, the server thread parked on chunk loads).
 * <p>
 * CBC 5.8 keeps damage per dimension (blockDamage: dimension → BlockPos → damage) and every 20 ticks reads
 * level.getChunkAt(pos).getBlockState(pos) for each entry (5.8.2 bytecode). An entry in an unloaded chunk (a fight the
 * players flew away from, a VS hull out of range) loaded that chunk on the server thread under a one-tick ticket, so it was
 * loaded, dropped, and loaded again 20 ticks later until the entry healed, each time with a ticket's worth of propagation.
 * <p>
 * Before CBC's tick, the entries whose chunk is not loaded are lifted out of its map and put back after it. They heal at
 * CBC's rate meanwhile ({@link #HEAL} per {@link #PERIOD} ticks, 5.8.2), with no chunk read and no crack packet (no client
 * holds an unloaded chunk). When no entry is loaded, CBC's tick is skipped. Fields and value types are checked; any other
 * layout leaves CBC alone for the session. Off switch: {@code -Dradaraddon.cbcDamagePause=false}. Top-level (level tick path).
 */
public final class CbcDamageUnloaded {
    static final int HEAL = 3, PERIOD = 20;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("radaraddon.cbcDamagePause"));
    private static boolean resolved;
    private static Field damageField;
    private static Method markDirty;
    /** The map the lifted entries came from, and the entries (server thread, one CBC tick at a time). */
    private static Map<Object, Object> liftedFrom;
    private static final ArrayList<Object> LIFTED_POS = new ArrayList<>();
    private static final ArrayList<Object> LIFTED_VALUE = new ArrayList<>();
    private static final ArrayList<BlockPos> UNLOADED = new ArrayList<>();
    private static final int FOLLOW_UP_TICKS = 10, MAX_HOLDS = 512;
    // Each storage cell retains its hit tick and new crack count until the next repair boundary.
    private static final Map<ServerLevel, LinkedHashMap<BlockPos, Map.Entry<Long, Integer>>> HOLDS = new WeakHashMap<>();

    private CbcDamageUnloaded() {}

    /** Read the live crack counter immediately before one contact, including healing and other weapons. */
    static int accumulated(Object manager, ServerLevel level, BlockPos pos) {
        try {
            var damage = damageOf(manager, level);
            Object current = damage == null ? null : damage.get(pos);
            return current instanceof Number n ? Math.max(0, n.intValue()) : 0;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            off(failure.toString());
            return 0;  // charge the full plate if the external counter is unavailable
        }
    }

    static void holdRepair(ServerLevel level, BlockPos pos, int cracks) {
        if (!enabled || cracks <= 0) return;
        var held = HOLDS.get(level);
        if (held == null) {
            held = new LinkedHashMap<>();
            HOLDS.put(level, held);
        }
        held.put(new BlockPos(pos.getX(), pos.getY(), pos.getZ()), Map.entry(level.getGameTime(), cracks));
        if (held.size() > MAX_HOLDS) held.remove(held.keySet().iterator().next());
    }

    static void changed(ServerLevel level, BlockPos pos) {
        if (HOLDS.isEmpty()) return;
        var held = HOLDS.get(level);
        if (held != null) held.remove(pos);
    }

    static void unload(ServerLevel level) {
        HOLDS.remove(level);
    }

    /** Before CBC's tick: true to skip it when no damage needs native processing. */
    public static boolean before(Object manager, Level level) {
        putBack(); // a CBC tick that threw last time
        if (!enabled || manager == null || !(level instanceof ServerLevel sl)) return false;
        try {
            long now = sl.getGameTime();
            boolean heal = now % PERIOD == 0, healed = false;
            var held = heal ? HOLDS.remove(sl) : null;
            Map<Object, Object> damage = damageOf(manager, sl);
            if (damage == null || damage.isEmpty()) return false;
            ServerChunkCache chunks = sl.getChunkSource();
            int loaded = 0;
            UNLOADED.clear();
            for (Map.Entry<Object, Object> e : damage.entrySet()) {
                if (!(e.getKey() instanceof BlockPos pos)) return off("key " + e.getKey());
                if (held != null) {
                    var hit = held.get(pos);
                    if (hit != null) {
                        long elapsed = now - hit.getKey();
                        if (elapsed >= 0 && elapsed <= FOLLOW_UP_TICKS && hit.getValue().equals(e.getValue())) {
                            UNLOADED.add(pos); // isolate only this untouched crack during the follow-up
                            continue;
                        }
                        held.remove(pos);
                    }
                }
                if (chunks.getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) != null) loaded++;
                else UNLOADED.add(pos);
            }
            if (UNLOADED.isEmpty()) return false;
            if (loaded == 0 && !heal) {
                UNLOADED.clear();
                return true; // nothing loaded, nothing healing this tick
            }
            for (BlockPos pos : UNLOADED) {
                Object value = damage.remove(pos);
                Object next = heal && (held == null || !held.containsKey(pos)) ? healed(value) : value;
                if (next != value) healed = true;
                if (next == null) continue;   // healed out
                if (loaded == 0) {
                    damage.put(pos, next);    // CBC's tick is skipped: stays in place
                } else {
                    LIFTED_POS.add(pos);
                    LIFTED_VALUE.add(next);
                }
            }
            UNLOADED.clear();
            if (loaded > 0) {
                liftedFrom = damage;
                return false;
            }
            if (healed) markDirty(manager);
            return !damage.isEmpty(); // emptied: CBC's own tick drops the dimension's maps
        } catch (Throwable t) {
            putBack();
            return off(t.toString());
        }
    }

    /** After CBC's tick: the lifted entries go back. */
    public static void after() {
        putBack();
    }

    private static void putBack() {
        Map<Object, Object> into = liftedFrom;
        liftedFrom = null;
        if (into != null) {
            for (int i = 0; i < LIFTED_POS.size(); i++) {
                Object pos = LIFTED_POS.get(i);
                if (!into.containsKey(pos)) into.put(pos, LIFTED_VALUE.get(i));
            }
        }
        LIFTED_POS.clear();
        LIFTED_VALUE.clear();
    }

    /** One healing step at CBC's rate; null when healed out; unknown value types do not heal (only pause). */
    static Object healed(Object value) {
        if (value instanceof Integer i) return i - HEAL > 0 ? Integer.valueOf(i - HEAL) : null;
        if (value instanceof Float f) return f - HEAL > 0 ? Float.valueOf(f - HEAL) : null;
        if (value instanceof Double d) return d - HEAL > 0 ? Double.valueOf(d - HEAL) : null;
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> damageOf(Object manager, ServerLevel level) throws ReflectiveOperationException {
        if (!resolved) {
            resolved = true;
            Field f = manager.getClass().getDeclaredField("blockDamage");
            f.setAccessible(true);
            damageField = f;
            try {
                markDirty = manager.getClass().getMethod("markDirty");
            } catch (NoSuchMethodException ignored) {
                markDirty = null;
            }
        }
        if (damageField == null) return null;
        Object all = damageField.get(manager);
        if (!(all instanceof Map<?, ?> byDim)) return null;
        Object one = byDim.get(level.dimension());
        if (one == null) return null;
        if (!(one instanceof Map<?, ?>)) {
            off("layout " + one.getClass().getName());
            return null;
        }
        return (Map<Object, Object>) one;
    }

    private static void markDirty(Object manager) {
        try {
            if (markDirty != null) markDirty.invoke(manager);
        } catch (Throwable ignored) {
        }
    }

    private static boolean off(String why) {
        if (enabled) {
            enabled = false;
            RadarAddonMod.LOGGER.warn("[CbcDamageUnloaded] unexpected CBC block damage ({}); CBC ticks its damage itself from now on", why);
        }
        return false;
    }
}
