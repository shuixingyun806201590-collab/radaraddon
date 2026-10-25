/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.player.LocalPlayer
 *  net.minecraft.world.entity.Entity
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Matrix4d
 *  org.joml.Matrix4dc
 *  org.joml.Quaterniond
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 *  org.luaj.vm2.lib.jse.CoerceJavaToLua
 *  org.valkyrienskies.mod.common.VSGameUtilsKt
 *  org.valkyrienskies.mod.common.entity.ShipMountedToData
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.content.links.computer.ComputerDisplayMetrics;
import com.verr1.controlcraft.content.links.computer.ComputerScreen;
import com.verr1.controlcraft.content.links.computer.lua.IComputerClientContext;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Matrix4dc;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;
import org.valkyrienskies.mod.common.VSGameUtilsKt;
import org.valkyrienskies.mod.common.entity.ShipMountedToData;

public class ClientPlayerLib
extends TwoArgFunction {
    private static final double EPSILON = 1.0E-6;
    private static final Matrix4dc IDENTITY = new Matrix4d();
    private final IComputerClientContext context;

    public ClientPlayerLib(IComputerClientContext context) {
        this.context = context;
    }

    public LuaValue call(LuaValue modname, final LuaValue env) {
        LuaTable library = ClientPlayerLib.tableOf();
        library.set("yaw", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LocalPlayer player = Minecraft.m_91087_().f_91074_;
                if (player == null) {
                    return LuaValue.valueOf((double)0.0);
                }
                float partial = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0f;
                return LuaValue.valueOf((double)player.m_5675_(partial));
            }
        });
        library.set("pitch", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LocalPlayer player = Minecraft.m_91087_().f_91074_;
                if (player == null) {
                    return LuaValue.valueOf((double)0.0);
                }
                float partial = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0f;
                return LuaValue.valueOf((double)player.m_5686_(partial));
            }
        });
        library.set("getShipMountedToData", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LocalPlayer player = Minecraft.m_91087_().f_91074_;
                if (player == null) {
                    return NIL;
                }
                Float partialTicks = args.narg() >= 1 ? Float.valueOf((float)args.checkdouble(1)) : null;
                ShipMountedToData data = VSGameUtilsKt.getShipMountedToData((Entity)player, (Float)partialTicks);
                if (data == null) {
                    return NIL;
                }
                LuaTable table = new LuaTable();
                table.set("shipMountedTo", CoerceJavaToLua.coerce((Object)data.getShipMountedTo()));
                table.set("shipMountedToId", (LuaValue)LuaValue.valueOf((double)data.getShipMountedTo().getId()));
                table.set("mountPosInShip", ClientPlayerLib.toLuaVec(data.getMountPosInShip(), env));
                return table;
            }
        });
        library.set("getPlayerWatch", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LocalPlayer player = Minecraft.m_91087_().f_91074_;
                if (player == null) {
                    return NIL;
                }
                float partialTicks = args.narg() >= 1 ? (float)args.checkdouble(1) : 0.0f;
                ScreenProjectionPlane plane = ClientPlayerLib.this.getScreenProjectionPlane();
                ScreenProjectionResult result = ClientPlayerLib.projectRayToScreen((Vector3dc)ClientPlayerLib.getPlayerEyePosition(player, partialTicks), (Vector3dc)ClientPlayerLib.getPlayerViewDirectionWorld(player, partialTicks), plane);
                return ClientPlayerLib.toLuaProjection(result, env);
            }
        });
        library.set("projectWorldPoint", (LuaValue)new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                LocalPlayer player = Minecraft.m_91087_().f_91074_;
                if (player == null) {
                    return NIL;
                }
                ProjectWorldPointArgs parsed = ClientPlayerLib.parseProjectWorldPointArgs(args);
                if (parsed == null) {
                    return NIL;
                }
                Vector3d eyePosition = ClientPlayerLib.getPlayerEyePosition(player, parsed.partialTicks());
                ScreenProjectionResult result = ClientPlayerLib.projectRayToScreen((Vector3dc)eyePosition, (Vector3dc)new Vector3d((Vector3dc)parsed.worldPosition()).sub((Vector3dc)eyePosition), ClientPlayerLib.this.getScreenProjectionPlane());
                return ClientPlayerLib.toLuaProjection(result, env);
            }
        });
        env.set("Player", (LuaValue)library);
        return library;
    }

    @Nullable
    private ScreenProjectionPlane getScreenProjectionPlane() {
        ComputerScreen screen = this.context.getScreen();
        if (screen == null) {
            return null;
        }
        Quaterniond computerRotation = new Quaterniond(this.context.getPhysAccess().quaternionToWorld());
        Vector3d normalLocal = ClientPlayerLib.safeNormalize(new Vector3d(this.context.frontLocal()).negate());
        if (normalLocal == null) {
            return null;
        }
        Vector3d screenRightLocal = new Vector3d(0.0, 1.0, 0.0).cross((Vector3dc)normalLocal, new Vector3d());
        if (screenRightLocal.lengthSquared() < 1.0E-6) {
            screenRightLocal = new Vector3d(this.context.leftLocal()).negate();
        }
        if ((screenRightLocal = ClientPlayerLib.safeNormalize(screenRightLocal)) == null) {
            return null;
        }
        Vector3d screenUpLocal = new Vector3d((Vector3dc)normalLocal).cross((Vector3dc)screenRightLocal);
        if (screenUpLocal.lengthSquared() < 1.0E-6) {
            screenUpLocal = new Vector3d(this.context.upLocal());
        }
        if ((screenUpLocal = ClientPlayerLib.safeNormalize(screenUpLocal)) == null) {
            return null;
        }
        Vector3d normalWorld = ClientPlayerLib.safeNormalize(computerRotation.transform((Vector3dc)normalLocal, new Vector3d()));
        Vector3d screenRightWorld = ClientPlayerLib.safeNormalize(computerRotation.transform((Vector3dc)screenRightLocal, new Vector3d()));
        Vector3d screenUpWorld = ClientPlayerLib.safeNormalize(computerRotation.transform((Vector3dc)screenUpLocal, new Vector3d()));
        if (normalWorld == null || screenRightWorld == null || screenUpWorld == null) {
            return null;
        }
        Vector3d screenCenterWorld = new Vector3d(this.context.getPhysAccess().position()).add((Vector3dc)computerRotation.transform((Vector3dc)new Vector3d(0.0, 1.0, 0.0).fma(0.001, (Vector3dc)normalLocal).fma((double)screen.getOffsetX(), (Vector3dc)screenRightLocal).fma((double)screen.getOffsetY(), (Vector3dc)screenUpLocal).fma((double)screen.getOffsetZ(), (Vector3dc)normalLocal), new Vector3d()));
        return new ScreenProjectionPlane(screen.getDisplayMetrics(), screenCenterWorld, normalWorld, screenRightWorld, screenUpWorld);
    }

    private static Matrix4dc getPlayerShipToWorld(LocalPlayer player, float partialTicks) {
        ShipMountedToData data = VSGameUtilsKt.getShipMountedToData((Entity)player, (Float)Float.valueOf(partialTicks));
        if (data == null || data.getShipMountedTo() == null) {
            return IDENTITY;
        }
        return data.getShipMountedTo().getShipToWorld();
    }

    private static Vector3d viewDirectionInShip(float yawDeg, float pitchDeg) {
        double yaw = Math.toRadians(yawDeg);
        double pitch = Math.toRadians(pitchDeg);
        double cosPitch = Math.cos(pitch);
        return new Vector3d(Math.sin(-yaw) * cosPitch, Math.sin(-pitch), Math.cos(yaw) * cosPitch).normalize();
    }

    private static Vector3d getPlayerEyePosition(LocalPlayer player, float partialTicks) {
        return ValkyrienSkies.toJOML(player.m_20299_(partialTicks));
    }

    private static Vector3d getPlayerViewDirectionWorld(LocalPlayer player, float partialTicks) {
        Vector3d rayDirectionLocal = ClientPlayerLib.viewDirectionInShip(player.m_5675_(partialTicks), player.m_5686_(partialTicks));
        return ClientPlayerLib.safeNormalize(ClientPlayerLib.getPlayerShipToWorld(player, partialTicks).transformDirection((Vector3dc)rayDirectionLocal, new Vector3d()));
    }

    @Nullable
    private static ScreenProjectionResult projectRayToScreen(Vector3dc rayOrigin, @Nullable Vector3dc rayDirection, @Nullable ScreenProjectionPlane plane) {
        if (plane == null || rayDirection == null || rayDirection.lengthSquared() < 1.0E-6) {
            return null;
        }
        Vector3d normalizedDirection = new Vector3d(rayDirection).normalize();
        double denominator = normalizedDirection.dot((Vector3dc)plane.normalWorld());
        if (Math.abs(denominator) < 1.0E-6) {
            return null;
        }
        double distance = new Vector3d((Vector3dc)plane.screenCenterWorld()).sub(rayOrigin).dot((Vector3dc)plane.normalWorld()) / denominator;
        if (distance <= 0.0) {
            return null;
        }
        Vector3d hitPosWorld = new Vector3d(rayOrigin).fma(distance, (Vector3dc)normalizedDirection);
        Vector3d relativeHit = new Vector3d((Vector3dc)hitPosWorld).sub((Vector3dc)plane.screenCenterWorld());
        double localX = relativeHit.dot((Vector3dc)plane.screenRightWorld());
        double localY = relativeHit.dot((Vector3dc)plane.screenUpWorld());
        double pixelX = (localX / (double)plane.metrics().surfaceWidth() + 0.5) * (double)plane.metrics().pixelWidth();
        double pixelY = (0.5 - localY / (double)plane.metrics().surfaceHeight()) * (double)plane.metrics().pixelHeight();
        boolean onScreen = pixelX >= 0.0 && pixelX <= (double)plane.metrics().pixelWidth() && pixelY >= 0.0 && pixelY <= (double)plane.metrics().pixelHeight();
        return new ScreenProjectionResult(pixelX, pixelY, distance, onScreen, hitPosWorld, new Vector3d((Vector3dc)plane.screenCenterWorld()));
    }

    private static LuaValue toLuaProjection(@Nullable ScreenProjectionResult projection, LuaValue env) {
        if (projection == null) {
            return LuaValue.NIL;
        }
        LuaTable table = new LuaTable();
        table.set("x", (LuaValue)LuaValue.valueOf((double)projection.x()));
        table.set("y", (LuaValue)LuaValue.valueOf((double)projection.y()));
        table.set("distance", (LuaValue)LuaValue.valueOf((double)projection.distance()));
        table.set("onScreen", (LuaValue)LuaValue.valueOf((boolean)projection.onScreen()));
        table.set("hitPosInWorld", ClientPlayerLib.toLuaVec((Vector3dc)projection.hitPosWorld(), env));
        table.set("screenCenterInWorld", ClientPlayerLib.toLuaVec((Vector3dc)projection.screenCenterWorld(), env));
        table.set("hitPosInShip", ClientPlayerLib.toLuaVec((Vector3dc)projection.hitPosWorld(), env));
        table.set("screenCenterInShip", ClientPlayerLib.toLuaVec((Vector3dc)projection.screenCenterWorld(), env));
        return table;
    }

    @Nullable
    private static ProjectWorldPointArgs parseProjectWorldPointArgs(Varargs args) {
        if (args.narg() >= 3 && args.arg(1).isnumber() && args.arg(2).isnumber() && args.arg(3).isnumber()) {
            float partialTicks = args.narg() >= 4 ? (float)args.checkdouble(4) : 0.0f;
            return new ProjectWorldPointArgs(new Vector3d(args.checkdouble(1), args.checkdouble(2), args.checkdouble(3)), partialTicks);
        }
        if (args.narg() < 1) {
            return null;
        }
        Vector3d worldPosition = ClientPlayerLib.toVector(args.arg(1));
        if (worldPosition == null) {
            return null;
        }
        float partialTicks = args.narg() >= 2 ? (float)args.checkdouble(2) : 0.0f;
        return new ProjectWorldPointArgs(worldPosition, partialTicks);
    }

    @Nullable
    private static Vector3d toVector(LuaValue value) {
        Object userdata = value.touserdata();
        if (userdata instanceof Vector3dc) {
            Vector3dc vector = (Vector3dc)userdata;
            return new Vector3d(vector);
        }
        if (!value.istable()) {
            return null;
        }
        LuaValue x = value.get("x");
        LuaValue y = value.get("y");
        LuaValue z = value.get("z");
        if (!(x.isnumber() && y.isnumber() && z.isnumber())) {
            return null;
        }
        return new Vector3d(x.checkdouble(), y.checkdouble(), z.checkdouble());
    }

    @Nullable
    private static Vector3d safeNormalize(Vector3d vector) {
        if (vector.lengthSquared() < 1.0E-6) {
            return null;
        }
        return vector.normalize();
    }

    private static LuaValue toLuaVec(Vector3dc v, LuaValue env) {
        if (v == null) {
            return LuaValue.NIL;
        }
        LuaValue vec = env.get("Vector3d");
        if (!vec.isnil()) {
            LuaValue ctorMethod = vec.get("new");
            if (ctorMethod.isfunction()) {
                return ctorMethod.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{vec, LuaValue.valueOf((double)v.x()), LuaValue.valueOf((double)v.y()), LuaValue.valueOf((double)v.z())})).arg1();
            }
            if (vec.isfunction()) {
                return vec.call((LuaValue)LuaValue.valueOf((double)v.x()), (LuaValue)LuaValue.valueOf((double)v.y()), (LuaValue)LuaValue.valueOf((double)v.z()));
            }
        }
        LuaTable t = new LuaTable();
        t.set("x", (LuaValue)LuaValue.valueOf((double)v.x()));
        t.set("y", (LuaValue)LuaValue.valueOf((double)v.y()));
        t.set("z", (LuaValue)LuaValue.valueOf((double)v.z()));
        return t;
    }

    private record ScreenProjectionPlane(ComputerDisplayMetrics metrics, Vector3d screenCenterWorld, Vector3d normalWorld, Vector3d screenRightWorld, Vector3d screenUpWorld) {
    }

    private record ScreenProjectionResult(double x, double y, double distance, boolean onScreen, Vector3d hitPosWorld, Vector3d screenCenterWorld) {
    }

    private record ProjectWorldPointArgs(Vector3d worldPosition, float partialTicks) {
    }
}

