#!/usr/bin/env python3
"""Exercise the production diagnostic lifecycle with explicit Minecraft boundary stubs.

This tests opt-in isolation, actual payload filtering, rate limiting and cleanup.
It is not a Forge compilation or a live-server test.
"""
from pathlib import Path
import argparse
import tempfile

from track_probe import compile_probe, run
from ui_probe import PARSER

STUBS = {
    "com/yourname/radaraddon/vs2/VS2ReflectionHelper.java": """
package com.yourname.radaraddon.vs2;
import net.minecraft.world.level.Level;
public class VS2ReflectionHelper {public static boolean live=true;
 public static boolean isLiveMinecraftLevel(Level level){return live;}}
""",
    "com/mojang/brigadier/exceptions/CommandSyntaxException.java": """
package com.mojang.brigadier.exceptions;
public class CommandSyntaxException extends Exception {}
""",
    "net/minecraft/core/BlockPos.java": """
package net.minecraft.core;
public record BlockPos(int x,int y,int z){public String toShortString(){return x+", "+y+", "+z;}}
""",
    "net/minecraft/network/chat/Component.java": """
package net.minecraft.network.chat;
public record Component(String text){public static Component literal(String text){return new Component(text);}}
""",
    "net/minecraft/world/level/Level.java": """
package net.minecraft.world.level;
public class Level {}
""",
    "net/minecraft/world/level/block/entity/BlockEntity.java": """
package net.minecraft.world.level.block.entity;
import net.minecraft.world.level.Level;
public class BlockEntity { public Level level; public boolean removed;
 public Level getLevel(){return level;} public boolean isRemoved(){return removed;}}
""",
    "net/minecraft/server/players/PlayerList.java": """
package net.minecraft.server.players;
import java.util.*; import net.minecraft.server.level.ServerPlayer;
public class PlayerList {public final Map<UUID,ServerPlayer> players=new HashMap<>(); public int reads;
 public ServerPlayer getPlayer(UUID id){reads++;return players.get(id);}}
""",
    "net/minecraft/server/MinecraftServer.java": """
package net.minecraft.server;
import net.minecraft.server.players.PlayerList;
public class MinecraftServer { public final PlayerList players=new PlayerList();
 public PlayerList getPlayerList(){return players;}}
""",
    "net/minecraft/server/level/ServerLevel.java": """
package net.minecraft.server.level;
import net.minecraft.server.MinecraftServer; import net.minecraft.world.level.Level;
public class ServerLevel extends Level { public long time; public final MinecraftServer server;
 public ServerLevel(MinecraftServer s){server=s;}
 public long getGameTime(){return time;} public MinecraftServer getServer(){return server;}}
""",
    "net/minecraft/server/level/ServerPlayer.java": """
package net.minecraft.server.level;
import java.util.*; import net.minecraft.network.chat.Component;
public class ServerPlayer { public Object containerMenu; public int permission=2;
 public final UUID id=UUID.randomUUID(); public final List<String> messages=new ArrayList<>();
 public final ServerLevel level; public ServerPlayer(ServerLevel l){level=l;}
 public UUID getUUID(){return id;} public ServerLevel serverLevel(){return level;}
 public boolean hasPermissions(int p){return permission>=p;}
 public void sendSystemMessage(Component c){messages.add(c.text());}}
""",
    "net/minecraft/commands/CommandSourceStack.java": """
package net.minecraft.commands;
import java.util.*; import java.util.function.Supplier;
import net.minecraft.network.chat.Component; import net.minecraft.server.level.ServerPlayer;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
public class CommandSourceStack {public final ServerPlayer player; public final List<String> messages=new ArrayList<>();
 public CommandSourceStack(ServerPlayer p){player=p;} public boolean hasPermission(int n){return player.hasPermissions(n);}
 public ServerPlayer getPlayerOrException()throws CommandSyntaxException{return player;}
 public void sendFailure(Component c){messages.add(c.text());}
 public void sendSuccess(Supplier<Component> text,boolean broadcast){messages.add(text.get().text());}}
""",
    "com/yourname/radaraddon/block/entity/AirborneRadarTarget.java": """
package com.yourname.radaraddon.block.entity;
public record AirborneRadarTarget(long shipId,Object pos,Object vel,int memoryAge,float quality,int trackState){}
""",
    "com/yourname/radaraddon/block/entity/AirborneRadarBlockEntity.java": """
package com.yourname.radaraddon.block.entity;
import java.util.*; import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.yourname.radaraddon.radar.AirborneRadarProfile;
public class AirborneRadarBlockEntity extends BlockEntity {
 public static final Map<UUID,AirborneRadarBlockEntity> HELD=new HashMap<>();
 public List<AirborneRadarTarget> targets=new ArrayList<>(); public int reads;
 public static AirborneRadarBlockEntity heldFor(UUID id){return HELD.get(id);}
 public BlockPos getBlockPos(){return new BlockPos(1,2,3);}
 public List<AirborneRadarTarget> getSearchResults(){reads++;return targets;}
 public AirborneRadarProfile getRadarProfile(){return AirborneRadarProfile.AESA;}
 public boolean isPowered(){return true;} public boolean isRfReady(){return true;}
 public String getMode(){return "TWS";}}
""",
    "com/yourname/radaraddon/menu/AirborneRadarMenu.java": """
package com.yourname.radaraddon.menu;
import net.minecraft.core.BlockPos;
public class AirborneRadarMenu {public BlockPos getBlockPos(){return new BlockPos(1,2,3);}}
""",
    "com/yourname/radaraddon/network/AirborneRadarDataPacket.java": """
package com.yourname.radaraddon.network;
import java.util.*; import com.yourname.radaraddon.block.entity.AirborneRadarTarget;
public class AirborneRadarDataPacket {public final List<AirborneRadarTarget> targets;
 public AirborneRadarDataPacket(List<AirborneRadarTarget> t){targets=t;}}
""",
    "com/yourname/radaraddon/world/ExistingBlockEntities.java": """
package com.yourname.radaraddon.world;
import net.minecraft.world.level.Level; import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ExistingBlockEntities {public static int reads;public static BlockEntity existing;
 public static BlockEntity get(Level l,BlockPos p){reads++;return existing;}}
""",
}

HARNESS = r"""
import java.util.*;
import com.yourname.radaraddon.radar.*;
import com.yourname.radaraddon.sensor.RadarDetectionTrace;
import com.yourname.radaraddon.block.entity.*;
import com.yourname.radaraddon.network.AirborneRadarDataPacket;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
public final class DiagnosticProbe {
 private static int checks;
 private static void check(boolean ok,String name){checks++;if(!ok)throw new AssertionError(name);}
 private static AirborneRadarTarget target(long id){return new AirborneRadarTarget(id,new Object(),new Object(),80,.35f,3);}
 public static void main(String[] args)throws Exception{
  MinecraftServer server=new MinecraftServer(); ServerLevel level=new ServerLevel(server);
  ServerPlayer player=new ServerPlayer(level); server.players.players.put(player.id,player);
  CommandSourceStack source=new CommandSourceStack(player);
  AirborneRadarBlockEntity radar=new AirborneRadarBlockEntity(); radar.level=level;
  AirborneRadarBlockEntity other=new AirborneRadarBlockEntity(); other.level=level;
  AirborneRadarDiagnostics.clear();
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"disabled query returns null");
  AirborneRadarDiagnostics.afterScan(radar,level); AirborneRadarDiagnostics.afterPacket(radar,level,null);
  AirborneRadarDiagnostics.tick();
  check(radar.reads==0 && server.players.reads==0 && ExistingBlockEntities.reads==0,"disabled diagnostics do no world/player reads");
  AirborneRadarBlockEntity.HELD.put(player.id,radar);
  player.permission=1;
  check(AirborneRadarDiagnostics.start(source,7)==0,"non-OP cannot enable trace");
  player.permission=2;
  check(AirborneRadarDiagnostics.start(source,0)==0,"background snow is not a traceable target");
  com.yourname.radaraddon.vs2.VS2ReflectionHelper.live=false;
  check(AirborneRadarDiagnostics.start(source,7)==0,"fake/preview level cannot hold a server diagnostic");
  com.yourname.radaraddon.vs2.VS2ReflectionHelper.live=true;
  check(AirborneRadarDiagnostics.start(source,7)==1,"OP can trace held console");
  check(ExistingBlockEntities.reads==0,"held console avoids guessed-coordinate lookup");
  check(AirborneRadarDiagnostics.beginQuery(other,level)==null,"other radar cannot join session");
  RadarDetectionTrace trace=AirborneRadarDiagnostics.beginQuery(radar,level);
  check(trace!=null && trace.targetId==7,"normal query receives chosen trace");
  radar.targets=List.of(target(7));
  AirborneRadarDiagnostics.afterScan(radar,level);
  check(trace.tracked,"real search list drives tracked status");
  AirborneRadarDiagnostics.status(source);
  check(source.messages.get(source.messages.size()-1).contains("state=3 age=80 q=0.35"),"track degradation reaches diagnostic");
  List<AirborneRadarTarget> many=new ArrayList<>();
  for(int i=0;i<96;i++)many.add(target(100+i));
  many.add(target(7));
  AirborneRadarDiagnostics.afterPacket(radar,level,new AirborneRadarDataPacket(many));
  check(!trace.sent,"97th contact is not counted as encoded");
  List<AirborneRadarTarget> payload=new ArrayList<>();payload.add(null);
  payload.add(new AirborneRadarTarget(7,null,new Object(),0,1,0));payload.add(target(7));
  AirborneRadarDiagnostics.afterPacket(radar,level,new AirborneRadarDataPacket(payload));
  check(trace.sent,"valid contact after null entries is encoded");
  AirborneRadarDiagnostics.afterPacket(radar,level,new AirborneRadarDataPacket(List.of()));
  check(trace.sent,"same-tick scope packet does not erase contact packet evidence");
  level.time++;
  AirborneRadarDiagnostics.afterPacket(radar,level,new AirborneRadarDataPacket(List.of()));
  check(!trace.sent,"later empty/slim payload clears sent flag");
  int before=player.messages.size();level.time=19;AirborneRadarDiagnostics.tick();
  check(player.messages.size()==before,"no subsecond feedback spam");
  level.time=20;AirborneRadarDiagnostics.tick();
  check(player.messages.size()==before+1,"one-second report delivered");
  AirborneRadarDiagnostics.tick();check(player.messages.size()==before+1,"same tick not reported twice");
  AirborneRadarDiagnostics.logout(UUID.randomUUID());
  check(AirborneRadarDiagnostics.beginQuery(radar,level)!=null,"unrelated logout preserves trace");
  AirborneRadarDiagnostics.logout(player.id);
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"owner logout cleans trace");
  AirborneRadarDiagnostics.start(source,7);level.time=420;
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"20-second query expiry cleans trace");
  AirborneRadarDiagnostics.start(source,7);player.permission=1;AirborneRadarDiagnostics.tick();
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"revoked OP permission cleans trace");
  player.permission=2;AirborneRadarDiagnostics.start(source,7);radar.removed=true;AirborneRadarDiagnostics.tick();
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"removed console cleans trace");
  radar.removed=false;AirborneRadarDiagnostics.start(source,7);AirborneRadarDiagnostics.stop(source);
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"explicit off cleans trace");
  AirborneRadarDiagnostics.start(source,7);AirborneRadarDiagnostics.clear();
  check(AirborneRadarDiagnostics.beginQuery(radar,level)==null,"stop-server cleanup releases trace");
  AirborneRadarBlockEntity.HELD.clear();player.containerMenu=new com.yourname.radaraddon.menu.AirborneRadarMenu();
  ExistingBlockEntities.existing=radar;
  check(AirborneRadarDiagnostics.start(source,7)==1,"loaded open-menu console fallback works");
  check(ExistingBlockEntities.reads==1,"menu fallback reads only already-loaded BE");
  AirborneRadarDiagnostics.clear();ExistingBlockEntities.existing=null;
  check(AirborneRadarDiagnostics.start(source,7)==0,"missing menu BE does not start a scan");
  System.out.println("PASS "+checks+" diagnostic lifecycle assertions (Minecraft boundary stubs)");
 }
}
"""


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[3])
    args = parser.parse_args()
    source = args.root / "src/main/java/com/yourname/radaraddon"
    with tempfile.TemporaryDirectory(prefix="airborne-diagnostic-probe-") as tmp:
        work = Path(tmp)
        stubs = []
        for name, text in STUBS.items():
            path = work / "stubs" / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
            stubs.append(path)
        output = compile_probe(work, stubs + [
            source / "radar/AirborneRadarProfile.java",
            source / "sensor/RadarDetectionTrace.java",
            source / "radar/AirborneRadarDiagnostics.java",
        ], {"DiagnosticProbe": HARNESS, "ClientSyntaxProbe": PARSER})
        print(run(["java", "-cp", str(output), "DiagnosticProbe"]).stdout.strip())
        print(run(["java", "-cp", str(output), "ClientSyntaxProbe",
                   str(source / "radar/AirborneRadarDiagnosticCommands.java"),
                   str(source / "client/display/AirborneContactCommands.java")]).stdout.strip())


if __name__ == "__main__":
    main()
