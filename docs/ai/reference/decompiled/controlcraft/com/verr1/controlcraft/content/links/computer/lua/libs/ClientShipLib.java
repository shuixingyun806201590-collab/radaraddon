/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Quaterniondc
 *  org.joml.Vector3dc
 *  org.luaj.vm2.LuaTable
 *  org.luaj.vm2.LuaValue
 *  org.luaj.vm2.Varargs
 *  org.luaj.vm2.lib.TwoArgFunction
 *  org.luaj.vm2.lib.VarArgFunction
 *  org.luaj.vm2.lib.ZeroArgFunction
 *  org.valkyrienskies.core.api.ships.ClientShip
 *  org.valkyrienskies.core.api.ships.Ship
 *  org.valkyrienskies.core.apigame.world.ClientShipWorldCore
 */
package com.verr1.controlcraft.content.links.computer.lua.libs;

import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.TwoArgFunction;
import org.luaj.vm2.lib.VarArgFunction;
import org.luaj.vm2.lib.ZeroArgFunction;
import org.valkyrienskies.core.api.ships.ClientShip;
import org.valkyrienskies.core.api.ships.Ship;
import org.valkyrienskies.core.apigame.world.ClientShipWorldCore;

public class ClientShipLib
extends TwoArgFunction {
    public LuaValue call(LuaValue modname, LuaValue env) {
        LuaTable library = ClientShipLib.tableOf();
        library.set("getAllShips", (LuaValue)new ZeroArgFunction(){

            public LuaValue call() {
                LuaTable ships = new LuaTable();
                ClientShipWorldCore shipWorld = ClientShipLib.getShipWorld();
                if (shipWorld == null) {
                    return ships;
                }
                int index = 1;
                for (ClientShip ship : shipWorld.getLoadedShips()) {
                    ships.set(index++, (LuaValue)LuaValue.valueOf((double)ship.getId()));
                }
                return ships;
            }
        });
        library.set("getPositionOf", (LuaValue)this.vectorGetter(env, ship -> ship.getTransform().getPositionInWorld()));
        library.set("getVelocityOf", (LuaValue)this.vectorGetter(env, Ship::getVelocity));
        library.set("getQuaternionOf", (LuaValue)this.quaternionGetter(env, ship -> ship.getTransform().getShipToWorldRotation()));
        library.set("getAngularVelocityOf", (LuaValue)this.vectorGetter(env, Ship::getOmega));
        env.set("Ship", (LuaValue)library);
        return library;
    }

    private VarArgFunction vectorGetter(final LuaValue env, final VectorGetter getter) {
        return new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                return ClientShipLib.toLuaVector(env, ClientShipLib.findShip(args.checklong(1)).map(getter::get).orElse(null));
            }
        };
    }

    private VarArgFunction quaternionGetter(final LuaValue env, final QuaternionGetter getter) {
        return new VarArgFunction(){

            public Varargs invoke(Varargs args) {
                return ClientShipLib.toLuaQuaternion(env, ClientShipLib.findShip(args.checklong(1)).map(getter::get).orElse(null));
            }
        };
    }

    private static Optional<ClientShip> findShip(long id) {
        ClientShipWorldCore shipWorld = ClientShipLib.getShipWorld();
        if (shipWorld == null) {
            return Optional.empty();
        }
        return shipWorld.getLoadedShips().stream().filter(ship -> ship.getId() == id).findFirst();
    }

    @Nullable
    private static ClientShipWorldCore getShipWorld() {
        Minecraft client = Minecraft.m_91087_();
        if (client.f_91073_ == null) {
            return null;
        }
        return ValkyrienSkies.getShipWorld(client);
    }

    private static LuaValue toLuaVector(LuaValue env, @Nullable Vector3dc vector) {
        if (vector == null) {
            return LuaValue.NIL;
        }
        LuaValue vectorType = env.get("Vector3d");
        LuaValue ctor = vectorType.get("new");
        if (vectorType.istable() && ctor.isfunction()) {
            return ctor.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{vectorType, LuaValue.valueOf((double)vector.x()), LuaValue.valueOf((double)vector.y()), LuaValue.valueOf((double)vector.z())})).arg1();
        }
        LuaTable fallback = new LuaTable();
        fallback.set("x", (LuaValue)LuaValue.valueOf((double)vector.x()));
        fallback.set("y", (LuaValue)LuaValue.valueOf((double)vector.y()));
        fallback.set("z", (LuaValue)LuaValue.valueOf((double)vector.z()));
        return fallback;
    }

    private static LuaValue toLuaQuaternion(LuaValue env, @Nullable Quaterniondc quaternion) {
        if (quaternion == null) {
            return LuaValue.NIL;
        }
        LuaValue quaternionType = env.get("Quaterniond");
        LuaValue ctor = quaternionType.get("new");
        if (quaternionType.istable() && ctor.isfunction()) {
            return ctor.invoke(LuaValue.varargsOf((LuaValue[])new LuaValue[]{quaternionType, LuaValue.valueOf((double)quaternion.x()), LuaValue.valueOf((double)quaternion.y()), LuaValue.valueOf((double)quaternion.z()), LuaValue.valueOf((double)quaternion.w())})).arg1();
        }
        LuaTable fallback = new LuaTable();
        fallback.set("x", (LuaValue)LuaValue.valueOf((double)quaternion.x()));
        fallback.set("y", (LuaValue)LuaValue.valueOf((double)quaternion.y()));
        fallback.set("z", (LuaValue)LuaValue.valueOf((double)quaternion.z()));
        fallback.set("w", (LuaValue)LuaValue.valueOf((double)quaternion.w()));
        return fallback;
    }

    @FunctionalInterface
    private static interface VectorGetter {
        public Vector3dc get(ClientShip var1);
    }

    @FunctionalInterface
    private static interface QuaternionGetter {
        public Quaterniondc get(ClientShip var1);
    }
}

