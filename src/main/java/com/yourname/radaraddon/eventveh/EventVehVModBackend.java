package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import io.netty.buffer.ByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * PL-010 VMod（the_vmod）服务器蓝图后端，全部反射、可选依赖：VMod 缺失时 {@link #unavailableReason()} 给原因、功能禁用。
 * <p>
 * 取证（CFR 反编译 VMod-Forge-1.20.1-1.9.1 与 1.3.0，见 PL-010 §4）：
 * <ul>
 * <li>采集 {@code VModShipSchematicV2Kt.makeFrom(schem, ServerLevel, ServerPlayer?, UUID, ServerShip, [CopySchematicSettings,] Function0)}：
 * player 可为 null，纯服务端；在 {@code SchematicActionsQueue} 里分 tick 拷贝，完成调 Function0。1.9.1 用
 * {@code makeFrom$default(..., null, fn, 0x10, null)}（默认 saveContainers=true、saveEntities=true），1.3.0 只有 6 参版本。</li>
 * <li>放出 {@code placeAt(schem, ServerLevel, ServerPlayer?, UUID, Vector3d 中心, Quaterniondc, [PasteSchematicSettings,] Function1<List<ServerShip>>)}：
 * 1.9.1 用 {@code placeAt$default(..., null, fn, 0x20, null)}（默认 loadContainers=true）。</li>
 * <li>字节 {@code ShipSchematic.writeSchematicToBuffer(IShipSchematic)} / {@code getSchematicFromBytes(byte[])}，
 * 即 VMod 工具枪客户端 {@code VMod-Schematics/*.vschem} 的同一格式（工具枪只是把这些字节发给客户端存盘）。</li>
 * </ul>
 * 顶层类；回调用 {@link Proxy}（不是内部类）实现 Kotlin FunctionN。
 */
public final class EventVehVModBackend implements EventVehBackend {

    private static final String KT = "net.spaceeye.vmod.schematic.VModShipSchematicV2Kt";
    private static final String SCHEM = "net.spaceeye.vmod.schematic.VModShipSchematicV2";
    private static final String SHIP_SCHEMATIC = "net.spaceeye.valkyrien_ship_schematics.ShipSchematic";

    private boolean resolved;
    private String unavailable;
    private Class<?> schemCls, f0, f1;
    private Object unit;
    private Method makeFromDefault, makeFrom6, placeAtDefault, placeAt7, writeBuf, fromBytes;

    private synchronized void resolve() {
        if (resolved) return;
        resolved = true;
        try {
            Class<?> kt = Class.forName(KT);
            schemCls = Class.forName(SCHEM);
            Class<?> ss = Class.forName(SHIP_SCHEMATIC);
            f0 = Class.forName("kotlin.jvm.functions.Function0");
            f1 = Class.forName("kotlin.jvm.functions.Function1");
            unit = Class.forName("kotlin.Unit").getField("INSTANCE").get(null);
            for (Method m : kt.getMethods()) {
                int n = m.getParameterCount();
                switch (m.getName()) {
                    case "makeFrom$default" -> { if (n == 9) makeFromDefault = m; }
                    case "makeFrom" -> { if (n == 6) makeFrom6 = m; }
                    case "placeAt$default" -> { if (n == 10) placeAtDefault = m; }
                    case "placeAt" -> { if (n == 7) placeAt7 = m; }
                    default -> { }
                }
            }
            writeBuf = ss.getMethod("writeSchematicToBuffer", Class.forName("net.spaceeye.valkyrien_ship_schematics.interfaces.IShipSchematic"));
            fromBytes = ss.getMethod("getSchematicFromBytes", byte[].class);
            if (makeFromDefault == null && makeFrom6 == null) unavailable = "VMod 版本不兼容：找不到 makeFrom";
            else if (placeAtDefault == null && placeAt7 == null) unavailable = "VMod 版本不兼容：找不到 placeAt";
        } catch (ClassNotFoundException e) {
            unavailable = "未安装 VMod（the_vmod），活动载具不可用";
        } catch (ReflectiveOperationException | LinkageError e) {
            unavailable = "VMod 接口不兼容：" + e.getClass().getSimpleName();
            RadarAddonMod.LOGGER.warn("[EventVeh] VMod backend unavailable", e);
        }
        if (unavailable != null) RadarAddonMod.LOGGER.info("[EventVeh] {}", unavailable);
    }

    @Override
    public String unavailableReason() {
        resolve();
        return unavailable;
    }

    @Override
    public String capture(ServerLevel level, Object ship, Consumer<EventVehSchem> done) {
        String why = unavailableReason();
        if (why != null) return why;
        if (ship == null) return "船不存在";
        try {
            Object schem = schemCls.getConstructor().newInstance();
            UUID op = UUID.randomUUID();
            Object fn = function(f0, args -> done.accept(describe(schem, true)));
            Object ok = makeFromDefault != null
                    ? makeFromDefault.invoke(null, schem, level, null, op, ship, null, fn, 0x10, null)
                    : makeFrom6.invoke(null, schem, level, null, op, ship, fn);
            return Boolean.FALSE.equals(ok) ? "VMod 拒绝采集" : null;
        } catch (InvocationTargetException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod makeFrom failed", e.getCause());
            return "VMod 采集出错：" + e.getCause().getClass().getSimpleName();
        } catch (ReflectiveOperationException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod makeFrom call failed", e);
            return "VMod 采集调用失败：" + e.getClass().getSimpleName();
        }
    }

    @Override
    public EventVehSchem inspect(byte[] data) {
        String why = unavailableReason();
        if (why != null) return EventVehSchem.fail(why);
        Object schem = load(data);
        if (schem == null) return EventVehSchem.fail("蓝图数据损坏");
        EventVehSchem s = describe(schem, false);
        if (s.error == null) s.data = data;
        return s;
    }

    @Override
    public String spawn(ServerLevel level, byte[] data, Vec3 center, double yawRad, Consumer<List<Long>> done) {
        String why = unavailableReason();
        if (why != null) return why;
        Object schem = load(data);
        if (schem == null) return "蓝图数据损坏";
        try {
            org.joml.Vector3d pos = new org.joml.Vector3d(center.x, center.y, center.z);
            org.joml.Quaterniond rot = new org.joml.Quaterniond().rotateY(yawRad);
            UUID op = UUID.randomUUID();
            Object fn = function(f1, args -> {
                List<Long> ids = new ArrayList<>();
                if (args != null && args.length > 0 && args[0] instanceof List<?> ships) {
                    for (Object s : ships) {
                        long id = VsPhysics.shipId(s);
                        if (id > 0L) ids.add(id);
                    }
                }
                done.accept(ids);
            });
            Object ok = placeAtDefault != null
                    ? placeAtDefault.invoke(null, schem, level, null, op, pos, rot, null, fn, 0x20, null)
                    : placeAt7.invoke(null, schem, level, null, op, pos, rot, fn);
            return Boolean.FALSE.equals(ok) ? "VMod 拒绝放出（蓝图方块校验失败）" : null;
        } catch (InvocationTargetException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod placeAt failed", e.getCause());
            return "VMod 放出出错：" + e.getCause().getClass().getSimpleName();
        } catch (ReflectiveOperationException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod placeAt call failed", e);
            return "VMod 放出调用失败：" + e.getClass().getSimpleName();
        }
    }

    Object load(byte[] data) {
        if (data == null || data.length == 0) return null;
        try {
            return fromBytes.invoke(null, (Object) data);
        } catch (ReflectiveOperationException | RuntimeException e) {
            RadarAddonMod.LOGGER.warn("[EventVeh] VMod getSchematicFromBytes failed", e);
            return null;
        }
    }

    /** 读 info（半尺寸、船数）；withBytes 时同时序列化成 .vschem 字节。 */
    EventVehSchem describe(Object schem, boolean withBytes) {
        try {
            Object info = schem.getClass().getMethod("getInfo").invoke(schem);
            if (info == null) return EventVehSchem.fail("VMod 蓝图为空（船无方块或被拒绝）");
            Object max = info.getClass().getMethod("getMaxObjectPos").invoke(info);
            Object shipsInfo = info.getClass().getMethod("getShipsInfo").invoke(info);
            EventVehSchem s = new EventVehSchem();
            if (max instanceof org.joml.Vector3d v) {
                s.hx = Math.abs(v.x);
                s.hy = Math.abs(v.y);
                s.hz = Math.abs(v.z);
            }
            s.ships = shipsInfo instanceof List<?> l ? l.size() : 0;
            if (withBytes) {
                ByteBuf buf = (ByteBuf) writeBuf.invoke(null, schem);
                try {
                    if (buf.readableBytes() > EventVehRules.MAX_FILE_BYTES) return EventVehSchem.fail("蓝图超过文件上限");
                    byte[] out = new byte[buf.readableBytes()];
                    buf.getBytes(buf.readerIndex(), out);
                    s.data = out;
                } finally {
                    buf.release();
                }
            }
            return s;
        } catch (InvocationTargetException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod schematic describe failed", e.getCause());
            return EventVehSchem.fail("VMod 蓝图序列化出错：" + e.getCause().getClass().getSimpleName());
        } catch (ReflectiveOperationException | RuntimeException e) {
            RadarAddonMod.LOGGER.error("[EventVeh] VMod schematic describe failed", e);
            return EventVehSchem.fail("VMod 蓝图读取失败：" + e.getClass().getSimpleName());
        }
    }

    /** Kotlin FunctionN 代理：invoke 调 body 并返回 Unit；Object 方法照常。 */
    private Object function(Class<?> iface, Consumer<Object[]> body) {
        InvocationHandler h = (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == (args == null ? null : args[0]);
                    default -> "EventVehVModCallback";
                };
            }
            try {
                body.accept(args);
            } catch (RuntimeException e) {
                RadarAddonMod.LOGGER.error("[EventVeh] VMod callback failed", e);
            }
            return unit;
        };
        return Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface}, h);
    }
}
