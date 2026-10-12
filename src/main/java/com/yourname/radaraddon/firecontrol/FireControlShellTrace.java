package com.yourname.radaraddon.firecontrol;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.navalfc.NavalFcPlotShell;
import com.yourname.radaraddon.ordnance.OrdinanceBallisticFlight;
import com.yourname.radaraddon.ordnance.OrdinanceMissileEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import rbasamoyai.createbigcannons.munitions.AbstractCannonProjectile;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 跟踪 CBC 大口径 + CBCMS Dual/Single 炮弹飞行，写入 firecontrol 诊断日志，并与最近弹道解对比。
 * 内部状态见 {@link FireControlShellTraceSnap}（禁止再做成本类内部类）。
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FireControlShellTrace {

    private static final Map<UUID, FireControlShellTraceSnap> TRACKED = new ConcurrentHashMap<>();
    private static volatile double lastSpawnSpeed;
    private static volatile long lastSpawnMs;

    static {
        try {
            Class.forName("com.yourname.radaraddon.firecontrol.FireControlShellTraceSnap", true,
                    FireControlShellTrace.class.getClassLoader());
        } catch (Throwable ignored) {
        }
    }

    private FireControlShellTrace() {}

    /** 最近炮弹出生初速（格/tick），供 MunitionProbe 校准。 */
    public static double lastMuzzleSpeed(long maxAgeMs) {
        if (lastSpawnMs <= 0) return 0;
        if (System.currentTimeMillis() - lastSpawnMs > maxAgeMs) return 0;
        return lastSpawnSpeed;
    }

    /** 射击计算机 PPI：本舰附近在飞大口径/远火箭。 */
    public static java.util.List<NavalFcPlotShell> collectNear(ServerLevel sl, Vec3 origin, double range) {
        try {
            return collectNear0(sl, origin, range);
        } catch (Throwable ignored) {
            return new java.util.ArrayList<>();
        }
    }

    private static java.util.List<NavalFcPlotShell> collectNear0(ServerLevel sl, Vec3 origin, double range) {
        java.util.List<NavalFcPlotShell> out = new java.util.ArrayList<>();
        if (sl == null || origin == null || TRACKED.isEmpty()) return out;
        double r2 = range * range;
        float[] tx = new float[NavalFcPlotShell.MAX_TRAIL];
        float[] ty = new float[NavalFcPlotShell.MAX_TRAIL];
        float[] tz = new float[NavalFcPlotShell.MAX_TRAIL];
        for (var en : TRACKED.entrySet()) {
            if (out.size() >= 24) break;
            FireControlShellTraceSnap t = en.getValue();
            if (t.impactLogged) continue;
            if (t.dim != null && !t.dim.equals(sl.dimension())) continue;
            Entity e = sl.getEntity(en.getKey());
            Vec3 p;
            Vec3 vel;
            if (e != null && !e.isRemoved() && e.isAlive()) {
                if (deadInWorld(e, t)) continue;
                p = e.position();
                vel = e.getDeltaMovement();
            } else if (t.lastPos != null && t.kind != null && t.kind.toLowerCase().contains("ordinance")) {
                p = t.lastPos;
                vel = t.lastVel == null ? Vec3.ZERO : t.lastVel;
            } else {
                continue;
            }
            if (p == null) continue;
            double dx = p.x - origin.x, dz = p.z - origin.z;
            if (dx * dx + dz * dz > r2) continue;
            NavalFcPlotShell s = new NavalFcPlotShell();
            s.id = en.getKey().hashCode();
            s.x = (float) p.x;
            s.y = (float) p.y;
            s.z = (float) p.z;
            s.vx = vel == null ? 0f : (float) vel.x;
            s.vy = vel == null ? 0f : (float) vel.y;
            s.vz = vel == null ? 0f : (float) vel.z;
            int n = t.copyTrail(tx, ty, tz, NavalFcPlotShell.MAX_TRAIL);
            s.trailX = new float[n];
            s.trailY = new float[n];
            s.trailZ = new float[n];
            System.arraycopy(tx, 0, s.trailX, 0, n);
            System.arraycopy(ty, 0, s.trailY, 0, n);
            System.arraycopy(tz, 0, s.trailZ, 0, n);
            s.age = (short) Math.min(32767, t.ticks);
            s.maxAge = (short) Math.min(32767, t.maxAge);
            s.kind = t.kind != null && t.kind.toLowerCase().contains("ordinance")
                    ? NavalFcPlotShell.KIND_MSL
                    : (t.kind != null && t.kind.toLowerCase().contains("rocket")
                    ? NavalFcPlotShell.KIND_ROCKET : NavalFcPlotShell.KIND_SHELL);
            out.add(s);
        }
        return out;
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        try {
            onJoin0(event);
        } catch (Throwable ignored) {
            // Forge ModuleClassLoader 会 CNF 顶层/内部 snap，不能打崩 addFreshEntity。
        }
    }

    private static void onJoin0(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(event.getLevel())) return;
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity e = event.getEntity();
        if (!isTraceableShell(e)) return;

        FireControlDiagLog.ensureOpen(sl.getServer());
        Vec3 pos = e.position();
        Vec3 vel = e.getDeltaMovement();
        int maxAge = boostDualLife(e, readMaxAge(e));
        String kind = e.getClass().getSimpleName();
        TRACKED.put(e.getUUID(), new FireControlShellTraceSnap(
                pos, vel, sl.getGameTime(), maxAge, kind, sl.dimension()));
        if (isCiwsCannonShellType(e)) {
            BreadMissileVsSafety.rememberLaunchContext(e);
            ActiveMissileIndex.put(sl, e.getUUID(), pos);
        }

        lastSpawnSpeed = vel.length();
        lastSpawnMs = System.currentTimeMillis();
        if (e instanceof AbstractCannonProjectile) {
            MunitionProbe.noteObservedMuzzle(lastSpawnSpeed, pos);
        }
        if (e instanceof OrdinanceMissileEntity) {
            lastSpawnSpeed = 0;
            lastSpawnMs = 0;
        }

        String pred = "";
        if (FireControlPrediction.fresh(15_000)) {
            double errLead = pos.distanceTo(FireControlPrediction.leadPos);
            pred = String.format(" predTarget=#%d lead=%s aim=%s gun=%s load=%s n=%.2f g=%.4f cd=%.4f maxT=%d",
                    FireControlPrediction.targetId,
                    fmt(FireControlPrediction.leadPos),
                    fmt(FireControlPrediction.aimPoint),
                    fmt(FireControlPrediction.gunPos),
                    FireControlPrediction.loadLabel,
                    FireControlPrediction.charge,
                    FireControlPrediction.gravity,
                    FireControlPrediction.cd,
                    FireControlPrediction.maxTicks);
            pred += String.format(" spawnToLead=%.1fm", errLead);
        }

        FireControlDiagLog.event(sl, "SPAWN",
                kind
                        + " id=" + shortId(e.getUUID())
                        + " pos=" + fmt(pos)
                        + " vel=" + fmt(vel)
                        + " speed=" + String.format("%.3f", vel.length())
                        + " maxAge=" + maxAge
                        + " age=" + readAge(e)
                        + pred);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        try {
            onLeave0(event);
        } catch (Throwable ignored) {
        }
    }

    private static void onLeave0(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) return;
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        Entity e = event.getEntity();
        if (isCiwsCannonShellType(e)) {
            ActiveMissileIndex.remove(sl, e.getUUID());
        }
        FireControlShellTraceSnap t = TRACKED.get(e.getUUID());
        if (t == null) return;
        if (t.dim != null && !t.dim.equals(sl.dimension())) return;
        Entity.RemovalReason reason = e.getRemovalReason();
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK
                || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
            return;
        }
        TRACKED.remove(e.getUUID());
        if (!t.impactLogged) {
            logEnd(sl, e, t, classifyEnd(e, t, false));
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.LevelTickEvent event) {
        try {
            onTick0(event);
        } catch (Throwable ignored) {
        }
    }

    private static void onTick0(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (!(event.level instanceof ServerLevel sl)) return;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return;
        if (TRACKED.isEmpty()) return;

        Iterator<Map.Entry<UUID, FireControlShellTraceSnap>> it = TRACKED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, FireControlShellTraceSnap> en = it.next();
            FireControlShellTraceSnap t = en.getValue();
            if (t.dim != null && !t.dim.equals(sl.dimension())) continue;
            Entity e = sl.getEntity(en.getKey());
            if (e == null || e.isRemoved() || !e.isAlive()) {
                t.missing++;
                int grace = t.kind != null && t.kind.toLowerCase().contains("ordinance") ? 120 : 8;
                if (t.missing < grace) continue;
                if (!t.impactLogged) {
                    logEnd(sl, e, t, e == null ? "UNLOADED" : classifyEnd(e, t, true));
                }
                unindexCiwsShell(sl, en.getKey(), t);
                it.remove();
                continue;
            }
            t.missing = 0;
            t.ticks++;
            Vec3 pos = e.position();
            Vec3 vel = e.getDeltaMovement();
            double speed = vel.length();
            if (t.lastPos != null && t.lastPos.distanceToSqr(pos) < 0.04) {
                t.hung++;
            } else {
                t.hung = 0;
            }
            t.lastPos = pos;
            t.lastVel = vel;
            t.maxSpeed = Math.max(t.maxSpeed, speed);
            int stride = t.maxAge > 400 ? 8 : Math.max(1, (t.maxAge > 16 ? t.maxAge : 160) / FireControlShellTraceSnap.TRAIL_CAP);
            if (t.ticks % stride == 0) t.pushTrail(pos);

            boolean inGround = false;
            if (e instanceof AbstractCannonProjectile acp) {
                try {
                    inGround = acp.isInGround();
                } catch (Throwable ignored) {}
            }
            if (!inGround) {
                inGround = arrowInGround(e);
            }
            boolean inWater = false;
            try {
                inWater = e.isInWater();
            } catch (Throwable ignored) {}

            if (inWater && !t.splashLogged) {
                t.splashLogged = true;
                FireControlDiagLog.event(sl, "SPLASH",
                        t.kind + " id=" + shortId(e.getUUID())
                                + " pos=" + fmt(pos)
                                + " t=" + t.ticks
                                + " flight=" + String.format("%.1fm", pos.distanceTo(t.spawn))
                                + " speed=" + String.format("%.3f", speed));
            }

            int age = readAge(e);
            boolean expired = t.maxAge > 0 && age > t.maxAge;
            boolean hungDead = !(e instanceof OrdinanceMissileEntity) && t.ticks > 80 && t.hung > 20;
            boolean fused = fusedFlag(e);
            if ((inGround || expired || hungDead || fused) && !t.impactLogged) {
                logEnd(sl, e, t, expired ? "EXPIRE" : (fused ? "FUSE" : (hungDead ? "HUNG" : "GROUND")));
                unindexCiwsShell(sl, en.getKey(), t);
                it.remove();
                continue;
            }

            if (t.ticks % 10 == 0) {
                FireControlDiagLog.event(sl, "FLY",
                        "id=" + shortId(e.getUUID())
                                + " t=" + t.ticks
                                + " age=" + age + "/" + t.maxAge
                                + " pos=" + fmt(pos)
                                + " speed=" + String.format("%.3f", speed)
                                + " dist=" + String.format("%.1f", pos.distanceTo(t.spawn))
                                + (inWater ? " WATER" : ""));
            }
        }
    }

    private static void logEnd(ServerLevel sl, Entity e, FireControlShellTraceSnap t, String reason) {
        t.impactLogged = true;
        Vec3 impact = e != null ? e.position() : t.lastPos;
        boolean inGround = false;
        if (e instanceof AbstractCannonProjectile acp) {
            try {
                inGround = acp.isInGround();
            } catch (Throwable ignored) {}
        }
        boolean inWater = false;
        try {
            inWater = e != null && e.isInWater();
        } catch (Throwable ignored) {}

        String cmp = "";
        if (FireControlPrediction.fresh(60_000)) {
            double toLead = impact.distanceTo(FireControlPrediction.leadPos);
            double toTarget = impact.distanceTo(FireControlPrediction.targetPos);
            double toAim = impact.distanceTo(FireControlPrediction.aimPoint);
            cmp = String.format(" vsLead=%.1fm vsTarget=%.1fm vsAimPt=%.1fm predRange=%.0f predToF=%.2f predPitch=%.2f predMaxT=%d",
                    toLead, toTarget, toAim,
                    FireControlPrediction.range, FireControlPrediction.tof, FireControlPrediction.pitch,
                    FireControlPrediction.maxTicks);
        }

        String name = e != null ? e.getClass().getSimpleName() : t.kind;
        String id = e != null ? shortId(e.getUUID()) : "????????";
        int age = e != null ? readAge(e) : t.ticks;
        String line = name
                + " id=" + id
                + " reason=" + reason
                + " pos=" + fmt(impact)
                + " inGround=" + inGround
                + " inWater=" + inWater
                + " lifeTicks=" + (sl.getGameTime() - t.spawnTick)
                + " age=" + age + "/" + t.maxAge
                + " maxSpeed=" + String.format("%.3f", t.maxSpeed)
                + " spawn=" + fmt(t.spawn)
                + " flight=" + String.format("%.1fm", impact.distanceTo(t.spawn))
                + cmp;
        String cat = "EXPIRE".equals(reason) || "UNLOADED".equals(reason) ? reason : "IMPACT";
        FireControlDiagLog.event(sl, cat, line);
        FireControlDiagLog.flush();
    }

    private static String classifyEnd(Entity e, FireControlShellTraceSnap t, boolean fromTick) {
        if (e == null) return "UNLOADED";
        int age = readAge(e);
        if (t.maxAge > 0 && age > t.maxAge) return "EXPIRE";
        if (e instanceof AbstractCannonProjectile acp) {
            try {
                if (acp.isInGround()) return "GROUND";
            } catch (Throwable ignored) {}
        }
        if (arrowInGround(e)) return "GROUND";
        try {
            if (e.getPersistentData().getBoolean("radaraddon_fused")) return "FUSE";
        } catch (Throwable ignored) {}
        try {
            if (e.isInWater()) return "SPLASH";
        } catch (Throwable ignored) {}
        return fromTick ? "DISCARD" : "LEAVE";
    }

    /**
     * CBC 大口径 / CBCMS Dual·单装炮弹（不含机炮、机枪、远火箭）。
     * 近防炮可拦；不走 {@code looksLikeMissileThreat}，以免叠发射惯性改弹道。
     */
    public static boolean isCiwsCannonShellType(Entity e) {
        if (e == null || e instanceof OrdinanceMissileEntity) return false;
        String simple = e.getClass().getSimpleName().toLowerCase();
        if (simple.contains("farrocket")) return false;
        return isTraceableShell(e);
    }

    /** 仍在飞、可被近防炮交战的炮弹。 */
    public static boolean isCiwsCannonShell(Entity e) {
        if (!isCiwsCannonShellType(e) || !e.isAlive() || e.isRemoved()) return false;
        if (e instanceof AbstractCannonProjectile acp) {
            try {
                if (acp.isInGround()) return false;
            } catch (Throwable ignored) {
            }
        }
        return true;
    }

    public static boolean isTraceableShell(Entity e) {
        if (e instanceof OrdinanceMissileEntity) return true;
        if (e instanceof AbstractCannonProjectile) {
            String n = e.getClass().getName();
            if (n.contains("autocannon") || n.contains("Autocannon")) return false;
            if (n.contains("machine_gun") || n.contains("MachineGun")) return false;
            return n.contains("big_cannon")
                    || n.contains("dual_cannon")
                    || n.contains("cbcmoreshells")
                    || e instanceof rbasamoyai.createbigcannons.munitions.big_cannon.AbstractBigCannonProjectile;
        }
        String simple = e.getClass().getSimpleName().toLowerCase();
        return simple.contains("farrocket") && simple.contains("tanshe");
    }

    private static void unindexCiwsShell(ServerLevel sl, UUID id, FireControlShellTraceSnap t) {
        if (sl == null || id == null) return;
        if (t != null && t.kind != null && t.kind.toLowerCase().contains("rocket")) return;
        ActiveMissileIndex.remove(sl, id);
    }

    private static boolean isDualCannon(Entity e) {
        return e != null && e.getClass().getName().contains("cbcmoreshells.munitions.dual_cannon");
    }

    /** Dual JSON 寿命只有 20–40 tick，远距会在目标前 discard；Join 时拉到 FC 上限。 */
    private static int boostDualLife(Entity e, int current) {
        if (!isDualCannon(e)) return current;
        int want = FireControlPrediction.FC_DUAL_LIFE_TICKS;
        if (current >= want) return current;
        try {
            Method m = e.getClass().getMethod("setLifetime", int.class);
            m.invoke(e, want);
            return want;
        } catch (Throwable ignored) {
            return current;
        }
    }

    private static int readMaxAge(Entity e) {
        if (e instanceof OrdinanceMissileEntity) {
            return OrdinanceBallisticFlight.LIFE_TICKS;
        }
        String simple = e.getClass().getSimpleName().toLowerCase();
        if (simple.contains("farrocket") && simple.contains("tanshe")) {
            return com.yourname.radaraddon.bread.cannon.FarRocketOps.LIFE_TICKS;
        }
        Integer v = intField(e, "maxAge");
        if (v != null && v > 0) return v;
        Integer json = invokeInt(e, "getLifetime");
        return json != null ? json : 0;
    }

    private static int readAge(Entity e) {
        Integer v = invokeInt(e, "getAge");
        if (v != null) return v;
        Integer f = intField(e, "age");
        if (f != null) return f;
        return e.tickCount;
    }

    private static boolean deadInWorld(Entity e, FireControlShellTraceSnap t) {
        if (e == null) return true;
        if (fusedFlag(e)) return true;
        if (e instanceof AbstractCannonProjectile acp) {
            try {
                if (acp.isInGround()) return true;
            } catch (Throwable ignored) {}
        }
        if (arrowInGround(e)) return true;
        if (e instanceof OrdinanceMissileEntity) return false;
        if (t != null && t.ticks > 80 && t.hung > 20) return true;
        Vec3 vel = e.getDeltaMovement();
        if (t != null && t.ticks > 80 && vel != null && vel.lengthSqr() < 0.0016) return true;
        return false;
    }

    private static boolean fusedFlag(Entity e) {
        if (e == null) return false;
        try {
            return e.getPersistentData().getBoolean("radaraddon_fused");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean arrowInGround(Entity e) {
        if (!(e instanceof AbstractArrow)) return false;
        Boolean v = boolField(e, "inGround");
        return v != null && v;
    }

    private static Boolean boolField(Object o, String name) {
        Class<?> c = o.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.getBoolean(o);
            } catch (Throwable ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Integer intField(Object o, String name) {
        Class<?> c = o.getClass();
        while (c != null && c != Object.class) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.getInt(o);
            } catch (Throwable ignored) {
                c = c.getSuperclass();
            }
        }
        return null;
    }

    private static Integer invokeInt(Object o, String method) {
        try {
            Method m = o.getClass().getMethod(method);
            Object r = m.invoke(o);
            if (r instanceof Number n) return n.intValue();
        } catch (Throwable ignored) {}
        return null;
    }

    private static String fmt(Vec3 v) {
        if (v == null) return "-";
        return String.format("%.2f,%.2f,%.2f", v.x, v.y, v.z);
    }

    private static String shortId(UUID id) {
        return id.toString().substring(0, 8);
    }
}
