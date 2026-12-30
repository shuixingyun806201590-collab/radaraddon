package com.yourname.radaraddon.vs2;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.WrongMethodTypeException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.util.RandomSource;

public class VS2ReflectionHelper {
    private static final Logger LOGGER = LogManager.getLogger("radaraddon/VS2Reflect");
    private static boolean present = false;
    private static boolean checked = false;
    /** Set after the first ship-lookup {@code Method.invoke} that does not throw. */
    private static volatile boolean vsApiResolved;
    private static volatile boolean pipelineHookLogged;
    private static volatile String lastPipePath = "none";

    public static String lastPipePath() {
        return lastPipePath == null ? "none" : lastPipePath;
    }

    private static void agentDbg(String msg) {
        try {
            com.yourname.radaraddon.debug.AgentDebugLog.info("vsphys", "VS2Reflect", msg, "{}");
        } catch (Throwable ignored) {}
    }

    private static void agentDbgWarn(String msg) {
        try {
            com.yourname.radaraddon.debug.AgentDebugLog.warn("vsphys", "VS2Reflect", "REFLECT", msg, "{}");
        } catch (Throwable ignored) {}
    }

    private static Class<?> shipClass;

    private static Method m_getShipyard;

    // Ship 核心 API
    private static Method m_getId;
    private static boolean directShipId;
    private static MethodHandle velocityGetter;
    private static Method m_getTransform;
    private static final RenderTransformLookup RENDER_TRANSFORM = new RenderTransformLookup("getRenderTransform");
    private static final RenderTransformLookup TRANSFORM = new RenderTransformLookup("getTransform");
    private static final RenderTransformLookup SHIP_TO_WORLD = new RenderTransformLookup("getShipToWorld");
    private static final RenderTransformLookup WORLD_TO_SHIP = new RenderTransformLookup("getWorldToShip");
    private static final RenderTransformLookup WORLD_POSITION = new RenderTransformLookup("getPositionInWorld");
    private static Method m_getPositionInWorld;
    private static Method m_getWorldAABB;
    private static Method m_getAABB;
    /** 船坞局部 AABB：Ship.getShipAABB() */
    private static Method m_getShipYardAabb;
    private static Method m_getVelocity;
    private static Method m_getOmega;
    private static Method m_getMass;
    private static Method m_getChunkClaim;
    private static Method m_chunkClaimContains;
    private static Method m_claimXStart;
    private static Method m_claimZStart;
    private static Method m_claimXEnd;
    private static Method m_claimZEnd;
    private static Method m_claimSize;
    private static Method m_vsGetShipManagingPosServer;

    // ServerLevel 接口注入
    private static Method m_serverLevelGetShipWorld;
    /**
     * 按具体类缓存：单人时客户端 ShipWorld 与服务端 ShipWorld（及其 loadedShips 容器）是不同类，
     * 共用一个 Method 会让先缓存的一侧把另一侧打成 IllegalArgumentException → 永久 null。
     */
    private static final ConcurrentHashMap<Class<?>, Method> SW_GET_ALL_SHIPS = new ConcurrentHashMap<>();

    public static boolean isVS2Present() {
        init();
        return present;
    }

    /**
     * 真 Minecraft 世界（{@code ServerLevel} / 原版 {@code ClientLevel}）。
     * VMod {@code FakeLevel}、Create 蓝图世界等没有 {@code levelData}，
     * {@link Level#getGameTime()} 会 NPE，不能拿来查船。
     */
    public static boolean isLiveMinecraftLevel(Level level) {
        if (level == null) {
            return false;
        }
        if (level instanceof ServerLevel) {
            return true;
        }
        String n = level.getClass().getName();
        return "net.minecraft.client.multiplayer.ClientLevel".equals(n);
    }

    private static void init() {
        if (checked) return;
        checked = true;

        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        if (cl == null) cl = VS2ReflectionHelper.class.getClassLoader();

        agentDbg("init classLoader=" + cl);

        try {
            shipClass = Class.forName("org.valkyrienskies.core.api.ships.Ship", true, cl);
            agentDbg("Ship class OK");
        } catch (Exception e) {
            agentDbgWarn("Ship class FAILED: " + e.getMessage());
            present = false;
            return;
        }

        m_getId = safeGetMethod(shipClass, "getId");
        m_getTransform = safeGetMethod(shipClass, "getTransform");
        if (m_getTransform != null) {
            try {
                Class<?> transformClass = m_getTransform.getReturnType();
                RENDER_TRANSFORM.get(shipClass);
                TRANSFORM.get(shipClass);
                SHIP_TO_WORLD.get(transformClass);
                WORLD_TO_SHIP.get(transformClass);
                WORLD_POSITION.get(transformClass);
                m_getPositionInWorld = safeGetMethod(transformClass, "getPositionInWorld");
            } catch (Exception e) {
                agentDbgWarn("getPositionInWorld FAILED: " + e.getMessage());
            }
        }
        m_getWorldAABB = safeGetMethod(shipClass, "getWorldAABB");
        if (m_getWorldAABB == null) m_getAABB = safeGetMethod(shipClass, "getAABB");
        m_getShipYardAabb = safeGetMethod(shipClass, "getShipAABB");
        m_getVelocity = safeGetMethod(shipClass, "getVelocity");
        bindShipGetters();
        m_getOmega = safeGetMethod(shipClass, "getOmega");
        m_getMass = safeGetMethod(shipClass, "getMass");
        m_getChunkClaim = safeGetMethod(shipClass, "getChunkClaim");
        m_getShipyard = safeGetMethod(shipClass, "getShipyard");
        if (m_getShipyard == null) {
            m_getShipyard = safeGetMethod(shipClass, "getShipyardLevel");
        }

        bindChunkClaimContains(cl);

        initLevelShipWorldAccess(cl);

        // 客户端也需要查船；不再要求 ServerLevel 专用方法
        if (m_getId != null && m_getTransform != null && m_getPositionInWorld != null) {
            present = true;
            agentDbg("present=true");
        } else {
            present = false;
            agentDbgWarn("present=false");
        }
    }

    /** Bind the VS 2.3 signatures once. Other versions keep the original reflective conversion. */
    private static void bindShipGetters() {
        // The compile stub exposes getId() only. getVelocity() is supplied by the runtime API.
        directShipId = m_getId != null && m_getId.getReturnType() == long.class
                && m_getId.getDeclaringClass().isInterface() && !java.lang.reflect.Modifier.isStatic(m_getId.getModifiers())
                && m_getId.getDeclaringClass() == org.valkyrienskies.core.api.ships.Ship.class;
        velocityGetter = null;
        if (m_getVelocity == null || m_getVelocity.getReturnType() != org.joml.Vector3dc.class) return;
        try {
            velocityGetter = MethodHandles.lookup().unreflect(m_getVelocity)
                    .asType(MethodType.methodType(org.joml.Vector3dc.class, Object.class));
        } catch (IllegalAccessException | WrongMethodTypeException | SecurityException unsupported) {
            // Keep m_getVelocity for the reflective fallback.
        }
    }

    private static Method m_vsGetAllShips;
    private static Method m_vsIsChunkInShipyard;
    private static Object vs2ChunkAllocator;
    private static Method m_isChunkInShipyardCompanion;
    private static Method m_vsGetShipManagingPosLevel;
    private static Method m_vsGetShipManagingPosBlock;
    private static Method m_vsGetShipManagingPosClient;
    /** VS 2.3：getShipObjectManagingPos(ServerLevel, Vec3i) → LoadedServerShip / ShipObjectServer */
    private static Method m_vsGetShipObjectManagingPosServer;
    private static final ConcurrentHashMap<Class<?>, Method> SW_GET_LOADED_SHIPS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Class<?>, Method> LOADED_SHIPS_GET_BY_ID = new ConcurrentHashMap<>();
    private static Method m_levelGetShipWorld;
    private static Method m_getRenderTransform;
    private static Method m_getVsPipeline;
    private static Method m_ktGetVsPipeline;
    private static Method m_computePhysTps;
    private static Method m_getLoadedVoxelChunks;
    private static Method m_getArePhysicsRunning;
    private static volatile VsPipelineMetrics lastPipeline = VsPipelineMetrics.NONE;
    private static Class<?> vsPhysicsEntityClass;

    private static void bindChunkClaimContains(ClassLoader cl) {
        Class<?> claimClass = m_getChunkClaim != null ? m_getChunkClaim.getReturnType() : null;
        if (claimClass == null || claimClass == Object.class) {
            String[] names = {
                    "org.valkyrienskies.core.api.ships.properties.ChunkClaim",
                    "org.valkyrienskies.core.api.world.properties.ChunkClaim",
                    "org.valkyrienskies.core.api.ships.ChunkClaim"
            };
            for (String name : names) {
                try {
                    claimClass = Class.forName(name, true, cl);
                    break;
                } catch (Throwable ignored) {}
            }
        }
        if (claimClass == null) {
            agentDbg("ChunkClaim class not found, will try runtime resolve");
            return;
        }
        m_chunkClaimContains = safeGetMethod(claimClass, "contains", int.class, int.class);
        if (m_chunkClaimContains == null) {
            m_chunkClaimContains = safeGetMethod(claimClass, "contains", Integer.TYPE, Integer.TYPE);
        }
        if (m_chunkClaimContains == null) {
            m_chunkClaimContains = findMethodByNameAndArity(claimClass, "contains", 2,
                    new Class[]{int.class, int.class});
        }
        m_claimXStart = safeGetMethod(claimClass, "getXStart");
        m_claimZStart = safeGetMethod(claimClass, "getZStart");
        m_claimXEnd = safeGetMethod(claimClass, "getXEnd");
        m_claimZEnd = safeGetMethod(claimClass, "getZEnd");
        m_claimSize = safeGetMethod(claimClass, "getSize");
        agentDbg("ChunkClaim=" + claimClass.getName()
                + " contains=" + (m_chunkClaimContains != null)
                + " xStart=" + (m_claimXStart != null));
    }

    private static void initLevelShipWorldAccess(ClassLoader cl) {
        // Issue #744：getMethod 扫到 ClientLevel 重载时 DistCleaner 会炸。
        // safeGetMethod / findMethodByNameAndArity 会跳过 ClientLevel 参数，专用服也要挂上
        // VSGameUtilsKt.getShipManagingPos，否则旋翼/深度控在船坞坐标上查不到船。
        try {
            Class<?> kt = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt", true, cl);
            m_vsGetAllShips = safeGetMethod(kt, "getAllShips", Level.class);
            m_vsIsChunkInShipyard = safeGetMethod(kt, "isChunkInShipyard", Level.class, int.class, int.class);
            try {
                Class<?> alloc = Class.forName("org.valkyrienskies.mod.common.VS2ChunkAllocator", true, cl);
                vs2ChunkAllocator = alloc.getField("INSTANCE").get(null);
                m_isChunkInShipyardCompanion = alloc.getMethod("isChunkInShipyardCompanion", int.class, int.class);
            } catch (Throwable ignored) {}
            installShipyardBand();
            m_vsGetShipManagingPosLevel = safeGetMethod(kt, "getShipObjectManagingPos",
                    Level.class, net.minecraft.core.Vec3i.class);
            if (m_vsGetShipManagingPosLevel == null) {
                m_vsGetShipManagingPosLevel = safeGetMethod(kt, "getShipManagingPos",
                        Level.class, net.minecraft.core.Vec3i.class);
            }
            m_vsGetShipManagingPosBlock = safeGetMethod(kt, "getShipManagingPos",
                    Level.class, BlockPos.class);
            if (m_vsGetShipManagingPosBlock == null) {
                m_vsGetShipManagingPosBlock = safeGetMethod(kt, "getShipObjectManagingPos",
                        Level.class, BlockPos.class);
            }
            m_vsGetShipObjectManagingPosServer = safeGetMethod(kt, "getShipObjectManagingPos",
                    ServerLevel.class, Vec3i.class);
            m_vsGetShipManagingPosServer = safeGetMethod(kt, "getShipManagingPos",
                    ServerLevel.class, BlockPos.class);
            if (FMLEnvironment.dist.isClient()) {
                try {
                    Class<?> clientLevel = Class.forName(
                            "net.minecraft.client.multiplayer.ClientLevel", false, cl);
                    m_vsGetShipManagingPosClient = safeGetMethod(kt, "getShipObjectManagingPos",
                            clientLevel, net.minecraft.core.Vec3i.class);
                } catch (Exception ignored) {}
            }
            LOGGER.info("[VS2Reflect] VSGameUtilsKt ships hooks OK dedicated={} objectPos={}",
                    FMLEnvironment.dist.isDedicatedServer(),
                    m_vsGetShipObjectManagingPosServer != null);
            agentDbg("VSGameUtilsKt hooks OK objectPos=" + (m_vsGetShipObjectManagingPosServer != null));
        } catch (Throwable e) {
            LOGGER.warn("[VS2Reflect] VSGameUtilsKt unavailable: {}", e.toString());
            agentDbgWarn("VSGameUtilsKt unavailable: " + e.getMessage());
        }

        try {
            Class<?> serverProvider = Class.forName(
                    "org.valkyrienskies.mod.common.IShipObjectWorldServerProvider", false, cl);
            m_getVsPipeline = serverProvider.getMethod("getVsPipeline");
            LOGGER.info("[VS2Reflect] getVsPipeline OK={}", m_getVsPipeline != null);
            agentDbg("getVsPipeline method OK=" + (m_getVsPipeline != null));
        } catch (Exception e) {
            LOGGER.warn("[VS2Reflect] IShipObjectWorldServerProvider.getVsPipeline unavailable: {}", e.getMessage());
            agentDbgWarn("getVsPipeline method OK=false " + e.getMessage());
        }

        try {
            vsPhysicsEntityClass = Class.forName(
                    "org.valkyrienskies.mod.common.entity.VSPhysicsEntity", false, cl);
        } catch (Exception ignored) {
            vsPhysicsEntityClass = null;
        }

        String[] interfaceCandidates = {
                "org.valkyrienskies.mod.common.IShipObjectWorldProvider",
                "org.valkyrienskies.mod.common.IShipObjectWorldClientProvider",
                "org.valkyrienskies.mod.common.IVSLevel"
        };
        for (String iface : interfaceCandidates) {
            try {
                Class<?> cls = Class.forName(iface, false, cl);
                Method m = cls.getMethod("getShipObjectWorld");
                m_levelGetShipWorld = m;
                m_serverLevelGetShipWorld = m;
                agentDbg("Interface OK: " + iface);
                return;
            } catch (Exception e) { /* 静默继续 */ }
        }
    }

    private static Method findUnaryMethod(Class<?> clazz, String name) {
        try {
            for (Method m : clazz.getMethods()) {
                if (name.equals(m.getName()) && m.getParameterCount() == 1) {
                    m.setAccessible(true);
                    return m;
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Server-side VS physics pipeline metrics (dedicated-safe). */

    public static VsPipelineMetrics lastPipeline() {
        return lastPipeline == null ? VsPipelineMetrics.NONE : lastPipeline;
    }

    /**
     * Official HUD metric: VSPipeline from MinecraftServer.
     * Dedicated servers often miss the mixin interface invoke; fall back to VSGameUtilsKt
     * and ship-world {@code getPipeline()}.
     */
    public static Object getVsPipeline(MinecraftServer server) {
        init();
        if (!present || server == null) {
            lastPipePath = "none";
            return null;
        }
        Object pipe = invokePipelineOnServer(server);
        if (pipe != null) {
            lastPipePath = "serverProvider";
            return pipe;
        }
        pipe = invokeKtGetVsPipeline(server);
        if (pipe != null) {
            lastPipePath = "VSGameUtilsKt";
            return pipe;
        }
        pipe = pipelineFromShipWorld(server);
        if (pipe != null) {
            lastPipePath = "shipWorld";
            return pipe;
        }
        lastPipePath = "none";
        if (!pipelineHookLogged) {
            pipelineHookLogged = true;
            LOGGER.warn("[VS2Reflect] getVsPipeline 未挂上，PhysTPS 会显示为 —");
            agentDbgWarn("getVsPipeline not hooked — PhysTPS will show as —");
        }
        return null;
    }

    private static Object invokePipelineOnServer(MinecraftServer server) {
        if (m_getVsPipeline == null) {
            try {
                Class<?> serverProvider = Class.forName(
                        "org.valkyrienskies.mod.common.IShipObjectWorldServerProvider");
                m_getVsPipeline = serverProvider.getMethod("getVsPipeline");
            } catch (Throwable ignored) {}
        }
        if (m_getVsPipeline == null) {
            m_getVsPipeline = findNoArgMethod(server.getClass(), "getVsPipeline", "vsPipeline");
        }
        if (m_getVsPipeline == null) return null;
        try {
            return m_getVsPipeline.invoke(server);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object invokeKtGetVsPipeline(MinecraftServer server) {
        try {
            if (m_ktGetVsPipeline == null) {
                Class<?> kt = Class.forName("org.valkyrienskies.mod.common.VSGameUtilsKt");
                try {
                    m_ktGetVsPipeline = kt.getMethod("getVsPipeline", MinecraftServer.class);
                } catch (NoSuchMethodException e) {
                    m_ktGetVsPipeline = findUnaryMethod(kt, "getVsPipeline");
                }
            }
            if (m_ktGetVsPipeline == null) return null;
            return m_ktGetVsPipeline.invoke(null, server);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object pipelineFromShipWorld(MinecraftServer server) {
        try {
            Object world = null;
            Method getWorld = findNoArgMethod(server.getClass(), "getShipObjectWorld", "shipObjectWorld");
            if (getWorld != null) world = getWorld.invoke(server);
            if (world == null && m_serverLevelGetShipWorld != null) {
                ServerLevel ow = server.overworld();
                if (ow != null) world = m_serverLevelGetShipWorld.invoke(ow);
            }
            if (world == null) return null;
            Method gp = findNoArgMethod(world.getClass(), "getPipeline", "getVsPipeline", "pipeline", "vsPipeline");
            return gp == null ? null : gp.invoke(world);
        } catch (Throwable t) {
            return null;
        }
    }

    public static VsPipelineMetrics samplePipeline(MinecraftServer server) {
        Object pipe = getVsPipeline(server);
        if (pipe == null) {
            lastPipeline = VsPipelineMetrics.NONE;
            return lastPipeline;
        }
        double tps = numberOrNeg(invokeNoArgCached(pipe, m_computePhysTps,
                "computePhysTps", "getPhysTps", "physTps", "getPhysicsTps", "physicsTps"));
        if (m_computePhysTps == null) {
            m_computePhysTps = lastNoArgHit;
        }
        int voxels = (int) numberOrNeg(invokeNoArgCached(pipe, m_getLoadedVoxelChunks,
                "getLoadedVoxelChunks", "getVoxelChunkCount", "loadedVoxelChunks",
                "getLoadedChunkCount", "getVoxelChunks"));
        if (m_getLoadedVoxelChunks == null) {
            m_getLoadedVoxelChunks = lastNoArgHit;
        }
        Boolean runObj = asBoolean(invokeNoArgCached(pipe, m_getArePhysicsRunning,
                "getArePhysicsRunning", "arePhysicsRunning", "isPhysicsRunning",
                "getPhysicsRunning", "physicsRunning"));
        if (m_getArePhysicsRunning == null) {
            m_getArePhysicsRunning = lastNoArgHit;
        }
        boolean running = runObj != null ? runObj : tps > 1.0;
        lastPipeline = new VsPipelineMetrics(tps, running, voxels, true);
        return lastPipeline;
    }

    public static double computePhysTps(MinecraftServer server) {
        return samplePipeline(server).tps();
    }

    public static int getLoadedVoxelChunks(net.minecraft.server.MinecraftServer server) {
        return samplePipeline(server).voxels();
    }

    public static boolean arePhysicsRunning(net.minecraft.server.MinecraftServer server) {
        return samplePipeline(server).running();
    }

    private static volatile Method lastNoArgHit;

    private static Object invokeNoArgCached(Object target, Method cached, String... names) {
        lastNoArgHit = cached;
        if (cached != null) {
            try {
                return cached.invoke(target);
            } catch (Throwable ignored) {
                lastNoArgHit = null;
            }
        }
        Method m = findNoArgMethod(target.getClass(), names);
        lastNoArgHit = m;
        if (m == null) return null;
        try {
            return m.invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method findNoArgMethod(Class<?> clazz, String... names) {
        if (clazz == null || names == null) return null;
        for (String name : names) {
            if (name == null || name.isEmpty()) continue;
            try {
                Method m = clazz.getMethod(name);
                if (m.getParameterCount() == 0) {
                    m.setAccessible(true);
                    return m;
                }
            } catch (Throwable ignored) {}
        }
        try {
            for (Method m : clazz.getMethods()) {
                if (m.getParameterCount() != 0) continue;
                String n = m.getName();
                for (String want : names) {
                    if (want != null && want.equals(n)) {
                        m.setAccessible(true);
                        return m;
                    }
                }
            }
        } catch (Throwable ignored) {}
        return null;
    }

    private static double numberOrNeg(Object v) {
        if (!(v instanceof Number n)) return -1;
        double d = n.doubleValue();
        return Double.isFinite(d) ? d : -1;
    }

    private static Boolean asBoolean(Object v) {
        if (v instanceof Boolean b) return b;
        return null;
    }

    public static int countPhysicsEntities(Level level) {
        init();
        if (!present || !(level instanceof net.minecraft.server.level.ServerLevel sl)
                || vsPhysicsEntityClass == null) return 0;
        try {
            int n = 0;
            for (net.minecraft.world.entity.Entity e : sl.getAllEntities()) {
                if (vsPhysicsEntityClass.isInstance(e)) n++;
            }
            return n;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** @deprecated 用 {@link #initLevelShipWorldAccess} */
    private static void initServerLevelAccess(ClassLoader cl) {
        initLevelShipWorldAccess(cl);
    }

    private static Method safeGetMethod(Class<?> clazz, String name, Class<?>... params) {
        try {
            Method m = clazz.getMethod(name, params);
            agentDbg("Method OK: " + clazz.getSimpleName() + "." + name);
            return m;
        } catch (Exception e) {
            Method alt = findMethodByNameAndArity(clazz, name, params == null ? 0 : params.length, params);
            if (alt != null) {
                agentDbg("Method OK(scan): " + clazz.getSimpleName() + "." + name);
                return alt;
            }
            agentDbg("Method SKIP: " + clazz.getSimpleName() + "." + name + " -> " + e.getMessage());
            return null;
        }
    }

    /**
     * 避开 DistCleaner：不按精确 Class 调 getMethod，而是扫方法表。
     * 跳过参数类型名含 ClientLevel 的重载。
     */
    private static Method findMethodByNameAndArity(Class<?> clazz, String name, int arity, Class<?>[] prefer) {
        if (clazz == null || name == null) return null;
        Method best = null;
        try {
            Method[] methods;
            try {
                methods = clazz.getMethods();
            } catch (Throwable t) {
                methods = clazz.getDeclaredMethods();
            }
            for (Method m : methods) {
                if (!name.equals(m.getName()) || m.getParameterCount() != arity) continue;
                Class<?>[] pts = m.getParameterTypes();
                boolean clientOnly = false;
                for (Class<?> p : pts) {
                    String n = p.getName();
                    if (n.contains("ClientLevel") || n.contains("client.Minecraft")) {
                        clientOnly = true;
                        break;
                    }
                }
                if (clientOnly) continue;
                try {
                    m.setAccessible(true);
                } catch (Throwable ignored) {}
                if (prefer != null && prefer.length == arity) {
                    boolean match = true;
                    for (int i = 0; i < arity; i++) {
                        if (prefer[i] == null) continue;
                        if (!pts[i].isAssignableFrom(prefer[i]) && !prefer[i].isAssignableFrom(pts[i])) {
                            match = false;
                            break;
                        }
                    }
                    if (match) return m;
                }
                if (best == null) best = m;
            }
        } catch (Throwable ignored) {}
        return best;
    }

    private static final class TickIndex {
        Level level;
        long gameTime;
        List<Object> ships;
        Map<Long, Object> chunkToShip;
        List<AABB> worldAabbs;
        List<Object> worldBoxShips;
        boolean worldBoxesBuilt;
        ShipRayGrid rayGrid;
        Object[] rayShips = new Object[8];
        AABB[] rayBoxes = new AABB[8];
        int rayCount;
    }

    private static final ThreadLocal<TickIndex> TICK_INDEX = ThreadLocal.withInitial(TickIndex::new);

    /** 本 tick 的 getShipManagingPos 结果。MISS 表示已查过且无船。 */
    private static final Object POS_MISS = new Object();
    private static final class PosCache {
        Level level;
        long gameTime;
        final Long2ObjectOpenHashMap<Object> map = new Long2ObjectOpenHashMap<>();
    }
    private static final ThreadLocal<PosCache> POS_CACHE = ThreadLocal.withInitial(PosCache::new);
    /** 异常巨大的船坞 AABB 不建 chunk 索引，避免单 tick 卡死 */
    private static final long MAX_INDEX_CHUNKS = 96L * 96L;

    private static long safeGameTime(Level level) {
        try {
            return level.getGameTime();
        } catch (Throwable t) {
            return Long.MIN_VALUE;
        }
    }

    private static TickIndex ensureIndex(Level level) {
        TickIndex idx = TICK_INDEX.get();
        long gt = safeGameTime(level);
        if (idx.level == level && idx.gameTime == gt && idx.ships != null) {
            return idx;
        }
        idx.level = level;
        idx.gameTime = gt;
        idx.ships = loadAllShipsUncached(level);
        if (idx.chunkToShip == null) idx.chunkToShip = new HashMap<>();
        else idx.chunkToShip.clear();
        if (idx.worldAabbs == null) idx.worldAabbs = new ArrayList<>();
        else idx.worldAabbs.clear();
        if (idx.worldBoxShips == null) idx.worldBoxShips = new ArrayList<>();
        else idx.worldBoxShips.clear();
        idx.worldBoxesBuilt = false;
        for (Object ship : idx.ships) {
            // 只索引船坞 ChunkClaim（固定约 16×16）。禁止用世界 AABB 建索引，
            // 否则专用服上旋翼/深度控的船坞 BlockPos 会查到错船或 null。
            indexChunkClaim(idx, ship);
            // claim 成功也要把 AABB 多出来的格补上（大船体素会长出 16×16 claim）。
            // putIfAbsent：claim 已占的格不改归属。
            indexShipyardAabbIfRemote(idx, ship);
        }
        return idx;
    }

    private static void ensureWorldBoxes(TickIndex idx) {
        if (idx.worldBoxesBuilt) return;
        idx.worldBoxesBuilt = true;
        if (idx.worldAabbs == null) idx.worldAabbs = new ArrayList<>();
        else idx.worldAabbs.clear();
        if (idx.worldBoxShips == null) idx.worldBoxShips = new ArrayList<>();
        else idx.worldBoxShips.clear();
        if (idx.ships == null) {
            if (idx.rayGrid == null) idx.rayGrid = new ShipRayGrid();
            idx.rayGrid.build(idx.worldAabbs);
            return;
        }
        for (Object ship : idx.ships) {
            AABB worldBox = getShipAABB(ship);
            if (worldBox != null) {
                idx.worldAabbs.add(worldBox);
                idx.worldBoxShips.add(ship);
            }
        }
        if (idx.rayGrid == null) idx.rayGrid = new ShipRayGrid();
        idx.rayGrid.build(idx.worldAabbs);
    }

    /**
     * 本 tick 网格里、射线穿过的船。调用后用 {@link #rayShip} / {@link #rayBox} 读取，同一线程、下一次准备之前有效。
     */
    public static int prepareRayShips(Level level, Vec3 from, Vec3 to) {
        return prepareRayShips(level, from, to, 0);
    }

    static int prepareRayShips(Level level, Vec3 from, Vec3 to, double margin) {
        if (level == null || from == null || to == null || !isLiveMinecraftLevel(level)) return 0;
        TickIndex idx = ensureIndex(level);
        ensureWorldBoxes(idx);
        if (idx.rayGrid == null || idx.worldBoxShips == null || idx.worldAabbs == null) {
            idx.rayCount = 0;
            return 0;
        }
        int n = margin > 0 ? idx.rayGrid.collect(new AABB(from, to).inflate(margin))
                : idx.rayGrid.collect(from, to);
        if (idx.rayShips.length < n) {
            idx.rayShips = new Object[Math.max(n, idx.rayShips.length * 2)];
            idx.rayBoxes = new AABB[idx.rayShips.length];
        }
        int w = 0;
        int ships = idx.worldBoxShips.size();
        int boxes = idx.worldAabbs.size();
        for (int i = 0; i < n; i++) {
            int si = idx.rayGrid.shipIndex(i);
            if (si < 0 || si >= ships || si >= boxes) continue;
            idx.rayShips[w] = idx.worldBoxShips.get(si);
            idx.rayBoxes[w] = idx.worldAabbs.get(si);
            w++;
        }
        idx.rayCount = w;
        return w;
    }

    public static Object rayShip(int index) {
        TickIndex idx = TICK_INDEX.get();
        if (index < 0 || index >= idx.rayCount) return null;
        return idx.rayShips[index];
    }

    public static AABB rayBox(int index) {
        TickIndex idx = TICK_INDEX.get();
        if (index < 0 || index >= idx.rayCount) return null;
        return idx.rayBoxes[index];
    }

    private static boolean indexChunkClaim(TickIndex idx, Object ship) {
        if (m_getChunkClaim == null || ship == null) return false;
        try {
            Object claim = m_getChunkClaim.invoke(ship);
            if (claim == null) return false;
            Integer x0 = invokeClaimInt(claim, m_claimXStart, "getXStart", "getX", "x", "xStart");
            Integer z0 = invokeClaimInt(claim, m_claimZStart, "getZStart", "getZ", "z", "zStart");
            if (x0 == null || z0 == null) return false;
            int diameter = 16;
            Integer d = invokeClaimInt(claim, m_claimSize, "getSize");
            if (d != null && d > 0 && d <= 64) diameter = d;
            Integer xEnd = invokeClaimInt(claim, m_claimXEnd, "getXEnd", "xEnd");
            Integer zEnd = invokeClaimInt(claim, m_claimZEnd, "getZEnd", "zEnd");
            int cx1 = xEnd != null ? xEnd : x0 + diameter - 1;
            int cz1 = zEnd != null ? zEnd : z0 + diameter - 1;
            if (cx1 < x0) { int t = cx1; cx1 = x0; x0 = t; }
            if (cz1 < z0) { int t = cz1; cz1 = z0; z0 = t; }
            long area = (cx1 - x0 + 1L) * (cz1 - z0 + 1L);
            if (area <= 0 || area > MAX_INDEX_CHUNKS) return false;
            for (int cx = x0; cx <= cx1; cx++) {
                for (int cz = z0; cz <= cz1; cz++) {
                    putIndexedChunk(idx, cx, cz, ship, false);
                }
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void indexShipyardAabbIfRemote(TickIndex idx, Object ship) {
        AABB yard = getShipyardAabbStrict(ship);
        if (yard == null || !looksLikeShipyardAabb(yard)) return;
        int cx0 = (int) Math.floor(yard.minX) >> 4;
        int cz0 = (int) Math.floor(yard.minZ) >> 4;
        int cx1 = (int) Math.floor(yard.maxX) >> 4;
        int cz1 = (int) Math.floor(yard.maxZ) >> 4;
        long area = (cx1 - cx0 + 1L) * (cz1 - cz0 + 1L);
        if (area <= 0 || area > MAX_INDEX_CHUNKS) return;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                putIndexedChunk(idx, cx, cz, ship, true);
            }
        }
    }

    private static void putIndexedChunk(TickIndex idx, int cx, int cz, Object ship, boolean ifAbsent) {
        if (ShipyardBand.enabled() && !ShipyardBand.maybeShipyardChunk(cx, cz)) {
            LOGGER.warn("[VS2Reflect] shipyard band disabled: loaded ship outside band at {},{}", cx, cz);
            ShipyardBand.disable("loaded ship outside band at " + cx + "," + cz);
        }
        if (ifAbsent) idx.chunkToShip.putIfAbsent(ChunkPos.asLong(cx, cz), ship);
        else idx.chunkToShip.put(ChunkPos.asLong(cx, cz), ship);
    }

    private static void installShipyardBand() {
        if (m_isChunkInShipyardCompanion == null || vs2ChunkAllocator == null) {
            return;
        }
        if (!ShipyardBand.configure(
                ShipyardBand.VS_MIN_CLAIM_X, ShipyardBand.VS_MAX_CLAIM_X_EXCL,
                ShipyardBand.VS_MIN_CLAIM_Z, ShipyardBand.VS_MAX_CLAIM_Z_EXCL,
                ShipyardBand.VS_CLAIM_SHIFT)) {
            LOGGER.warn("[VS2Reflect] shipyard band constants rejected");
            return;
        }
        int samples = 0;
        try {
            int positiveZ = 5000 << ShipyardBand.VS_CLAIM_SHIFT;
            samples++;
            if (!invokeCompanionShipyard(0, positiveZ)) {
                failShipyardSelftest("selftest positive claim 0,5000 returned false at 0," + positiveZ);
                return;
            }
            int[] claimX = {-7001, -7000, -6999, -1, 0, 1, 6835, 6999, 7000, 7001};
            int[] claimZ = {2999, 3000, 3001, -1, 0, 1, 5000, 6999, 7000, 7001};
            for (int ix : claimX) {
                for (int iz : claimZ) {
                    int[] chunks = {ix << 8, (ix << 8) + 1, (ix << 8) + 255};
                    for (int cx : chunks) {
                        for (int cz : new int[]{iz << 8, (iz << 8) + 1, (iz << 8) + 255}) {
                            samples++;
                            if (!selftestAgrees(cx, cz)) return;
                        }
                    }
                }
            }
            int edge = 100_000 / 16;
            int[] near = {edge - 1, edge, edge + 1, -edge - 1, -edge, -edge + 1};
            for (int cx : near) {
                for (int cz : near) {
                    samples++;
                    if (!selftestAgrees(cx, cz)) return;
                }
            }
        } catch (Throwable t) {
            failShipyardSelftest("selftest invoke failed: " + t);
            return;
        }
        LOGGER.info("[VS2Reflect] shipyard band selftest ok samples={}", samples);
    }

    /** Companion invoke. Startup runs before {@code present} is set, so this does not use the public wrapper that returns false until then. */
    private static boolean invokeCompanionShipyard(int chunkX, int chunkZ) throws Throwable {
        return Boolean.TRUE.equals(m_isChunkInShipyardCompanion.invoke(vs2ChunkAllocator, chunkX, chunkZ));
    }

    /** False after disabling on the first point VS calls in-band and the pure function does not. */
    private static boolean selftestAgrees(int cx, int cz) throws Throwable {
        if (invokeCompanionShipyard(cx, cz) && !ShipyardBand.maybeShipyardChunk(cx, cz)) {
            failShipyardSelftest("selftest mismatch at " + cx + "," + cz);
            return false;
        }
        return true;
    }

    private static void failShipyardSelftest(String why) {
        LOGGER.warn("[VS2Reflect] shipyard band disabled: {}", why);
        ShipyardBand.disable(why);
    }

    private static boolean looksLikeShipyardAabb(AABB box) {
        return Math.abs(box.minX) > 10_000 || Math.abs(box.minZ) > 10_000
                || Math.abs(box.maxX) > 10_000 || Math.abs(box.maxZ) > 10_000;
    }

    private static final ConcurrentHashMap<String, Object> CLAIM_ACCESS = new ConcurrentHashMap<>();
    private static final Object CLAIM_MISS = new Object();

    @javax.annotation.Nullable
    private static Integer invokeClaimInt(Object claim, Method bound, String... fallbackNames) {
        if (bound != null) {
            try {
                Object v = bound.invoke(claim);
                if (v instanceof Number n) return n.intValue();
            } catch (Throwable ignored) {}
        }
        return claimInt(claim, fallbackNames);
    }

    @javax.annotation.Nullable
    private static Integer claimInt(Object claim, String... names) {
        Class<?> c = claim.getClass();
        for (String name : names) {
            if (name == null || name.isEmpty()) continue;
            String key = c.getName() + '#' + name;
            Object acc = CLAIM_ACCESS.get(key);
            if (acc == CLAIM_MISS) continue;
            try {
                if (acc instanceof Field f) {
                    Object v = f.get(claim);
                    if (v instanceof Number n) return n.intValue();
                    continue;
                }
                if (acc instanceof Method m) {
                    Object v = m.invoke(claim);
                    if (v instanceof Number n) return n.intValue();
                    continue;
                }
                if (Character.isLowerCase(name.charAt(0))) {
                    try {
                        Field f = c.getField(name);
                        f.setAccessible(true);
                        CLAIM_ACCESS.put(key, f);
                        Object v = f.get(claim);
                        if (v instanceof Number n) return n.intValue();
                        continue;
                    } catch (NoSuchFieldException ignored) {}
                }
                try {
                    Method m = c.getMethod(name);
                    m.setAccessible(true);
                    CLAIM_ACCESS.put(key, m);
                    Object v = m.invoke(claim);
                    if (v instanceof Number n) return n.intValue();
                    continue;
                } catch (NoSuchMethodException ignored) {
                    CLAIM_ACCESS.put(key, CLAIM_MISS);
                }
            } catch (Throwable t) {
                CLAIM_ACCESS.put(key, CLAIM_MISS);
            }
        }
        return null;
    }

    /** 本 tick 船坞 chunk 归属（O(1)）；没有索引时为 null。 */
    public static Object getShipManagingChunk(Level level, int chunkX, int chunkZ) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return null;
        return ensureIndex(level).chunkToShip.get(ChunkPos.asLong(chunkX, chunkZ));
    }

    /**
     * VS 官方船坞带（{@code VS2ChunkAllocator.isChunkInShipyardCompanion}）。
     * 不依赖我们自己的 claim 索引；空 claim 也算船坞。
     */
    public static boolean isOfficialShipyardChunk(int chunkX, int chunkZ) {
        if (!isVS2Present()) return false;
        if (m_isChunkInShipyardCompanion != null && vs2ChunkAllocator != null) {
            try {
                return Boolean.TRUE.equals(m_isChunkInShipyardCompanion.invoke(vs2ChunkAllocator, chunkX, chunkZ));
            } catch (Throwable ignored) {}
        }
        return false;
    }

    public static boolean isOfficialShipyardChunk(Level level, int chunkX, int chunkZ) {
        if (isOfficialShipyardChunk(chunkX, chunkZ)) return true;
        if (!isVS2Present() || !isLiveMinecraftLevel(level) || m_vsIsChunkInShipyard == null) return false;
        try {
            return Boolean.TRUE.equals(m_vsIsChunkInShipyard.invoke(null, level, chunkX, chunkZ));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * 该区块是否属于某艘船的船坞体素区。对这种区块 {@code add/removeRegionTicket} 或
     * {@code ServerLevel#getChunk} 会把船体卸掉一块，重进存档才恢复。
     */
    public static boolean isShipyardClaimChunk(Level level, int chunkX, int chunkZ) {
        if (isOfficialShipyardChunk(level, chunkX, chunkZ)) return true;
        return getShipManagingChunk(level, chunkX, chunkZ) != null;
    }

    /**
     * 弹药跨块票必须用世界坐标。实体被 VS 映射到船坞时变换到世界；已是世界则原样返回。
     * 变换失败时返回 {@code null}：调用方应跳过挂票，绝不能对原坐标 getChunk。
     */
    public static Vec3 worldPosForFlightTicket(Level level, double x, double y, double z) {
        if (!isLiveMinecraftLevel(level) || !Double.isFinite(x) || !Double.isFinite(z)) {
            return null;
        }
        if (!Double.isFinite(y)) y = 64.0;
        int cx = BlockPos.containing(x, y, z).getX() >> 4;
        int cz = BlockPos.containing(x, y, z).getZ() >> 4;
        boolean officialYard = isOfficialShipyardChunk(level, cx, cz);
        Object ship = getShipManagingChunk(level, cx, cz);
        if (ship == null) {
            ship = getShipManagingPos(level, BlockPos.containing(x, y, z));
            if (ship != null && posInShipWorldAabb(ship, x, y, z) && !officialYard) {
                return new Vec3(x, y, z);
            }
        }
        if (ship == null) {
            ship = findShipByShipyardPos(level, x, y, z);
        }
        if (ship == null) {
            if (officialYard || Math.abs(x) > 8_000_000.0 || Math.abs(z) > 8_000_000.0) {
                return null;
            }
            return new Vec3(x, y, z);
        }
        if (posInShipWorldAabb(ship, x, y, z) && !posInShipShipyardAabb(ship, x, y, z)) {
            return new Vec3(x, y, z);
        }
        Vec3 world = shipyardPosToWorld(ship, x, y, z);
        if (world == null || !Double.isFinite(world.x) || !Double.isFinite(world.z)) {
            return null;
        }
        int wcx = BlockPos.containing(world.x, world.y, world.z).getX() >> 4;
        int wcz = BlockPos.containing(world.x, world.y, world.z).getZ() >> 4;
        if (getShipManagingChunk(level, wcx, wcz) != null) {
            return null;
        }
        if (Math.abs(world.x) > 8_000_000.0 || Math.abs(world.z) > 8_000_000.0) {
            return null;
        }
        return world;
    }

    private static Object findShipByShipyardPos(Level level, double x, double y, double z) {
        if (Math.abs(x) < 100_000.0 && Math.abs(z) < 100_000.0) return null;
        Vec3 p = new Vec3(x, y, z);
        for (Object ship : getAllShips(level)) {
            AABB yard = getShipyardAabbStrict(ship);
            if (yard != null && yard.inflate(2.0).contains(p)) {
                return ship;
            }
        }
        return null;
    }

    /** 专用服 objectPos 钩子常空：船坞格用 claim / 扫盒，不要直接当没船。 */
    public static Object shipManaging(Level level, BlockPos pos) {
        if (level == null || pos == null) return null;
        Object s = getShipManagingPos(level, pos);
        if (s != null) return s;
        s = getLoadedShipManagingPos(level, pos);
        if (s != null) return s;
        s = getShipManagingChunk(level, pos.getX() >> 4, pos.getZ() >> 4);
        if (s != null) return s;
        return findShipByShipyardPos(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }

    private static boolean posInShipWorldAabb(Object ship, double x, double y, double z) {
        AABB box = getShipAABB(ship);
        if (box == null || looksLikeShipyardAabb(box)) return false;
        return box.inflate(2.0).contains(x, y, z);
    }

    private static boolean posInShipShipyardAabb(Object ship, double x, double y, double z) {
        AABB yard = getShipyardAabbStrict(ship);
        return yard != null && yard.inflate(2.0).contains(x, y, z);
    }

    /**
     * {@code addRegionTicket} 半径内是否碰到任何船坞体素区。
     * 只查中心格会漏：半径 4 的 9×9 仍能卸掉旁边那一块船体。
     */
    public static boolean chunkRegionTouchesShipyard(Level level, int cx, int cz, int radius) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return false;
        int r = Math.max(0, radius);
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                if (isOfficialShipyardChunk(level, cx + dx, cz + dz)) return true;
                if (getShipManagingChunk(level, cx + dx, cz + dz) != null) return true;
            }
        }
        List<Object> ships = getAllShips(level);
        for (Object ship : ships) {
            AABB yard = getShipyardAabbStrict(ship);
            if (aabbOverlapsChunkRadius(yard, cx, cz, r)) return true;
        }
        return false;
    }

    /**
     * 票半径是否盖住某艘船的世界包围盒（甲板正下方那片海）。
     * 在这里挂再摘 Minecraft 票，VS 会把对应船坞 chunk 一起卸掉。
     */
    public static boolean chunkRegionOverlapsShipWorld(Level level, int cx, int cz, int radius) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return false;
        int r = Math.max(0, radius);
        List<Object> ships = getAllShips(level);
        for (Object ship : ships) {
            AABB box = getShipAABB(ship);
            if (box == null || looksLikeShipyardAabb(box)) continue;
            if (aabbOverlapsChunkRadius(box, cx, cz, r)) return true;
        }
        return false;
    }

    public static boolean chunkRegionTouchesAnyShip(Level level, int cx, int cz, int radius) {
        return chunkRegionTouchesShipyard(level, cx, cz, radius)
                || chunkRegionOverlapsShipWorld(level, cx, cz, radius);
    }

    /**
     * 弹药出生点必须在船体世界盒外。VS 会把盒内实体挂进船坞 entity section，
     * 实体离开后 Minecraft 卸掉那一格船坞体素，中间缺一块、重进存档才恢复。
     */
    public static Vec3 ejectOutsideShipWorld(Level level, Vec3 spawn, Vec3 dir) {
        if (spawn == null) return Vec3.ZERO;
        if (!isLiveMinecraftLevel(level) || !isVS2Present()) return spawn;
        Vec3 d = dir == null || dir.lengthSqr() < 1.0e-12 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
        Vec3 p = spawn;
        AABB hit = shipWorldAabbContaining(level, p);
        if (hit == null) return p;
        for (int i = 0; i < 64; i++) {
            p = p.add(d.scale(1.5));
            if (shipWorldAabbContaining(level, p) == null) return p;
        }
        AABB again = shipWorldAabbContaining(level, spawn);
        double top = again != null ? again.maxY : hit.maxY;
        return new Vec3(spawn.x, top + 4.0, spawn.z);
    }

    @javax.annotation.Nullable
    private static AABB shipWorldAabbContaining(Level level, Vec3 p) {
        if (p == null) return null;
        for (Object ship : getAllShips(level)) {
            AABB box = getShipAABB(ship);
            if (box == null || looksLikeShipyardAabb(box)) continue;
            if (box.inflate(1.5).contains(p.x, p.y, p.z)) return box;
        }
        return null;
    }

    /** 弹道导弹走 {@code WorldEntityHandler}：不要占船坞体素 chunk，否则离架后 VS unwatch 会让投影缺一块。CBC/TAOV 弹禁止 pair。 */
    public static void pairWorldEntityHandler(net.minecraft.world.entity.EntityType<?> type) {
        if (!isVS2Present() || type == null) return;
        try {
            Class<?> mgrCl = Class.forName("org.valkyrienskies.mod.common.entity.handling.VSEntityManager");
            Object mgr = mgrCl.getField("INSTANCE").get(null);
            Class<?> handlerCl = Class.forName("org.valkyrienskies.mod.common.entity.handling.WorldEntityHandler");
            Object handler = handlerCl.getField("INSTANCE").get(null);
            Class<?> vsHandler = Class.forName("org.valkyrienskies.mod.common.entity.handling.VSEntityHandler");
            mgrCl.getMethod("pair", net.minecraft.world.entity.EntityType.class, vsHandler)
                    .invoke(mgr, type, handler);
        } catch (Throwable ignored) {}
    }

    /**
     * 弹药 {@code WorldEntityHandler} 已回滚。CBC / TAOV / 本模组弹都走 VS 默认船体处理器。
     * 方法保留；不要再 pair。
     */
    public static void pairMunitionWorldHandlers() {
    }

    /**
     * VS #1563：{@code addRegionTicket} 刚拉过船坞块再摘票，体素会掉一块。
     * 玩家还在看船时，摘票前把覆盖到的船坞格 {@code updateChunkForced(true)} 钉住。
     */
    public static void keepShipyardRegion(ServerLevel level, int chunkX, int chunkZ, int radius) {
        if (level == null || !isVS2Present() || !isLiveMinecraftLevel(level)) return;
        // 船坞在千万格外。世界里的票不要每摘一次就扫船表。
        if (Math.abs(chunkX) < 100_000 && Math.abs(chunkZ) < 100_000) return;
        int r = Math.max(0, radius);
        net.minecraft.server.level.ServerChunkCache src = level.getChunkSource();
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int x = chunkX + dx;
                int z = chunkZ + dz;
                if (!shouldKeepShipyardChunk(level, x, z)) continue;
                try {
                    src.updateChunkForced(new ChunkPos(x, z), true);
                } catch (Throwable ignored) {}
            }
        }
    }

    /**
     * Spark HvDB3lktFn：港口 288m 内 {@code getAllShips} 把停泊船整份船坞都钉住，
     * 加载块到 9 万、TPS≈8。只钉<strong>脚下那艘</strong>的整份船坞，以及这块 claim 所属船
     * 且人在世界盒 {@link #KEEP_NEAR_M} 内。不要再扫全船表。
     */
    public static final double KEEP_NEAR_M = 48.0;

    private static long keepCacheTick = Long.MIN_VALUE;
    private static int keepCacheLevelId;
    private static final it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap KEEP_CHUNK =
            new it.unimi.dsi.fastutil.longs.Long2BooleanOpenHashMap();

    /**
     * 玩家还在看这艘船（世界盒附近）时，不要卸船坞体素 chunk。
     * VS {@code ChunkUnwatchTask} 会 {@code updateChunkForced(false)} 并给玩家发 forget。
     * <p>
     * 大船在船坞空间里可以比视距长：开火会短暂 watch 炮位那一格，随后 VS 按船坞距离 unwatch。
     * {@code getShipManagingChunk} 此时已经空了，Y=64 探针也会 miss。人站在船上时钉住
     * <strong>这艘船</strong>的整份船坞体素（含 claim 外多出来的那一格）。
     */
    public static boolean shouldKeepShipyardChunk(Level level, int chunkX, int chunkZ) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return false;
        // 船坞在千万格外。RPL/VS 对世界弹道 chunk unforce 时不要扫全船表。
        if (Math.abs(chunkX) < 100_000 && Math.abs(chunkZ) < 100_000) return false;
        if (!(level instanceof ServerLevel sl)) return false;
        long gt = sl.getGameTime();
        int id = System.identityHashCode(sl);
        if (keepCacheTick != gt || keepCacheLevelId != id) {
            keepCacheTick = gt;
            keepCacheLevelId = id;
            KEEP_CHUNK.clear();
        }
        long key = ChunkPos.asLong(chunkX, chunkZ);
        if (KEEP_CHUNK.containsKey(key)) {
            return KEEP_CHUNK.get(key);
        }
        boolean keep = false;
        for (ServerPlayer p : sl.players()) {
            if (p != null && shipyardChunkNeededByViewer(level, chunkX, chunkZ,
                    p.getX(), p.getY(), p.getZ())) {
                keep = true;
                break;
            }
        }
        KEEP_CHUNK.put(key, keep);
        return keep;
    }

    public static boolean shouldKeepShipyardChunkForViewer(Level level, int chunkX, int chunkZ,
                                                          double vx, double vy, double vz) {
        return shipyardChunkNeededByViewer(level, chunkX, chunkZ, vx, vy, vz);
    }

    private static boolean shipyardChunkNeededByViewer(Level level, int chunkX, int chunkZ,
                                                        double vx, double vy, double vz) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return false;
        if (Math.abs(chunkX) < 100_000 && Math.abs(chunkZ) < 100_000) return false;
        // 人站在船上：钉这艘船整份船坞体素（含 claim 外多出来的那一格）。
        Object standing = getShipManagingPos(level, BlockPos.containing(vx, vy, vz));
        if (standing != null) {
            AABB yard = getShipyardAabbStrict(standing);
            if (yard != null && aabbOverlapsChunkRadius(yard, chunkX, chunkZ, 0)) {
                return true;
            }
        }
        Object claimed = getShipManagingChunk(level, chunkX, chunkZ);
        return yardChunkOfNearbyShip(claimed, chunkX, chunkZ, vx, vy, vz, KEEP_NEAR_M);
    }

    private static boolean yardChunkOfNearbyShip(Object ship, int chunkX, int chunkZ,
                                                    double vx, double vy, double vz, double inflate) {
        if (ship == null) return false;
        AABB world = getShipAABB(ship);
        if (world == null || looksLikeShipyardAabb(world)) {
            Vec3 p = getShipPos(ship);
            if (p == null || p.distanceToSqr(vx, vy, vz) > inflate * inflate) return false;
        } else if (!world.inflate(inflate).contains(vx, vy, vz)) {
            return false;
        }
        AABB yard = getShipyardAabbStrict(ship);
        return yard != null && aabbOverlapsChunkRadius(yard, chunkX, chunkZ, 0);
    }

    @javax.annotation.Nullable
    private static Object shipOwningShipyardChunk(Level level, int chunkX, int chunkZ) {
        Object ship = getShipManagingChunk(level, chunkX, chunkZ);
        if (ship != null) return ship;
        List<Object> ships = getAllShips(level);
        for (int i = 0, n = ships.size(); i < n; i++) {
            Object s = ships.get(i);
            if (s == null) continue;
            AABB yard = getShipyardAabbStrict(s);
            if (yard != null && aabbOverlapsChunkRadius(yard, chunkX, chunkZ, 0)) return s;
        }
        return null;
    }

    private static boolean aabbOverlapsChunkRadius(AABB box, int cx, int cz, int radius) {
        if (box == null) return false;
        int x0 = (int) Math.floor(box.minX) >> 4;
        int z0 = (int) Math.floor(box.minZ) >> 4;
        int x1 = (int) Math.floor(box.maxX) >> 4;
        int z1 = (int) Math.floor(box.maxZ) >> 4;
        return x0 <= cx + radius && x1 >= cx - radius && z0 <= cz + radius && z1 >= cz - radius;
    }

    @SuppressWarnings("unchecked")
    public static List<Object> getAllShips(Level level) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) {
            return new ArrayList<>();
        }
        List<Object> ships = ensureIndex(level).ships;
        if (ships == null) return new ArrayList<>();
        return Collections.unmodifiableList(ships);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> loadAllShipsUncached(Level level) {
        List<Object> list = new ArrayList<>();

        // 1) VSGameUtilsKt.getAllShips(Level) — 客户端/服务端都可用
        if (m_vsGetAllShips != null) {
            try {
                Object data = m_vsGetAllShips.invoke(null, level);
                appendShips(data, list);
                if (!list.isEmpty()) return list;
            } catch (Throwable t) {
                agentDbg("VSGameUtilsKt.getAllShips failed: " + t.getMessage());
            }
        }

        // 2) IShipObjectWorldProvider（ClientLevel / ServerLevel 均实现）
        Method getWorld = m_levelGetShipWorld != null ? m_levelGetShipWorld : m_serverLevelGetShipWorld;
        if (getWorld != null) {
            try {
                Class<?> decl = getWorld.getDeclaringClass();
                if (decl.isInstance(level)) {
                    appendShipsFromWorld(getWorld.invoke(level), list);
                    if (!list.isEmpty()) return list;
                }
            } catch (Throwable t) {
                agentDbg("level.getShipObjectWorld failed: " + t.getMessage());
            }
        }
        // 专用服 DistCleaner 可能剥掉接口，但 ServerLevel 上仍有 mixin 方法
        if (list.isEmpty()) {
            try {
                Method m = level.getClass().getMethod("getShipObjectWorld");
                appendShipsFromWorld(m.invoke(level), list);
            } catch (Throwable ignored) {}
        }

        return list;
    }

    private static void appendShipsFromWorld(Object shipWorld, List<Object> list) throws Exception {
        if (shipWorld == null) return;
        Method getAll = classMethod(SW_GET_ALL_SHIPS, shipWorld.getClass(), "getAllShips");
        appendShips(getAll.invoke(shipWorld), list);
    }

    @SuppressWarnings("unchecked")
    private static void appendShips(Object data, List<Object> list) {
        if (data == null) return;
        if (data instanceof Iterable<?> it) {
            for (Object s : it) {
                if (s != null) list.add(s);
            }
            return;
        }
        try {
            Method iterator = data.getClass().getMethod("iterator");
            java.util.Iterator<?> iter = (java.util.Iterator<?>) iterator.invoke(data);
            while (iter.hasNext()) {
                Object s = iter.next();
                if (s != null) list.add(s);
            }
        } catch (Exception ignored) {}
    }

    /**
     * 查找管理该船坞 BlockPos 的 Ship。客户端必须走 VSGameUtilsKt / ClientLevel 路径。
     * 专用服上 VSGameUtilsKt 可能因 DistCleaner 不可用，回退：船坞 chunkClaim；
     * 世界坐标不再每查询扫全舰 AABB（岸基雷达会把 TPS 打穿）。API 完全不可用时才用本 tick 缓存的世界盒。
     * <p>
     * 注意：此方法返回 {@code ShipData}（getAllShips）。推力/attachment 必须改走
     * {@link #getLoadedShipManagingPos} / {@link #asLoadedServerShip}。
     */
    public static Object getShipManagingPos(Level level, BlockPos pos) {
        return getShipManagingPos(level, pos, false);
    }

    private static Object getShipManagingPos(Level level, BlockPos pos, boolean skipPrecheck) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level) || pos == null) return null;
        if (!skipPrecheck && vsApiResolved && !ShipyardBand.maybeShipyardBlock(pos.getX(), pos.getZ())) {
            LookupStats.prechecked();
            return null;
        }
        Object hit = posCacheGet(level, pos);
        if (hit == POS_MISS) return null;
        if (hit != null) return hit;
        Object found = lookupShipManagingPosUncached(level, pos);
        posCachePut(level, pos, found);
        return found;
    }

    private static Object posCacheGet(Level level, BlockPos pos) {
        PosCache c = POS_CACHE.get();
        long gt = safeGameTime(level);
        if (c.level != level || c.gameTime != gt) {
            c.level = level;
            c.gameTime = gt;
            c.map.clear();
            return null;
        }
        Object hit = c.map.get(pos.asLong());
        if (hit != null) LookupStats.cacheHit();
        return hit;
    }

    private static void posCachePut(Level level, BlockPos pos, Object ship) {
        PosCache c = POS_CACHE.get();
        long gt = safeGameTime(level);
        if (c.level != level || c.gameTime != gt) {
            c.level = level;
            c.gameTime = gt;
            c.map.clear();
        }
        c.map.put(pos.asLong(), ship == null ? POS_MISS : ship);
    }

    /**
     * 地面 BlockPos：VS API 说无船就结束。旧回退会扫全服舰世界 AABB，
     * 岸基雷达每个 tick × 每个玩家都在反射 getDouble，TPS 会掉；船上走船坞索引所以不明显。
     */
    private static Object lookupShipManagingPosUncached(Level level, BlockPos pos) {
        boolean apiAnswered = false;
        try {
            if (level instanceof ServerLevel sl && m_vsGetShipManagingPosServer != null) {
                Object ship = invokeShipLookup(m_vsGetShipManagingPosServer, sl, pos);
                apiAnswered = true;
                if (ship != null) return ship;
            }
        } catch (Throwable ignored) {}
        try {
            if (m_vsGetShipManagingPosBlock != null) {
                Object ship = invokeShipLookup(m_vsGetShipManagingPosBlock, level, pos);
                apiAnswered = true;
                if (ship != null) return ship;
            }
        } catch (Throwable ignored) {}
        try {
            String levelName = level.getClass().getName();
            if (m_vsGetShipManagingPosClient != null && levelName.contains("ClientLevel")) {
                Object ship = invokeShipLookup(m_vsGetShipManagingPosClient, level, pos);
                apiAnswered = true;
                if (ship != null) return ship;
            }
        } catch (Throwable ignored) {}
        try {
            if (m_vsGetShipManagingPosLevel != null) {
                Object ship = invokeShipLookup(m_vsGetShipManagingPosLevel, level, pos);
                apiAnswered = true;
                if (ship != null) return ship;
            }
        } catch (Throwable ignored) {}

        boolean likelyShipyard = Math.abs(pos.getX()) > 100_000 || Math.abs(pos.getZ()) > 100_000;
        // 世界坐标且 VS 已明确无船：不要再用舰体世界盒二次猜测。
        if (!likelyShipyard && apiAnswered) {
            return null;
        }

        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        TickIndex idx = ensureIndex(level);
        Object byChunk = idx.chunkToShip.get(ChunkPos.asLong(chunkX, chunkZ));
        if (byChunk != null) return byChunk;
        if (likelyShipyard) return null;

        // DistCleaner：API 不可用时，用本 tick 已缓存的世界盒（不再每查询反射 getDouble）
        ensureWorldBoxes(idx);
        Vec3 probe = new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        List<AABB> boxes = idx.worldAabbs;
        List<Object> ships = idx.worldBoxShips;
        if (boxes == null || ships == null) return null;
        int n = Math.min(boxes.size(), ships.size());
        for (int i = 0; i < n; i++) {
            AABB aabb = boxes.get(i);
            if (aabb != null && aabb.inflate(0.5).contains(probe)) {
                return ships.get(i);
            }
        }
        return null;
    }

    /**
     * VS 2.3 专用服推力必须挂在 {@code LoadedServerShip}/{@code ShipObjectServer} 上。
     * {@link #getShipManagingPos} 走 {@code getAllShips()}，返回的是 {@code ShipData}：
     * {@code saveAttachment} 只写入存档 map，不会进物理线程的 {@code forceInducers}。
     * 单人改速度看起来像有推力，专用服物理线程会覆盖，表现为完全没力。
     */
    public static Object getLoadedShipManagingPos(Level level, BlockPos pos) {
        return getLoadedShipManagingPos(level, pos, false);
    }

    private static Object getLoadedShipManagingPos(Level level, BlockPos pos, boolean skipPrecheck) {
        if (!isVS2Present() || !isLiveMinecraftLevel(level) || pos == null) return null;
        if (!skipPrecheck && vsApiResolved && !ShipyardBand.maybeShipyardBlock(pos.getX(), pos.getZ())) {
            LookupStats.prechecked();
            return null;
        }
        LookupStats.loadedCall();
        try {
            if (level instanceof ServerLevel sl && m_vsGetShipObjectManagingPosServer != null) {
                Object loaded = invokeShipLookup(m_vsGetShipObjectManagingPosServer, sl, pos);
                if (loaded != null) return loaded;
            }
            if (m_vsGetShipManagingPosLevel != null) {
                Object loaded = invokeShipLookup(m_vsGetShipManagingPosLevel, level, pos);
                if (loaded != null) return loaded;
            }
        } catch (Throwable ignored) {}
        return asLoadedServerShip(getShipManagingPos(level, pos, skipPrecheck));
    }

    private static Object invokeShipLookup(Method m, Object... args) throws Throwable {
        LookupStats.reflectCall();
        Object r = m.invoke(null, args);
        vsApiResolved = true;
        return r;
    }

    public static boolean vsApiResolved() {
        return vsApiResolved;
    }

    public static void resetLookupHotpath() {
        vsApiResolved = false;
        LookupStats.reset();
    }

    /**
     * Compare the live entry (with precheck) to the old path (precheck skipped, POS_CACHE still readable).
     * Used only by {@code /radar_diag vslookup selftest}.
     */
    public static String lookupSelftest(Level level, BlockPos origin, int n) {
        if (level == null || origin == null || n <= 0) return "vslookup selftest: bad args";
        RandomSource rng = RandomSource.create(level.getGameTime() ^ (long) n * 0x9E3779B97F4A7C15L);
        int mismatch = 0;
        BlockPos first = null;
        String firstKind = "";
        int around = n / 2;
        for (int i = 0; i < n; i++) {
            BlockPos p;
            if (i < around) {
                p = origin.offset(rng.nextInt(1025) - 512, rng.nextInt(17) - 8, rng.nextInt(1025) - 512);
            } else {
                p = bandNearbyBlock(rng);
            }
            Object neuM = getShipManagingPos(level, p, false);
            Object oldM = getShipManagingPos(level, p, true);
            Object neuL = getLoadedShipManagingPos(level, p, false);
            Object oldL = getLoadedShipManagingPos(level, p, true);
            boolean badM = !sameLookup(neuM, oldM);
            boolean badL = !sameLookup(neuL, oldL);
            if (badM || badL) {
                mismatch++;
                if (first == null) {
                    first = p;
                    firstKind = badM ? "managing" : "loaded";
                }
            }
        }
        String firstTxt = first == null ? "-" : (firstKind + " " + first.getX() + "," + first.getY() + "," + first.getZ());
        return "vslookup selftest n=" + n
                + " mismatch=" + mismatch
                + " first=" + firstTxt
                + " skipPrecheck still reads POS_CACHE; precheck does not write it"
                + " api=" + vsApiResolved
                + " " + ShipyardBand.status();
    }

    private static BlockPos bandNearbyBlock(RandomSource rng) {
        int ix;
        int iz;
        if (rng.nextBoolean()) {
            int[] xEdge = {ShipyardBand.VS_MIN_CLAIM_X - 1, ShipyardBand.VS_MIN_CLAIM_X, ShipyardBand.VS_MAX_CLAIM_X_EXCL - 1, ShipyardBand.VS_MAX_CLAIM_X_EXCL};
            ix = xEdge[rng.nextInt(xEdge.length)];
            iz = ShipyardBand.VS_MIN_CLAIM_Z + rng.nextInt(Math.max(1, ShipyardBand.VS_MAX_CLAIM_Z_EXCL - ShipyardBand.VS_MIN_CLAIM_Z));
        } else {
            int[] zEdge = {ShipyardBand.VS_MIN_CLAIM_Z - 1, ShipyardBand.VS_MIN_CLAIM_Z, ShipyardBand.VS_MAX_CLAIM_Z_EXCL - 1, ShipyardBand.VS_MAX_CLAIM_Z_EXCL};
            ix = ShipyardBand.VS_MIN_CLAIM_X + rng.nextInt(Math.max(1, ShipyardBand.VS_MAX_CLAIM_X_EXCL - ShipyardBand.VS_MIN_CLAIM_X));
            iz = zEdge[rng.nextInt(zEdge.length)];
        }
        int cx = (ix << ShipyardBand.VS_CLAIM_SHIFT) + rng.nextInt(1 << ShipyardBand.VS_CLAIM_SHIFT);
        int cz = (iz << ShipyardBand.VS_CLAIM_SHIFT) + rng.nextInt(1 << ShipyardBand.VS_CLAIM_SHIFT);
        int x = (cx << 4) + rng.nextInt(16);
        int z = (cz << 4) + rng.nextInt(16);
        return new BlockPos(x, 64, z);
    }

    private static boolean sameLookup(Object a, Object b) {
        if (a == b) return true;
        if (a == null || b == null) return false;
        long ia = getShipId(a);
        long ib = getShipId(b);
        return ia != 0L && ia == ib;
    }

    public static boolean isLoadedServerShip(Object ship) {
        if (ship == null) return false;
        String n = ship.getClass().getName();
        if ("org.valkyrienskies.core.impl.game.ships.ShipObjectServer".equals(n)) return true;
        if (n.endsWith(".ShipObjectServer")) return true;
        for (Class<?> iface : ship.getClass().getInterfaces()) {
            if ("org.valkyrienskies.core.api.ships.LoadedServerShip".equals(iface.getName())) {
                return true;
            }
        }
        Class<?> cur = ship.getClass();
        while (cur != null && cur != Object.class) {
            for (Class<?> iface : cur.getInterfaces()) {
                if ("org.valkyrienskies.core.api.ships.LoadedServerShip".equals(iface.getName())) {
                    return true;
                }
            }
            cur = cur.getSuperclass();
        }
        return false;
    }

    /** 把 {@code ShipData}/{@code ServerShip} 解析成物理线程真正用的 {@code ShipObjectServer}。 */
    public static Object asLoadedServerShip(Object ship) {
        if (ship == null) return null;
        if (isLoadedServerShip(ship)) return ship;
        long id = getShipId(ship);
        if (id <= 0L) return null;
        return getLoadedShipById(id);
    }

    public static Object getLoadedShipById(long shipId) {
        if (!isVS2Present() || shipId <= 0L) return null;
        try {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) return null;
            for (ServerLevel level : server.getAllLevels()) {
                Object found = getLoadedShipById(level, shipId);
                if (found != null) return found;
            }
        } catch (Throwable ignored) {}
        return null;
    }

    /** Current loaded membership only. Enumerating ShipData would include unloaded and stored hulls. */
    static List<Object> loadedShipSnapshot(Level level) {
        List<Object> ships = new ArrayList<>();
        if (!isVS2Present() || !isLiveMinecraftLevel(level)) return ships;
        try {
            Object loaded = loadedShipCollection(level);
            if (loaded != null) appendShips(loaded, ships);
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return ships;
        }
        return ships;
    }

    private static Object loadedShipCollection(Level level) throws ReflectiveOperationException {
        Object world = invokeShipObjectWorld(level);
        return world == null ? null
                : classMethod(SW_GET_LOADED_SHIPS, world.getClass(), "getLoadedShips").invoke(world);
    }

    public static Object getLoadedShipById(Level level, long shipId) {
        if (!isVS2Present() || level == null || shipId <= 0L) return null;
        try {
            Object loaded = loadedShipCollection(level);
            if (loaded == null) return null;
            Object found = classMethod(LOADED_SHIPS_GET_BY_ID, loaded.getClass(), "getById", long.class)
                    .invoke(loaded, shipId);
            if (found instanceof java.util.Optional<?> opt) {
                found = opt.orElse(null);
            }
            return found;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method classMethod(Map<Class<?>, Method> cache, Class<?> owner, String name,
                                      Class<?>... params) throws NoSuchMethodException {
        Method m = cache.get(owner);
        if (m == null) {
            m = owner.getMethod(name, params);
            cache.put(owner, m);
        }
        return m;
    }

    private static Object invokeShipObjectWorld(Level level) {
        if (level == null) return null;
        try {
            Method getWorld = m_levelGetShipWorld != null ? m_levelGetShipWorld : m_serverLevelGetShipWorld;
            if (getWorld != null && getWorld.getDeclaringClass().isInstance(level)) {
                return getWorld.invoke(level);
            }
        } catch (Throwable ignored) {}
        try {
            return level.getClass().getMethod("getShipObjectWorld").invoke(level);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean chunkClaimContains(Object ship, int chunkX, int chunkZ) {
        if (ship == null) return false;
        try {
            Object claim = m_getChunkClaim != null
                    ? m_getChunkClaim.invoke(ship)
                    : ship.getClass().getMethod("getChunkClaim").invoke(ship);
            if (claim == null) return false;

            if (m_chunkClaimContains != null && m_chunkClaimContains.getParameterCount() == 2) {
                try {
                    return Boolean.TRUE.equals(m_chunkClaimContains.invoke(claim, chunkX, chunkZ));
                } catch (Throwable ignored) {}
            }

            Class<?> cc = claim.getClass();
            try {
                Method m = cc.getMethod("contains", int.class, int.class);
                return Boolean.TRUE.equals(m.invoke(claim, chunkX, chunkZ));
            } catch (NoSuchMethodException ignored) {}

            for (Method m : cc.getMethods()) {
                if (!"contains".equals(m.getName()) || m.getParameterCount() != 2) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p[0].isPrimitive() && p[1].isPrimitive()) {
                    try {
                        return Boolean.TRUE.equals(m.invoke(claim, chunkX, chunkZ));
                    } catch (Throwable ignored) {}
                }
            }

            Integer x0 = claimInt(claim, "getX", "x", "getXStart", "xStart");
            Integer z0 = claimInt(claim, "getZ", "z", "getZStart", "zStart");
            if (x0 == null || z0 == null) return false;
            int diameter = 16;
            Integer d = claimInt(claim, "getSize", "getDiameter");
            if (d != null && d > 0 && d <= 64) diameter = d;
            Integer xEnd = claimInt(claim, "getXEnd", "xEnd");
            Integer zEnd = claimInt(claim, "getZEnd", "zEnd");
            int maxX = xEnd != null ? xEnd : x0 + diameter - 1;
            int maxZ = zEnd != null ? zEnd : z0 + diameter - 1;
            return chunkX >= Math.min(x0, maxX) && chunkX <= Math.max(x0, maxX)
                    && chunkZ >= Math.min(z0, maxZ) && chunkZ <= Math.max(z0, maxZ);
        } catch (Exception e) {
            return false;
        }
    }

    public static Vec3 getShipPos(Object ship) {
        if (!isVS2Present() || ship == null) return null;

        // 船坞 AABB → 世界：与 getBlockWorldPos 同一条变换链，最抗「AABB/transform 吐船坞坐标」污染。
        // 旧逻辑在 transform 与 AABB 都错成 ~500 且彼此接近时会误判为「一致」并采用错误值。
        Vec3 fromYard = shipyardAabbCenterToWorld(ship);
        if (fromYard != null) {
            // 若 transform 与 yard 接近，可任选；yard 优先保证和船上方块坐标一致
            // spark 11-03 (getShipPos 0.45 %): the two reads below are side-effect-free getters, only needed when yard is null.
            return fromYard;
        }
        Vec3 fromTransform = readPositionInWorld(ship);
        Vec3 fromAabb = readWorldAabbCenter(ship);
        if (fromTransform != null) {
            // transform 与 AABB 都在时：若差过大，宁可相信 transform（TAOV 用法）
            if (fromAabb != null && fromTransform.distanceToSqr(fromAabb) <= 250_000.0) {
                return fromAabb;
            }
            return fromTransform;
        }
        return fromAabb;
    }

    /** 公开：火控等需要「强制世界坐标」时直接走船坞变换。 */
    public static Vec3 getShipPosFromShipyard(Object ship) {
        return shipyardAabbCenterToWorld(ship);
    }

    /**
     * 只读 {@code transform.positionInWorld}，不做船坞 AABB 校正。
     * TAOV {@code AiBoundFakePlayer} 每 tick 用这个值 {@code teleportTo}；
     * {@link #getShipPos} 会优先船坞中心，漏掉已经炸裂的 Y。
     */
    public static Vec3 getRawPositionInWorld(Object ship) {
        return readPositionInWorld(ship);
    }

    /**
     * {@code transform.positionInWorld} of the ship's tick transform, never the client render transform (which VS moves to
     * each frame's partial tick). For per-tick speed sampling (SonicBoomClient): render positions sampled on the tick clock
     * read frame-to-frame jitter as speed noise.
     */
    public static Vec3 getTickPositionInWorld(Object ship) {
        if (!isVS2Present() || ship == null || m_getTransform == null || m_getPositionInWorld == null) return null;
        try {
            Object transform = TRANSFORM.read(ship);
            Object vec = transform == null ? null : WORLD_POSITION.read(transform);
            if (vec == null) return null;
            double x = vecCoord(vec, "x"), y = vecCoord(vec, "y"), z = vecCoord(vec, "z");
            return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) ? new Vec3(x, y, z) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static Vec3 readPositionInWorld(Object ship) {
        if (m_getPositionInWorld == null) return null;
        try {
            Object transform = resolveShipTransform(ship);
            if (transform == null && m_getTransform != null) {
                transform = TRANSFORM.read(ship);
            }
            if (transform == null) return null;
            Object vec = WORLD_POSITION.read(transform);
            if (vec == null) return null;
            double x = vecCoord(vec, "x");
            double y = vecCoord(vec, "y");
            double z = vecCoord(vec, "z");
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return null;
            return new Vec3(x, y, z);
        } catch (Exception e) {
            return null;
        }
    }

    private static Vec3 readWorldAabbCenter(Object ship) {
        if (m_getWorldAABB == null) return null;
        try {
            Object aabb = m_getWorldAABB.invoke(ship);
            if (aabb == null) return null;
            double minX = getDouble(aabb, "minX");
            double minY = getDouble(aabb, "minY");
            double minZ = getDouble(aabb, "minZ");
            double maxX = getDouble(aabb, "maxX");
            double maxY = getDouble(aabb, "maxY");
            double maxZ = getDouble(aabb, "maxZ");
            if (!(maxX >= minX && maxY >= minY && maxZ >= minZ)) return null;
            double cx = (minX + maxX) / 2.0;
            double cy = (minY + maxY) / 2.0;
            double cz = (minZ + maxZ) / 2.0;
            if (!Double.isFinite(cx) || !Double.isFinite(cy) || !Double.isFinite(cz)) return null;
            return new Vec3(cx, cy, cz);
        } catch (Exception e) {
            return null;
        }
    }

    private static Vec3 shipyardAabbCenterToWorld(Object ship) {
        AABB yard = getShipyardAABB(ship);
        if (yard == null) return null;
        return shipyardPosToWorld(ship,
                (yard.minX + yard.maxX) * 0.5,
                (yard.minY + yard.maxY) * 0.5,
                (yard.minZ + yard.maxZ) * 0.5);
    }

    public static double getMass(Object ship) {
        if (!isVS2Present() || m_getMass == null) return 100000.0;
        try {
            return ((Number) m_getMass.invoke(ship)).doubleValue();
        } catch (Exception e) {
            return 100000.0;
        }
    }

    /**
     * 设置 VS2 Ship 的速度（用于 EMP 等效果）。
     * 尝试 setVelocity(Vector3d) 或 applyInvariantVel(Vector3d)。
     */
    public static void setShipVelocity(Object ship, Vec3 velocity) {
        setShipVelocity(ship, velocity, true);
    }

    /** 压测高频路径：不打日志，避免每 tick × 多船刷屏。 */
    public static void setShipVelocityQuiet(Object ship, Vec3 velocity) {
        setShipVelocity(ship, velocity, false);
    }

    private static void setShipVelocity(Object ship, Vec3 velocity, boolean log) {
        if (!isVS2Present() || ship == null) return;
        if (velocity == null) velocity = Vec3.ZERO;
        if (!Double.isFinite(velocity.x) || !Double.isFinite(velocity.y) || !Double.isFinite(velocity.z)) {
            velocity = Vec3.ZERO;
        }
        try {
            Class<?> vector3dClass = Class.forName("org.joml.Vector3d");
            Object vec = vector3dClass.getConstructor(double.class, double.class, double.class)
                    .newInstance(velocity.x, velocity.y, velocity.z);
            Method m = ship.getClass().getMethod("setVelocity", vector3dClass);
            m.setAccessible(true);
            m.invoke(ship, vec);
            if (log) agentDbg("setShipVelocity OK");
        } catch (Exception e) {
            try {
                Class<?> vector3dClass = Class.forName("org.joml.Vector3d");
                Object vec = vector3dClass.getConstructor(double.class, double.class, double.class)
                        .newInstance(velocity.x, velocity.y, velocity.z);
                Method m = ship.getClass().getMethod("applyInvariantVel", vector3dClass);
                m.setAccessible(true);
                m.invoke(ship, vec);
                if (log) agentDbg("setShipVelocity via applyInvariantVel OK");
            } catch (Exception e2) {
                if (log) agentDbgWarn("setShipVelocity failed: " + e2.getMessage());
            }
        }
    }

    /** 姿态/速度是否有限（供非法力隔离） */
    /**
     * 姿态/速度是否「已证实非法」。
     * 查不到坐标/速度 ≠ 非法（专用服反射偶发失败时绝不能误隔离，否则推力永久假死）。
     */
    public static boolean isShipPhysicallyValid(Object ship) {
        if (ship == null) return true;
        Vec3 pos = getShipPos(ship);
        if (pos != null && (!Double.isFinite(pos.x) || !Double.isFinite(pos.y) || !Double.isFinite(pos.z))) {
            return false;
        }
        Vec3 vel = getShipVelocity(ship);
        if (vel != null && (!Double.isFinite(vel.x) || !Double.isFinite(vel.y) || !Double.isFinite(vel.z))) {
            return false;
        }
        return true;
    }

    /**
     * EMP 效果：将范围内所有 VS2 船只的速度按比例衰减。
     * @param level 世界
     * @param center 爆炸中心
     * @param radius 影响半径
     * @param dampeningFactor 速度衰减因子（0.5 = 减半，0.0 = 归零）
     * @return 受影响的船只数量
     */
    public static int applyEmpBlast(Level level, Vec3 center, double radius, double dampeningFactor) {
        if (!isVS2Present() || !(level instanceof ServerLevel)) return 0;
        double radiusSq = radius * radius;
        int affected = 0;
        for (Object ship : getAllShips(level)) {
            Vec3 shipPos = getShipPos(ship);
            if (shipPos == null) continue;
            if (shipPos.distanceToSqr(center) <= radiusSq) {
                Vec3 vel = getShipVelocity(ship);
                Vec3 newVel = vel.scale(dampeningFactor);
                setShipVelocity(ship, newVel);
                affected++;
                agentDbg("EMP hit ship#" + getShipId(ship) + " vel=" + vel + " -> " + newVel);
            }
        }
        return affected;
    }

    public static Vec3 getShipVelocity(Object ship) {
        if (!isVS2Present() || m_getVelocity == null) return Vec3.ZERO;
        if (ship != null && !KinematicShipVelocity.isEmpty()) {
            Vec3 kinematic = KinematicShipVelocity.get(getShipId(ship)); // static + teleported: its computed flight
            if (kinematic != null) return kinematic;
        }
        try {
            Object vec;
            if (velocityGetter == null) {
                vec = m_getVelocity.invoke(ship);
            } else {
                try { vec = (org.joml.Vector3dc) velocityGetter.invokeExact(ship); }
                catch (Throwable failure) { return Vec3.ZERO; } // Method.invoke wrapped target failures.
            }
            if (vec == null) return Vec3.ZERO;
            // Custom vectors can expose different fields and getters. Preserve their old resolution order.
            if (vec.getClass() == org.joml.Vector3d.class) {
                org.joml.Vector3d v = (org.joml.Vector3d) vec;
                return new Vec3(v.x, v.y, v.z);
            }
            double x = vecCoord(vec, "x");
            double y = vecCoord(vec, "y");
            double z = vecCoord(vec, "z");
            return new Vec3(x, y, z);
        } catch (Exception e) { return Vec3.ZERO; }
    }

    /** 船体角速度（世界系，rad/s）；无 API 时 ZERO。 */
    public static Vec3 getShipOmega(Object ship) {
        if (!isVS2Present() || m_getOmega == null || ship == null) return Vec3.ZERO;
        if (!KinematicShipVelocity.isEmpty() && KinematicShipVelocity.has(getShipId(ship))) return Vec3.ZERO;
        try {
            Object vec = m_getOmega.invoke(ship);
            double x = vecCoord(vec, "x");
            double y = vecCoord(vec, "y");
            double z = vecCoord(vec, "z");
            return new Vec3(x, y, z);
        } catch (Exception e) { return Vec3.ZERO; }
    }

    /**
     * 发射点世界速度 = 质心线速度 + ω×r（m/s）。
     * r 取世界系相对质心；与 TAOV IAITarget 同构的简化版。
     */
    public static Vec3 getPointWorldVelocity(Object ship, Vec3 worldPoint) {
        if (ship == null || worldPoint == null) return Vec3.ZERO;
        Vec3 lin = getShipVelocity(ship);
        Vec3 com = getShipPos(ship);
        if (com == null) return lin;
        Vec3 omega = getShipOmega(ship);
        if (omega.lengthSqr() < 1.0e-12) return lin;
        Vec3 r = worldPoint.subtract(com);
        Vec3 tang = omega.cross(r);
        return lin.add(tang);
    }

    public static AABB getShipAABB(Object ship) {
        AABB box = readWorldAabbUnchecked(ship);
        if (box == null) return null;
        // 一角在船坞、一角在主世界：专用服会拿它做 getEntities，VS mixin 丢空列表并 new Exception。
        if (aabbMixesShipyardAndWorld(box)) return null;
        return box;
    }

    /** 原样读 {@code Ship.getWorldAABB()}，含混合船坞盒。碰撞 mixin 用来丢掉这种船。 */
    public static boolean shipWorldAabbMixesShipyardAndWorld(Object ship) {
        return aabbMixesShipyardAndWorld(readWorldAabbUnchecked(ship));
    }

    @javax.annotation.Nullable
    private static AABB readWorldAabbUnchecked(Object ship) {
        if (!isVS2Present() || ship == null) return null;
        try {
            Object aabb = null;
            if (m_getWorldAABB != null) aabb = m_getWorldAABB.invoke(ship);
            else if (m_getAABB != null) aabb = m_getAABB.invoke(ship);
            else return null;
            if (aabb == null) return null;
            if (aabb instanceof AABB mc) {
                return mc;
            }
            double minX = getDouble(aabb, "minX");
            double minY = getDouble(aabb, "minY");
            double minZ = getDouble(aabb, "minZ");
            double maxX = getDouble(aabb, "maxX");
            double maxY = getDouble(aabb, "maxY");
            double maxZ = getDouble(aabb, "maxZ");
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * VS {@code Get Entities Mixin} 在 AABB 边长约 1000+ 时抛 Exception 并返回空列表。
     * 大船 RWR 用整船盒去 getEntities 会把 TPS 打穿，随后 physics frame queue 崩。
     */
    public static boolean aabbMixesShipyardAndWorld(AABB box) {
        if (box == null) return false;
        return VsEntityQueryBox.mixesShipyardAndWorld(box.minX, box.minZ, box.maxX, box.maxZ);
    }

    /** VS Get Entities Mixin：边长约 1000+ 会 new Exception 并返回空列表。 */
    public static boolean aabbTooBigForVsGetEntities(AABB box) {
        if (box == null) return true;
        return VsEntityQueryBox.tooBig(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
    }

    /** 分块查询用的单片边长，必须低于 mixin 的 ~1000。 */
    public static final double VS_GET_ENTITIES_TILE = 800.0;
    private static final double VS_GET_ENTITIES_SPAN_CAP = 8192.0;

    /**
     * 专用服 VS mixin 对边长≳1000 的 getEntities 会 new Exception 并丢空列表。
     * 超大盒切成 ≤800 的片再查；混合船坞盒直接跳过。
     */
    public static void forEachVsSafeTile(AABB box, Consumer<AABB> fn) {
        if (box == null || fn == null) return;
        if (!Double.isFinite(box.minX) || !Double.isFinite(box.maxX)
                || !Double.isFinite(box.minY) || !Double.isFinite(box.maxY)
                || !Double.isFinite(box.minZ) || !Double.isFinite(box.maxZ)) {
            return;
        }
        if (aabbMixesShipyardAndWorld(box)) return;
        if (box.getXsize() > VS_GET_ENTITIES_SPAN_CAP
                || box.getYsize() > VS_GET_ENTITIES_SPAN_CAP
                || box.getZsize() > VS_GET_ENTITIES_SPAN_CAP) {
            return;
        }
        if (!aabbTooBigForVsGetEntities(box)) {
            fn.accept(box);
            return;
        }
        double tile = VS_GET_ENTITIES_TILE;
        for (double x = box.minX; x < box.maxX; x += tile) {
            double xe = Math.min(x + tile, box.maxX);
            for (double y = box.minY; y < box.maxY; y += tile) {
                double ye = Math.min(y + tile, box.maxY);
                for (double z = box.minZ; z < box.maxZ; z += tile) {
                    double ze = Math.min(z + tile, box.maxZ);
                    AABB t = new AABB(x, y, z, xe, ye, ze);
                    if (aabbTooBigForVsGetEntities(t) || aabbMixesShipyardAndWorld(t)) continue;
                    fn.accept(t);
                }
            }
        }
    }

    public static <T extends Entity> List<T> getEntitiesOfClassSafe(
            Level level, Class<T> type, AABB box, Predicate<? super T> pred) {
        List<T> out = new ArrayList<>();
        if (level == null || type == null || box == null) return out;
        Predicate<? super T> p = pred == null ? e -> true : pred;
        Set<Integer> seen = new HashSet<>();
        forEachVsSafeTile(box, tile -> {
            for (T e : level.getEntitiesOfClass(type, tile, p)) {
                if (e != null && seen.add(e.getId())) out.add(e);
            }
        });
        return out;
    }

    public static List<Entity> getEntitiesSafe(Level level, AABB box, Predicate<? super Entity> pred) {
        List<Entity> out = new ArrayList<>();
        if (level == null || box == null) return out;
        Predicate<? super Entity> p = pred == null ? EntitySelector.NO_SPECTATORS : pred;
        Set<Integer> seen = new HashSet<>();
        forEachVsSafeTile(box, tile -> {
            for (Entity e : level.getEntities((Entity) null, tile, p)) {
                if (e != null && seen.add(e.getId())) out.add(e);
            }
        });
        return out;
    }

    public static void forPlayersNearShip(ServerLevel sl, Vec3 center, double dx, double dy, double dz,
            java.util.function.Consumer<ServerPlayer> fn) {
        if (sl == null || center == null || fn == null) return;
        double hx = Math.max(2.0, dx * 0.5 + 2.0);
        double hy = Math.max(2.0, dy * 0.5 + 2.0);
        double hz = Math.max(2.0, dz * 0.5 + 2.0);
        for (ServerPlayer p : sl.players()) {
            if (p == null || !p.isAlive()) continue;
            Vec3 pos = p.position();
            if (Math.abs(pos.x - center.x) > hx) continue;
            if (Math.abs(pos.y - center.y) > hy) continue;
            if (Math.abs(pos.z - center.z) > hz) continue;
            fn.accept(p);
        }
    }

    /**
     * Shipyard 局部 AABB（建造坐标）。失败不回退世界 AABB，避免把世界盒当船坞用。
     */
    public static AABB getShipyardAABB(Object ship) {
        return getShipyardAabbStrict(ship);
    }

    @javax.annotation.Nullable
    private static AABB getShipyardAabbStrict(Object ship) {
        if (!isVS2Present() || ship == null) return null;
        try {
            Method m = m_getShipYardAabb;
            if (m == null) {
                m = ship.getClass().getMethod("getShipAABB");
                m_getShipYardAabb = m;
            }
            Object aabb = m.invoke(ship);
            if (aabb == null) return null;
            if (aabb instanceof AABB mc) return mc;
            double minX = invokeNumber(aabb, "minX");
            double minY = invokeNumber(aabb, "minY");
            double minZ = invokeNumber(aabb, "minZ");
            double maxX = invokeNumber(aabb, "maxX");
            double maxY = invokeNumber(aabb, "maxY");
            double maxZ = invokeNumber(aabb, "maxZ");
            if (maxX <= minX) maxX = minX + 1;
            if (maxY <= minY) maxY = minY + 1;
            if (maxZ <= minZ) maxZ = minZ + 1;
            if (!Double.isFinite(minX) || !Double.isFinite(maxX)
                    || !Double.isFinite(minZ) || !Double.isFinite(maxZ)) {
                return null;
            }
            return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        } catch (Exception e) {
            return null;
        }
    }

    private static double invokeNumber(Object obj, String name) throws Exception {
        return getDouble(obj, name);
    }

    public static Object getShipById(Level level, long shipId) {
        if (!isVS2Present() || shipId == 0) return null;
        Object loaded = getLoadedShipById(level, shipId);
        if (loaded != null) return loaded;
        for (Object ship : getAllShips(level)) {
            if (getShipId(ship) == shipId) return ship;
        }
        return null;
    }

    /**
     * Field-or-getter per receiver class and member name. Spark 11-03 (getDouble 0.79 % of the busy server thread): the key used to
     * be built as {@code className + '#' + name} on every read (a string concat and its hash, for each coordinate of each ship);
     * now a ClassValue (no Class leak) holding a map by name. Same resolution order, same accessor, same exceptions.
     */
    private static final ClassValue<ConcurrentHashMap<String, Object>> NUM_ACCESS = new NumAccessByClass();

    private static double getDouble(Object obj, String name) throws Exception {
        Class<?> c = obj.getClass();
        ConcurrentHashMap<String, Object> byName = NUM_ACCESS.get(c);
        String key = name;
        Object acc = byName.get(key);
        if (acc instanceof java.lang.invoke.MethodHandle getter) return NumAccessByClass.read(getter, obj);
        if (acc instanceof Field f) {
            return ((Number) f.get(obj)).doubleValue();
        }
        if (acc instanceof Method m) {
            return ((Number) m.invoke(obj)).doubleValue();
        }
        try {
            Field f = c.getField(name);
            f.setAccessible(true);
            byName.put(key, NumAccessByClass.fieldAccessor(f));
            return ((Number) f.get(obj)).doubleValue();
        } catch (Exception ex) {
            Method m = c.getMethod(name);
            m.setAccessible(true);
            byName.put(key, m);
            return ((Number) m.invoke(obj)).doubleValue();
        }
    }

    private static double vecCoord(Object vec, String name) throws Exception {
        return getDouble(vec, name);
    }

    private static final class JomlXform {
        Class<?> vec3d;
        Class<?> vec3dc;
        Constructor<?> xyz;
        Constructor<?> empty;
        ClassLoader boundCl;
        Method transformPosition;
        Method transform;
        Class<?> matrixClz;
        void ensure(Object ctx) throws Exception {
            ClassLoader cl = ctx != null ? ctx.getClass().getClassLoader() : VS2ReflectionHelper.class.getClassLoader();
            if (cl == null) cl = VS2ReflectionHelper.class.getClassLoader();
            if (vec3d != null && boundCl == cl) return;
            boundCl = cl;
            vec3d = Class.forName("org.joml.Vector3d", true, cl);
            vec3dc = Class.forName("org.joml.Vector3dc", true, cl);
            xyz = vec3d.getConstructor(double.class, double.class, double.class);
            empty = vec3d.getConstructor();
            transformPosition = null;
            transform = null;
            matrixClz = null;
        }

        Vec3 transform(Object matrix, double x, double y, double z) throws Exception {
            // Matrix4d's vector overload delegates to this scalar overload. Other implementations may override it.
            if (matrix != null && matrix.getClass() == org.joml.Matrix4d.class) {
                org.joml.Vector3d out = ((org.joml.Matrix4d) matrix).transformPosition(x, y, z, new org.joml.Vector3d());
                return new Vec3(out.x, out.y, out.z);
            }
            if (matrix == null) return null;
            if (matrix instanceof org.joml.Matrix4dc affine) {
                org.joml.Vector3d out = affine.transformPosition(new org.joml.Vector3d(x,y,z), new org.joml.Vector3d());
                return new Vec3(out.x, out.y, out.z);
            }
            ensure(matrix);
            Object in = xyz.newInstance(x, y, z);
            Object out = empty.newInstance();
            if (matrixClz != matrix.getClass()) {
                matrixClz = matrix.getClass();
                transformPosition = null;
                transform = null;
                try {
                    transformPosition = matrixClz.getMethod("transformPosition", vec3dc, vec3d);
                } catch (NoSuchMethodException ignored) {
                    transform = matrixClz.getMethod("transform", vec3d, vec3d);
                }
            }
            if (transformPosition != null) transformPosition.invoke(matrix, in, out);
            else if (transform != null) transform.invoke(matrix, in, out);
            else return null;
            return new Vec3(vecCoord(out, "x"), vecCoord(out, "y"), vecCoord(out, "z"));
        }
    }

    private static final JomlXform JOML = new JomlXform();

    public static long getShipId(Object ship) {
        if (!isVS2Present() || m_getId == null || ship == null) return -1;
        if (directShipId && ship instanceof org.valkyrienskies.core.api.ships.Ship typed) {
            try { return typed.getId(); }
            catch (Throwable failure) { return -1; }
        }
        try {
            Object id = m_getId.invoke(ship);
            return coerceShipId(id);
        } catch (Exception e) {
            return -1;
        }
    }

    /** VS2 可能返回 long / Number / ShipId，统一成 long */
    public static long coerceShipId(Object id) {
        if (id == null) return -1;
        if (id instanceof Number n) return n.longValue();
        for (String method : new String[]{"toLong", "getId", "longValue"}) {
            try {
                Object v = id.getClass().getMethod(method).invoke(id);
                if (v instanceof Number n) return n.longValue();
                if (v != null && v != id) {
                    long nested = coerceShipId(v);
                    if (nested > 0) return nested;
                }
            } catch (Exception ignored) {}
        }
        String s = id.toString();
        if (s == null || s.isBlank()) return -1;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException ignored) {}
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') digits.append(c);
            else if (digits.length() > 0) break;
        }
        if (digits.length() == 0) return -1;
        try {
            return Long.parseLong(digits.toString());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** VS2 Ship.getSlug() / getName，失败则返回空串 */
    private static final String[] SLUG_METHODS = {"getSlug", "getName", "getIdAsString"};

    public static String getShipSlug(Object ship) {
        if (!isVS2Present() || ship == null) return "";
        for (String method : SLUG_METHODS) {
            try {
                Method m = ReflectCache.publicMethod(ship.getClass(), method); // cached, misses too (no exception per call)
                if (m == null) continue;
                Object r = m.invoke(ship);
                if (r != null) {
                    String s = r.toString();
                    if (!s.isBlank()) return s;
                }
            } catch (Exception ignored) {}
        }
        long id = getShipId(ship);
        return id > 0 ? Long.toString(id) : "";
    }

    public static List<ShipScanResult> scanShips(Level level, Vec3 radarPos, double radius) {
        List<ShipScanResult> results = new ArrayList<>();
        List<Object> ships = getAllShips(level);
        double radiusSq = radius * radius;

        for (Object ship : ships) {
            Vec3 pos = getShipPos(ship);
            if (pos == null) continue;

            double distSq = pos.distanceToSqr(radarPos);
            if (distSq > radiusSq) continue;

            double dx = 10, dy = 10, dz = 10;
            AABB aabb = getShipAABB(ship);
            if (aabb != null) {
                dx = aabb.getXsize();
                dy = aabb.getYsize();
                dz = aabb.getZsize();
            }

            long id = getShipId(ship);
            double distance = Math.sqrt(distSq);
            Vec3 velocity = getShipVelocity(ship);
            results.add(new ShipScanResult(id, pos, velocity, dx, dy, dz, distance));
        }
        return results;
    }

    // ==================== Shipyard 坐标转换 ====================

    /**
     * VS's ship world (getAllShips) spans every dimension. True when the ship's chunk claim belongs to {@code level}
     * (VS 2.3: both sides are VS dimension-id strings). Unknown either way: true, so callers keep their old behaviour.
     */
    public static boolean isShipInDimension(Object ship, Level level) {
        if (ship == null || level == null) return false;
        try {
            Method claim = ReflectCache.publicMethod(ship.getClass(), "getChunkClaimDimension");
            Method want = ReflectCache.publicMethod(level.getClass(), "getDimensionId");
            if (claim == null || want == null) return true;
            Object dim = claim.invoke(ship);
            Object id = want.invoke(level);
            if (!(dim instanceof String d) || !(id instanceof String w)) return true;
            return d.equals(w);
        } catch (Throwable t) {
            return true;
        }
    }

    /**
     * 读取舰船方块所用的 Level。
     * VS2 的 shipyard 方块通常在「世界维度的超远 ChunkClaim 坐标」，Ship 上往往没有 getShipyard()。
     */
    public static ServerLevel resolveShipyardLevel(Object ship, ServerLevel fallbackWorld) {
        if (!isVS2Present() || ship == null) return fallbackWorld;
        ServerLevel fromShip = getShipyardLevel(ship);
        if (fromShip != null) return fromShip;

        try {
            Method m = ship.getClass().getMethod("getChunkClaimDimension");
            Object dim = m.invoke(ship);
            if (dim instanceof ResourceKey<?> rk && fallbackWorld.getServer() != null) {
                @SuppressWarnings("unchecked")
                ResourceKey<Level> key = (ResourceKey<Level>) rk;
                ServerLevel dimLevel = fallbackWorld.getServer().getLevel(key);
                if (dimLevel != null) return dimLevel;
            }
        } catch (Exception ignored) {}

        return fallbackWorld;
    }

    /**
     * Lookups through {@link ReflectCache} (misses cached too): VS 2.3 ships have neither method, and the uncached getMethod threw
     * NoSuchMethodException on every call (spark w3zWH1LOrx: 0.16 % of the server thread from CIWS ray clips). Same answers: a
     * missing getShipyard or one that throws falls back to getShipyardLevel, as the exception did before.
     */
    public static ServerLevel getShipyardLevel(Object ship) {
        if (!isVS2Present() || ship == null) return null;
        try {
            if (m_getShipyard != null) {
                Object r = m_getShipyard.invoke(ship);
                if (r instanceof ServerLevel sl) return sl;
            }
            Method m = ReflectCache.publicMethod(ship.getClass(), "getShipyard");
            if (m != null) {
                Object r = m.invoke(ship);
                return r instanceof ServerLevel sl ? sl : null;
            }
        } catch (Exception ignored) {
        }
        try {
            Method m = ReflectCache.publicMethod(ship.getClass(), "getShipyardLevel");
            if (m == null) return null;
            Object r = m.invoke(ship);
            if (r instanceof ServerLevel sl) return sl;
        } catch (Exception ignored) {}
        return null;
    }

    public static BlockPos worldToShipyard(Object ship, BlockPos worldPos) {
        if (!isVS2Present() || ship == null || worldPos == null) return worldPos;
        Vec3 v = worldPosToShipyard(ship, worldPos.getX() + 0.5, worldPos.getY() + 0.5, worldPos.getZ() + 0.5);
        if (v != null) return BlockPos.containing(v.x, v.y, v.z);
        return worldPos;
    }

    /**
     * 与 {@code ShipAssembler.assembleToShip} / 旧 {@code ShipAssemblyKt} 一致的组装映射：
     * shipyard = world - ((centerChunk - claimMiddle) << 4)，Y 不变。
     * 组船后立刻灌 BE 时优先用此公式（此时 transform 可能尚未稳定）。
     */
    public static BlockPos assemblyWorldToShipyard(Object ship, BlockPos assemblyCenter, BlockPos worldPos) {
        if (!isVS2Present() || ship == null || assemblyCenter == null || worldPos == null) return worldPos;
        try {
            Object claim = m_getChunkClaim != null ? m_getChunkClaim.invoke(ship) : ship.getClass().getMethod("getChunkClaim").invoke(ship);
            if (claim == null) return worldPos;
            Method midX = claim.getClass().getMethod("getXMiddle");
            Method midZ = claim.getClass().getMethod("getZMiddle");
            int claimMidX = ((Number) midX.invoke(claim)).intValue();
            int claimMidZ = ((Number) midZ.invoke(claim)).intValue();
            int dxChunks = (assemblyCenter.getX() >> 4) - claimMidX;
            int dzChunks = (assemblyCenter.getZ() >> 4) - claimMidZ;
            return new BlockPos(
                    worldPos.getX() - (dxChunks << 4),
                    worldPos.getY(),
                    worldPos.getZ() - (dzChunks << 4));
        } catch (Exception e) {
            agentDbg("assemblyWorldToShipyard failed: " + e.getMessage());
            return worldToShipyard(ship, worldPos);
        }
    }

    public static BlockPos shipyardToWorld(Object ship, BlockPos shipyardPos) {
        Vec3 v = shipyardPosToWorld(ship,
                shipyardPos.getX() + 0.5, shipyardPos.getY() + 0.5, shipyardPos.getZ() + 0.5);
        if (v == null) return shipyardPos;
        return BlockPos.containing(v);
    }

    /** VS2 船水平机头方向（变换局部 +Z）；失败则 SOUTH */
    public static Direction getShipForwardHorizontal(Object ship) {
        Vec3 f = getShipForward(ship);
        if (f == null || (Math.abs(f.x) < 1e-4 && Math.abs(f.z) < 1e-4)) {
            return Direction.SOUTH;
        }
        return Direction.getNearest(f.x, 0, f.z);
    }

    /** 水平偏航弧度：atan2(-x, z) 使 +Z=0、+X=-π/2（与 Minecraft 水平角习惯接近） */
    public static double getShipYawRadians(Object ship) {
        Vec3 f = getShipForward(ship);
        if (f == null) return Double.NaN;
        return Math.atan2(-f.x, f.z);
    }

    /** 船局部 +Z 变换到世界后的水平前向（单位向量近似） */
    public static Vec3 getShipForward(Object ship) {
        Vec3 v = transformDirectionToWorld(ship, 0, 0, 1);
        if (v == null) return null;
        double len = Math.sqrt(v.x * v.x + v.z * v.z);
        if (len < 1e-6) return new Vec3(0, 0, 1);
        return new Vec3(v.x / len, 0, v.z / len);
    }

    /**
     * 三维机头（局部 +Z → 世界，含俯仰/滚转）。地图、PPI、航向请继续用 {@link #getShipForward}。
     */
    public static Vec3 getShipNose(Object ship) {
        Vec3 v = transformDirectionToWorld(ship, 0, 0, 1);
        if (v == null) return null;
        double len = v.length();
        if (len < 1e-6) return new Vec3(0, 0, 1);
        return v.scale(1.0 / len);
    }

    /** 船坞方向 → 世界方向（不含平移） */
    public static Vec3 transformDirectionToWorld(Object ship, Vec3 shipyardDir) {
        if (shipyardDir == null) return null;
        return transformDirectionToWorld(ship, shipyardDir.x, shipyardDir.y, shipyardDir.z);
    }

    public static Vec3 transformDirectionToWorld(Object ship, double dx, double dy, double dz) {
        if (!isVS2Present() || ship == null || m_getTransform == null) return null;
        try {
            Object transform = resolveShipTransform(ship);
            if (transform == null) return null;
            Object matrix = SHIP_TO_WORLD.read(transform);
            if (matrix == null) return null;
            if (matrix instanceof org.joml.Matrix4dc m4) {
                org.joml.Vector3d out = m4.transformDirection(dx, dy, dz, new org.joml.Vector3d());
                return new Vec3(out.x, out.y, out.z);
            }
            Class<?> vector3dClass = Class.forName("org.joml.Vector3d");
            Class<?> vector3dcClass = Class.forName("org.joml.Vector3dc");
            Object in = vector3dClass.getConstructor(double.class, double.class, double.class)
                    .newInstance(dx, dy, dz);
            Object out = vector3dClass.getConstructor().newInstance();
            try {
                Method m = matrix.getClass().getMethod("transformDirection", vector3dcClass, vector3dClass);
                m.invoke(matrix, in, out);
            } catch (NoSuchMethodException e) {
                Method m = matrix.getClass().getMethod("transform", vector3dClass, vector3dClass);
                m.invoke(matrix, in, out);
            }
            double x = ((Number) out.getClass().getMethod("x").invoke(out)).doubleValue();
            double y = ((Number) out.getClass().getMethod("y").invoke(out)).doubleValue();
            double z = ((Number) out.getClass().getMethod("z").invoke(out)).doubleValue();
            return new Vec3(x, y, z);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 世界坐标 → 船坞坐标（客户端同步甲板机用）。
     */
    public static Vec3 worldPosToShipyard(Object ship, double worldX, double worldY, double worldZ) {
        if (!isVS2Present() || ship == null || m_getTransform == null) return null;
        try {
            Object transform = TRANSFORM.read(ship);
            Object matrix = WORLD_TO_SHIP.read(transform);
            return JOML.transform(matrix, worldX, worldY, worldZ);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 将船坞坐标（船上的 BlockPos）变换为真实世界坐标。
     * VS2 的 getShipToWorld 对船坞绝对坐标做完整仿射变换，不能用舰体重心代替方块位置。
     */
    public static Vec3 shipyardPosToWorld(Object ship, double shipyardX, double shipyardY, double shipyardZ) {
        if (!isVS2Present() || ship == null || m_getTransform == null) return null;
        try {
            Object transform = resolveShipTransform(ship);
            if (transform == null) return null;
            Object matrix = SHIP_TO_WORLD.read(transform);
            return JOML.transform(matrix, shipyardX, shipyardY, shipyardZ);
        } catch (Exception e) {
            agentDbg("shipyardPosToWorld failed: " + e.getMessage());
            return null;
        }
    }

    /** Caller-owned result for hot visual paths. Resolve the live transform on every call.
     * Never retain the supplied vector or share scratch state across ships or threads. */
    static boolean renderPointToWorld(Object ship, double x, double y, double z, org.joml.Vector3d dest) {
        if (dest == null || !isVS2Present() || ship == null || m_getTransform == null) return false;
        try {
            Object transform = resolveShipTransform(ship);
            if (transform == null) return false;
            Object matrix = SHIP_TO_WORLD.read(transform);
            if (matrix != null && matrix.getClass() == org.joml.Matrix4d.class) {
                ((org.joml.Matrix4d) matrix).transformPosition(x, y, z, dest);
                return true;
            }
            // Preserve the vector overload for alternate JOML implementations.
            Vec3 p = JOML.transform(matrix, x, y, z);
            if (p == null) return false;
            dest.set(p.x, p.y, p.z);
            return true;
        } catch (Exception e) {
            agentDbg("renderPointToWorld failed: " + e.getMessage());
            return false;
        }
    }

    /** 客户端优先 renderTransform，保证跟画面同步 */
    public static Object resolveShipTransform(Object ship) {
        Object render = RENDER_TRANSFORM.read(ship);
        return render != null ? render : TRANSFORM.read(ship);
    }

    /** 点到世界 AABB 的最短距离（在盒内为 0） */
    public static double distanceToShipHull(Vec3 worldPoint, Object ship) {
        if (worldPoint == null || ship == null) return Double.POSITIVE_INFINITY;
        AABB box = getShipAABB(ship);
        if (box != null) {
            double cx = Math.max(box.minX, Math.min(worldPoint.x, box.maxX));
            double cy = Math.max(box.minY, Math.min(worldPoint.y, box.maxY));
            double cz = Math.max(box.minZ, Math.min(worldPoint.z, box.maxZ));
            return worldPoint.distanceTo(new Vec3(cx, cy, cz));
        }
        Vec3 c = getShipPos(ship);
        return c == null ? Double.POSITIVE_INFINITY : worldPoint.distanceTo(c);
    }


    // ---- RP-1 r2: VS entity dragging (EntityDragger / EntityDraggingInformation) --------------------------------------

    private static Method dragInfoGet, dragSetLastShip, dragSetAddedMove, dragSetAddedYaw;
    private static boolean dragReflectTried, dragReflectOk;

    /**
     * RP-1 r2 (user 11-10: on a moving VS ship the player must not be thrown off the rope): VS 2.3 EntityDragger moves
     * every entity that stood on a ship within the last 20 ticks by that ship's motion and turn (setPos, no collision),
     * and after that by the last added motion times 0.9 each tick - on both sides, at the end of the client tick and of
     * the server tick (MixinMinecraft / MixinMinecraftServer postTick). A player held by a rope is already carried by the
     * rope, so the drag doubled the motion. This forgets the ship stood on and the carried motion / turn for {@code e}
     * (getDraggingInformation: setLastShipStoodOn(null), setAddedMovementLastTick(0), setAddedYawRotLastTick(0)), so the
     * next drag adds nothing. False without VS or when the API is not there (logged once).
     */
    public static boolean clearEntityShipDrag(Entity e) {
        if (e == null) return false;
        if (!dragReflectTried) {
            dragReflectTried = true;
            try {
                ClassLoader cl = e.getClass().getClassLoader();
                Class<?> prov = Class.forName("org.valkyrienskies.mod.common.util.IEntityDraggingInformationProvider", false, cl);
                dragInfoGet = prov.getMethod("getDraggingInformation");
                Class<?> info = dragInfoGet.getReturnType();
                dragSetLastShip = info.getMethod("setLastShipStoodOn", Long.class);
                dragSetAddedMove = info.getMethod("setAddedMovementLastTick", Class.forName("org.joml.Vector3dc", false, cl));
                dragSetAddedYaw = info.getMethod("setAddedYawRotLastTick", double.class);
                dragReflectOk = true;
            } catch (ClassNotFoundException ex) {
                dragReflectOk = false; // no VS: nothing drags
            } catch (Throwable ex) {
                dragReflectOk = false;
                LOGGER.warn("[VS2Reflect] VS entity dragging API not found; players on ropes may be dragged twice on moving ships", ex);
            }
        }
        if (!dragReflectOk || !dragInfoGet.getDeclaringClass().isInstance(e)) return false;
        try {
            Object info = dragInfoGet.invoke(e);
            if (info == null) return false;
            dragSetLastShip.invoke(info, (Object) null);
            dragSetAddedMove.invoke(info, new org.joml.Vector3d());
            dragSetAddedYaw.invoke(info, 0.0);
            return true;
        } catch (Throwable ex) {
            dragReflectOk = false;
            LOGGER.warn("[VS2Reflect] clearing VS entity dragging failed; players on ropes may be dragged twice on moving ships", ex);
            return false;
        }
    }

}
