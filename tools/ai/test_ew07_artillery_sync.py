"""EW-07 D4：AI 炮击方块 tick 期间 markUpdated，getUpdatePacket 只带状态字段。

用法：python tools/ai/test_ew07_artillery_sync.py
      python tools/ai/test_ew07_artillery_sync.py --no-demo
编译真实 AIArtilleryBlockEntity，MC/Forge 用桩。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BE = ROOT / 'src/main/java/com/yourname/radaraddon/block/entity/AIArtilleryBlockEntity.java'


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


STUBS = {
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public class BlockPos {
  final int x,y,z;
  public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
  public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
  public BlockPos immutable(){return this;}
  @Override public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;}
  @Override public int hashCode(){return (x*31+y)*31+z;}
}
''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag {
  final Map<String,Object> m=new HashMap<>();
  public void putBoolean(String k,boolean v){m.put(k,v);}
  public boolean getBoolean(String k){Object v=m.get(k);return v instanceof Boolean b&&b;}
  public void putInt(String k,int v){m.put(k,v);}
  public int getInt(String k){Object v=m.get(k);return v instanceof Integer i?i:0;}
  public void putDouble(String k,double v){m.put(k,v);}
  public double getDouble(String k){Object v=m.get(k);return v instanceof Double d?d:0;}
  public void putLong(String k,long v){m.put(k,v);}
  public long getLong(String k){Object v=m.get(k);return v instanceof Long l?l:0L;}
  public void putString(String k,String v){m.put(k,v);}
  public String getString(String k){Object v=m.get(k);return v instanceof String s?s:"";}
  public boolean contains(String k){return m.containsKey(k);}
}
''',
    'net/minecraft/network/Connection.java': '''package net.minecraft.network;
public class Connection {}
''',
    'net/minecraft/network/protocol/Packet.java': '''package net.minecraft.network.protocol;
public interface Packet<T> {}
''',
    'net/minecraft/network/protocol/game/ClientGamePacketListener.java': '''package net.minecraft.network.protocol.game;
public interface ClientGamePacketListener {}
''',
    'net/minecraft/network/protocol/game/ClientboundBlockEntityDataPacket.java': '''package net.minecraft.network.protocol.game;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ClientboundBlockEntityDataPacket implements Packet<ClientGamePacketListener> {
  public CompoundTag tag;
  public static ClientboundBlockEntityDataPacket create(BlockEntity be){
    ClientboundBlockEntityDataPacket p=new ClientboundBlockEntityDataPacket();
    p.tag=be.getUpdateTag();
    return p;
  }
  public CompoundTag getTag(){ return tag; }
}
''',
    'net/minecraft/network/chat/Component.java': '''package net.minecraft.network.chat;
public interface Component {
  static Component literal(String s){ return new Component(){}; }
}
''',
    'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;
public class ResourceLocation {
  public ResourceLocation(String s){ if(s==null||!s.contains(":")) throw new IllegalArgumentException(s); }
}
''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import net.minecraft.world.level.Level;
public class ServerLevel extends Level {}
''',
    'net/minecraft/server/level/ServerPlayer.java': '''package net.minecraft.server.level;
public class ServerPlayer {}
''',
    'net/minecraft/world/MenuProvider.java': '''package net.minecraft.world;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
public interface MenuProvider {
  Component getDisplayName();
  AbstractContainerMenu createMenu(int id, Inventory inv, Player p);
}
''',
    'net/minecraft/world/entity/Entity.java': '''package net.minecraft.world.entity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
public class Entity {
  CompoundTag data=new CompoundTag();
  public Vec3 position(){ return Vec3.ZERO; }
  public boolean isAlive(){ return true; }
  public boolean isCreative(){ return false; }
  public boolean isSpectator(){ return false; }
  public void setPos(double x,double y,double z){}
  public void setDeltaMovement(double x,double y,double z){}
  public void setNoGravity(boolean v){}
  public CompoundTag getPersistentData(){ return data; }
  public void moveTo(double x,double y,double z){}
}
''',
    'net/minecraft/world/entity/EntityType.java': '''package net.minecraft.world.entity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import java.util.function.Function;
public class EntityType<T extends Entity> {
  public T create(Level l){ return null; }
  public static Entity loadEntityRecursive(CompoundTag t, Level l, Function<Entity,Entity> f){ return null; }
}
''',
    'net/minecraft/world/entity/player/Inventory.java': '''package net.minecraft.world.entity.player;
public class Inventory {}
''',
    'net/minecraft/world/entity/player/Player.java': '''package net.minecraft.world.entity.player;
import net.minecraft.world.entity.Entity;
public class Player extends Entity {}
''',
    'net/minecraft/world/inventory/AbstractContainerMenu.java': '''package net.minecraft.world.inventory;
public abstract class AbstractContainerMenu {
  public AbstractContainerMenu(Object type, int id){}
}
''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import java.util.*;
import java.util.function.Predicate;
public class Level {
  public boolean isClientSide;
  public final RandomSource random=new RandomSource();
  public final List<int[]> updates=new ArrayList<>();
  public Integer lastState;
  public void sendBlockUpdated(BlockPos p, BlockState a, BlockState b, int flags){
    updates.add(new int[]{flags});
  }
  public boolean addFreshEntity(Entity e){ return true; }
  public <T extends Entity> List<T> getEntitiesOfClass(Class<T> type, AABB box, Predicate<? super T> pred){
    return List.of();
  }
  public static class RandomSource {
    public double nextDouble(){ return 0.5; }
  }
}
''',
    'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
public class BlockEntity {
  public BlockPos worldPosition;
  public Level level;
  public BlockState blockState=new BlockState();
  public BlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state){
    worldPosition=pos; blockState=state;
  }
  public BlockPos getBlockPos(){ return worldPosition; }
  public BlockState getBlockState(){ return blockState; }
  public void setChanged(){}
  public CompoundTag getUpdateTag(){ return new CompoundTag(); }
  public void handleUpdateTag(CompoundTag t){}
  public Packet<ClientGamePacketListener> getUpdatePacket(){ return null; }
  public void onDataPacket(Connection net, ClientboundBlockEntityDataPacket pkt){}
  public void load(CompoundTag t){}
  protected void saveAdditional(CompoundTag t){}
}
''',
    'net/minecraft/world/level/block/entity/BlockEntityType.java': '''package net.minecraft.world.level.block.entity;
public class BlockEntityType<T extends BlockEntity> {}
''',
    'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState {}
''',
    'net/minecraft/world/phys/AABB.java': '''package net.minecraft.world.phys;
public class AABB {
  public AABB(double a,double b,double c,double d,double e,double f){}
}
''',
    'net/minecraft/world/phys/Vec3.java': '''package net.minecraft.world.phys;
public class Vec3 {
  public static final Vec3 ZERO=new Vec3(0,0,0);
  public final double x,y,z;
  public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
  public double distanceTo(Vec3 o){ double dx=x-o.x, dy=y-o.y, dz=z-o.z; return Math.sqrt(dx*dx+dy*dy+dz*dz); }
}
''',
    'net/minecraftforge/registries/ForgeRegistries.java': '''package net.minecraftforge.registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
public class ForgeRegistries {
  public static final IForgeRegistry ENTITY_TYPES=new IForgeRegistry();
  public static class IForgeRegistry {
    public EntityType<?> getValue(ResourceLocation loc){ return null; }
  }
}
''',
    'net/minecraftforge/registries/RegistryObject.java': '''package net.minecraftforge.registries;
public class RegistryObject<T> {
  final T v;
  public RegistryObject(T v){ this.v=v; }
  public T get(){ return v; }
}
''',
    'net/minecraftforge/network/PacketDistributor.java': '''package net.minecraftforge.network;
import java.util.function.Supplier;
public class PacketDistributor {
  public static final PacketDistributor PLAYER=new PacketDistributor();
  public Object with(Supplier<?> s){ return this; }
}
''',
    'net/minecraftforge/network/simple/SimpleChannel.java': '''package net.minecraftforge.network.simple;
public class SimpleChannel {
  public static int sends;
  public void send(Object dist, Object pkt){ sends++; }
}
''',
    'com/google/gson/JsonElement.java': '''package com.google.gson;
public class JsonElement {
  public boolean isJsonObject(){ return false; }
  public boolean isJsonArray(){ return false; }
  public boolean isJsonPrimitive(){ return false; }
  public JsonObject getAsJsonObject(){ return new JsonObject(); }
  public JsonPrimitive getAsJsonPrimitive(){ return new JsonPrimitive(); }
  public boolean getAsBoolean(){ return false; }
  public double getAsDouble(){ return 0; }
  public int getAsInt(){ return 0; }
  public String getAsString(){ return ""; }
  public String toString(){ return "{}"; }
}
''',
    'com/google/gson/JsonObject.java': '''package com.google.gson;
import java.util.*;
public class JsonObject extends JsonElement {
  public Set<String> keySet(){ return Collections.emptySet(); }
  public JsonElement get(String k){ return new JsonElement(); }
}
''',
    'com/google/gson/JsonPrimitive.java': '''package com.google.gson;
public class JsonPrimitive {
  public boolean isBoolean(){ return false; }
  public boolean isNumber(){ return false; }
  public boolean getAsBoolean(){ return false; }
  public double getAsDouble(){ return 0; }
  public int getAsInt(){ return 0; }
  public String getAsString(){ return ""; }
}
''',
    'com/google/gson/JsonParser.java': '''package com.google.gson;
public class JsonParser {
  public static JsonElement parseString(String s){ return new JsonElement(); }
}
''',
    'com/google/gson/JsonSyntaxException.java': '''package com.google.gson;
public class JsonSyntaxException extends RuntimeException {
  public JsonSyntaxException(String m){ super(m); }
}
''',
    'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;
import com.yourname.radaraddon.block.entity.AIArtilleryBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.registries.RegistryObject;
public class RadarAddonMod {
  public static final RegistryObject<BlockEntityType<AIArtilleryBlockEntity>> AI_ARTILLERY_ENTITY =
      new RegistryObject<>(new BlockEntityType<>());
}
''',
    'com/yourname/radaraddon/menu/AIArtilleryMenu.java': '''package com.yourname.radaraddon.menu;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
public class AIArtilleryMenu extends AbstractContainerMenu {
  public AIArtilleryMenu(int id, BlockPos pos){ super(null, id); }
}
''',
    'com/yourname/radaraddon/network/AIArtilleryDataPacket.java': '''package com.yourname.radaraddon.network;
import net.minecraft.core.BlockPos;
public class AIArtilleryDataPacket {
  public AIArtilleryDataPacket(BlockPos pos, int a,int b,int c,int d,int e,int f,double g,String h,String i,int j,int k,int l,int m,int n){}
}
''',
    'com/yourname/radaraddon/network/RadarAddonNetwork.java': '''package com.yourname.radaraddon.network;
import net.minecraftforge.network.simple.SimpleChannel;
public class RadarAddonNetwork {
  public static final SimpleChannel INSTANCE=new SimpleChannel();
}
''',
    'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.Collections;
public class VS2ReflectionHelper {
  public static boolean isVS2Present(){ return false; }
  public static Object getShipManagingPos(Level l, BlockPos p){ return null; }
  public static long getShipId(Object s){ return 0; }
  public static Iterable<Object> getAllShips(Level l){ return Collections.emptyList(); }
  public static Vec3 getShipPos(Object s){ return Vec3.ZERO; }
}
''',
    'com/yourname/radaraddon/vs2/VsShipCache.java': '''package com.yourname.radaraddon.vs2;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;
public class VsShipCache {
  public static Vec3 getRadarWorldPos(Level l, BlockPos p){ return Vec3.ZERO; }
  public static Optional<Cached> get(Level l, long id){ return Optional.empty(); }
  public static final class Cached { public Vec3 pos(){ return Vec3.ZERO; } }
}
''',
}

CHECKS = r'''
package com.yourname.radaraddon.block.entity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.simple.SimpleChannel;

public final class Ew07ArtilleryChecks {
    static int n;
    static void req(boolean c, String m){ if(!c) throw new AssertionError(m); n++; }

    public static void main(String[] args){
        BlockPos pos=new BlockPos(1,64,1);
        BlockState st=new BlockState();
        AIArtilleryBlockEntity ent=new AIArtilleryBlockEntity(pos, st);
        ServerLevel level=new ServerLevel();
        level.isClientSide=false;
        ent.level=level;
        CompoundTag tag=new CompoundTag();
        tag.putBoolean("powered", true);
        tag.putInt("state", 3);
        tag.putInt("cdTimer", 25);
        tag.putInt("detectRange", 300);
        ent.load(tag);
        req(ent.getState()==3, "loaded state 3");
        req(ent.getCooldownTimer()==25, "loaded cd 25");
        req(ent.isPowered(), "powered");
        int before=level.updates.size();
        for(int i=0;i<30;i++){
            AIArtilleryBlockEntity.tick(level, pos, st, ent);
        }
        int cooldownMarks=0;
        // 冷却中 tickCounter 10 和 20 各一次，结束回 0 再一次
        req(level.updates.size()>=2, "cooldown sendBlockUpdated >=2 got "+level.updates.size());
        req(ent.getState()==0, "ended idle");
        req(ent.getCooldownTimer()==0, "cd 0");
        var pkt=ent.getUpdatePacket();
        req(pkt!=null, "getUpdatePacket not null");
        req(pkt instanceof ClientboundBlockEntityDataPacket, "packet type");
        CompoundTag ut=((ClientboundBlockEntityDataPacket)pkt).getTag();
        req(ut.getInt("state")==0, "tag state 0");
        req(ut.getInt("cdTimer")==0, "tag cdTimer 0");

        AIArtilleryBlockEntity client=new AIArtilleryBlockEntity(pos, st);
        CompoundTag cfg=new CompoundTag();
        cfg.putInt("detectRange", 300);
        cfg.putBoolean("powered", true);
        client.load(cfg);
        req(client.getDetectRange()==300, "client detect 300");
        client.onDataPacket(new Connection(), (ClientboundBlockEntityDataPacket)pkt);
        req(client.getState()==0, "client state 0");
        req(client.getCooldownTimer()==0, "client cd 0");
        req(client.getDetectRange()==300, "config preserved");
        req(SimpleChannel.sends==0, "syncConfigToClient 0 got "+SimpleChannel.sends);
        System.out.println("PASS "+n+" updates="+level.updates.size());
    }
}
'''


def write_tree(d, mapping):
    for rel, text in mapping.items():
        p = d / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')


def compile_run(out: Path, artillery_src: str):
    src = out / 'src'
    cls = out / 'classes'
    src.mkdir(parents=True)
    cls.mkdir()
    write_tree(src, STUBS)
    dest = src / 'com/yourname/radaraddon/block/entity'
    dest.mkdir(parents=True, exist_ok=True)
    (dest / 'AIArtilleryBlockEntity.java').write_text(artillery_src, encoding='utf-8')
    (dest / 'Ew07ArtilleryChecks.java').write_text(CHECKS, encoding='utf-8')
    files = [src / rel for rel in STUBS]
    files.append(dest / 'AIArtilleryBlockEntity.java')
    files.append(dest / 'Ew07ArtilleryChecks.java')
    r = subprocess.run(
        [tool('javac'), '-encoding', 'UTF-8', '-d', str(cls)] + [str(p) for p in files],
        capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write(r.stderr or r.stdout)
        raise SystemExit('javac failed')
    r = subprocess.run(
        [tool('java'), '-cp', str(cls), 'com.yourname.radaraddon.block.entity.Ew07ArtilleryChecks'],
        capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write((r.stdout or '') + (r.stderr or ''))
        raise SystemExit('java failed')
    line = (r.stdout or '').strip().splitlines()[-1]
    print(line)
    return line


def demo_no_periodic():
    src = BE.read_text(encoding='utf-8')
    broken = src.replace(
        '''        if (entity.state != 0 && entity.tickCounter % 10 == 0) {
            entity.markUpdated();
        }
''',
        '        // DEMO omit periodic markUpdated\n',
        1,
    )
    if broken == src:
        raise SystemExit('demo: periodic markUpdated not found')
    # also break getUpdatePacket? card: 换成 b1008b4 失败（getUpdatePacket 为 null）
    # 去掉每 10 tick 的 markUpdated，"至少 2 次"失败
    with tempfile.TemporaryDirectory(prefix='ew07artdemo_') as td:
        try:
            compile_run(Path(td), broken)
            raise SystemExit('demo expected fail')
        except SystemExit as e:
            if str(e) == 'demo expected fail':
                raise
            print('DEMO no periodic markUpdated: FAIL as expected')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    src = BE.read_text(encoding='utf-8')
    with tempfile.TemporaryDirectory(prefix='ew07art_') as td:
        line = compile_run(Path(td), src)
        if not line.startswith('PASS '):
            raise SystemExit('unexpected ' + line)
    if not args.no_demo:
        demo_no_periodic()
    print('ALL PASS')


if __name__ == '__main__':
    main()
