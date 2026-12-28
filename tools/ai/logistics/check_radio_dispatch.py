"""Run the real radio stock and receipt code with an isolated server and hull registry.

Pass the absolute named mod runtime classpath, including compiled game classes first.
The fake server types are compiled outside the project and never enter the mod.
"""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

FIXTURES = {
    "AirSupportOps.java": """package com.yourname.radaraddon.radionet;
import java.util.*;
import net.minecraft.server.level.ServerLevel;
public class AirSupportOps {
    public static Map<UUID,Long> hulls=new HashMap<>();
    public static long hull(ServerLevel level,UUID owner,UUID id){return hulls.getOrDefault(id,0L);}
    public static boolean requestReturn(ServerLevel level,UUID owner,UUID id,UUID base){return hulls.containsKey(id);}
}
""",
    "DimensionDataStorage.java": """package net.minecraft.world.level.storage;
import java.util.function.*;
import net.minecraft.world.level.saveddata.SavedData;
public class DimensionDataStorage {
    private SavedData book;
    public <T extends SavedData> T computeIfAbsent(Function<net.minecraft.nbt.CompoundTag,T> f,Supplier<T> init,String key){
        if(book==null)book=init.get();
        return (T)book;
    }
}
""",
    "Level.java": """package net.minecraft.world.level;
public class Level {}
""",
    "MinecraftServer.java": """package net.minecraft.server;
import net.minecraft.server.level.ServerLevel;
public class MinecraftServer {
    public boolean sync=true;
    public ServerLevel level;
    public MinecraftServer(ServerLevel l){level=l;}
    public ServerLevel overworld(){return level;}
    public boolean isSameThread(){return sync;}
}
""",
    "PostSites.java": """package com.yourname.radaraddon.logistics;
import net.minecraft.server.level.ServerLevel;
public class PostSites {
    public static boolean live(net.minecraft.world.level.Level l){return l!=null;}
    public static boolean carrierReady(ServerLevel l,SupplyPost p,boolean troops){return p.ship==11;}
}
""",
    "ServerLevel.java": """package net.minecraft.server.level;
public class ServerLevel extends net.minecraft.world.level.Level {
    public net.minecraft.server.MinecraftServer s=new net.minecraft.server.MinecraftServer(this);
    public net.minecraft.server.MinecraftServer getServer(){return s;}
    public long getGameTime(){return 111L;}
    public net.minecraft.world.level.storage.DimensionDataStorage data=new net.minecraft.world.level.storage.DimensionDataStorage();
    public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage(){return data;}
}
""",
    "ServerPlayer.java": """package net.minecraft.server.level;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
public class ServerPlayer {
    public boolean spectator,dead;
    public ServerLevel level=new ServerLevel();
    public ServerLevel serverLevel(){return level;}
    public boolean isSpectator(){return spectator;}
    public boolean isAlive(){return !dead;}
    public UUID owner=UUID.randomUUID();
    public UUID getUUID(){return owner;}
    public Vec3 position(){return new Vec3(0,64,0);}
}
""",
    "VsPhysics.java": """package com.yourname.radaraddon.vs2;
import net.minecraft.world.phys.Vec3;
public class VsPhysics {
    public static Object shipById(net.minecraft.world.level.Level l,long id){return id;}
    public static Object shipById(net.minecraft.server.level.ServerLevel l,long id){return id;}
    public static Vec3 worldPos(Object ship){return Vec3.ZERO;}
    public static Vec3 pointToWorld(Object ship,Vec3 p,boolean q){return p;}
}
""",
    "Warehouse.java": """package com.yourname.radaraddon.logistics;
public class Warehouse {
    public static boolean munition(String k){return SupplyRules.ammunition(k);}
}
""",
}

if __name__ == "__main__":
    cp = sys.argv[1]
    with tempfile.TemporaryDirectory() as tmp:
        files = dict(FIXTURES)
        files["DispatchCheck.java"] = Path(__file__).with_name("DispatchCheck.java.txt").read_text("utf8")
        for name, source in files.items():
            Path(tmp, name).write_text(source, "utf8")
        subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-cp", cp, "-d", tmp, *files], cwd=tmp, check=True)
        subprocess.run(["java", "-cp", tmp + os.pathsep + cp, "com.yourname.radaraddon.logistics.DispatchCheck"],
                       cwd=tmp, check=True)
