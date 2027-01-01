#!/usr/bin/env python3
"""STRIKE-1 company bombing contract: offline checks (javac + Minecraft/Forge boundary doubles).

Compiles the REAL production classes (company/strike/*, CompanyContract, CompanyOffer, CompanySnapshot,
CompanyHallActionPacket, campaign/CampaignStrikeRaster, campaign/city + campaign/siege + campaign/rail pure cores)
against small stand-ins for Minecraft (CompoundTag, FriendlyByteBuf, Level, LevelChunk, ServerPlayer...) and runs
tools/ai/strike-tests/StrikeChecks.java. Renders preview PNGs to docs/ai/previews/strike1/ (skip with --no-preview).

Does not claim: Forge compile, in-game rendering, live chunk behaviour, VS frames, real bomb attribution.
Usage: python tools/ai/test_strike1_bomb_contract.py [--no-preview] [--root <other checkout>]
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

HERE = pathlib.Path(__file__).resolve()
REPO = HERE.parents[2]

S = {}
S['net/minecraft/nbt/Tag.java'] = '''package net.minecraft.nbt; public interface Tag { int TAG_COMPOUND = 10; }'''
S['net/minecraft/nbt/ListTag.java'] = '''package net.minecraft.nbt; public class ListTag extends java.util.ArrayList<Tag> implements Tag {
 public CompoundTag getCompound(int i){ Tag t=get(i); return t instanceof CompoundTag c?c:new CompoundTag(); } }'''
S['net/minecraft/nbt/CompoundTag.java'] = '''package net.minecraft.nbt; import java.util.*;
public class CompoundTag implements Tag {
 private final Map<String,Object> m=new LinkedHashMap<>();
 public boolean contains(String k){return m.containsKey(k);}
 public boolean contains(String k,int t){Object v=m.get(k);return t==10?v instanceof CompoundTag:v!=null;}
 public Set<String> getAllKeys(){return m.keySet();}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){Object v=m.get(k);return v instanceof String s?s:"";}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){Object v=m.get(k);return v instanceof Integer i?i:0;}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){Object v=m.get(k);return v instanceof Long l?l:0L;}
 public void putDouble(String k,double v){m.put(k,v);} public double getDouble(String k){Object v=m.get(k);return v instanceof Double d?d:0d;}
 public void putBoolean(String k,boolean v){m.put(k,(byte)(v?1:0));} public boolean getBoolean(String k){Object v=m.get(k);return v instanceof Byte b&&b!=0;}
 public void putIntArray(String k,int[] v){m.put(k,v.clone());} public int[] getIntArray(String k){Object v=m.get(k);return v instanceof int[] a?a.clone():new int[0];}
 public void putLongArray(String k,long[] v){m.put(k,v.clone());} public long[] getLongArray(String k){Object v=m.get(k);return v instanceof long[] a?a.clone():new long[0];}
 public void putByteArray(String k,byte[] v){m.put(k,v.clone());} public byte[] getByteArray(String k){Object v=m.get(k);return v instanceof byte[] a?a.clone():new byte[0];}
 public void putUUID(String k,UUID u){m.put(k,new int[]{(int)(u.getMostSignificantBits()>>32),(int)u.getMostSignificantBits(),(int)(u.getLeastSignificantBits()>>32),(int)u.getLeastSignificantBits()});}
 public boolean hasUUID(String k){Object v=m.get(k);return v instanceof int[] a&&a.length==4;}
 public UUID getUUID(String k){int[] a=(int[])m.get(k);return new UUID(((long)a[0]<<32)|(a[1]&0xffffffffL),((long)a[2]<<32)|(a[3]&0xffffffffL));}
 public Tag put(String k,Tag v){m.put(k,v);return v;}
 public CompoundTag getCompound(String k){Object v=m.get(k);return v instanceof CompoundTag c?c:new CompoundTag();}
 public ListTag getList(String k,int type){Object v=m.get(k);return v instanceof ListTag l?l:new ListTag();}
 public void remove(String k){m.remove(k);} }'''
S['net/minecraft/network/FriendlyByteBuf.java'] = '''package net.minecraft.network; import java.io.*; import java.util.UUID;
public class FriendlyByteBuf {
 private final ByteArrayOutputStream bytes=new ByteArrayOutputStream(); private final DataOutputStream out=new DataOutputStream(bytes); private DataInputStream in;
 public FriendlyByteBuf(){} public FriendlyByteBuf(byte[] b){in=new DataInputStream(new ByteArrayInputStream(b));}
 public byte[] bytes(){return bytes.toByteArray();}
 public int readableBytes(){try{return in.available();}catch(IOException e){throw new RuntimeException(e);}}
 private static RuntimeException io(IOException e){return new RuntimeException(e);}
 public void writeVarInt(int v){try{while((v&~0x7F)!=0){out.writeByte((v&0x7F)|0x80);v>>>=7;}out.writeByte(v);}catch(IOException e){throw io(e);}}
 public int readVarInt(){try{int r=0,s=0;byte b;do{b=in.readByte();r|=(b&0x7F)<<s;s+=7;if(s>35)throw new RuntimeException("VarInt too big");}while((b&0x80)!=0);return r;}catch(IOException e){throw io(e);}}
 public void writeByte(int b){try{out.writeByte(b);}catch(IOException e){throw io(e);}}
 public byte readByte(){try{return in.readByte();}catch(IOException e){throw io(e);}}
 public void writeVarLong(long v){while((v&~127L)!=0){writeByte((int)v&127|128);v>>>=7;}writeByte((int)v);}
 public long readVarLong(){long v=0;for(int i=0;i<64;i+=7){int b=readByte();v|=(long)(b&127)<<i;if(b>=0)return v;}throw new RuntimeException();}
 public void writeInt(int v){try{out.writeInt(v);}catch(IOException e){throw io(e);}} public int readInt(){try{return in.readInt();}catch(IOException e){throw io(e);}}
 public void writeLong(long v){try{out.writeLong(v);}catch(IOException e){throw io(e);}} public long readLong(){try{return in.readLong();}catch(IOException e){throw io(e);}}
 public void writeDouble(double v){try{out.writeDouble(v);}catch(IOException e){throw io(e);}} public double readDouble(){try{return in.readDouble();}catch(IOException e){throw io(e);}}
 public void writeFloat(float v){try{out.writeFloat(v);}catch(IOException e){throw io(e);}} public float readFloat(){try{return in.readFloat();}catch(IOException e){throw io(e);}}
 public void writeBoolean(boolean v){try{out.writeBoolean(v);}catch(IOException e){throw io(e);}} public boolean readBoolean(){try{return in.readBoolean();}catch(IOException e){throw io(e);}}
 public int readUnsignedByte(){return readByte() & 255;}
 public <T> void writeNullable(T v,java.util.function.BiConsumer<FriendlyByteBuf,T> f){writeBoolean(v!=null); if(v!=null)f.accept(this,v);}
 public <T> T readNullable(java.util.function.Function<FriendlyByteBuf,T> f){return readBoolean()?f.apply(this):null;}
 private static final java.util.List<net.minecraft.nbt.CompoundTag> tags = new java.util.ArrayList<>();
 public void writeNbt(net.minecraft.nbt.CompoundTag t){writeVarInt(tags.size());tags.add(t);}
 public net.minecraft.nbt.CompoundTag readNbt(){return tags.get(readVarInt());}
 public void writeUUID(UUID u){writeLong(u.getMostSignificantBits());writeLong(u.getLeastSignificantBits());} public UUID readUUID(){return new UUID(readLong(),readLong());}
 public void writeEnum(Enum<?> e){writeVarInt(e.ordinal());} public <T extends Enum<T>> T readEnum(Class<T> c){return c.getEnumConstants()[readVarInt()];}
 public void writeUtf(String s,int max){byte[] b=s.getBytes(java.nio.charset.StandardCharsets.UTF_8);if(s.length()>max)throw new RuntimeException("String too big");writeVarInt(b.length);try{out.write(b);}catch(IOException e){throw io(e);}}
 public String readUtf(int max){int n=readVarInt();byte[] b=new byte[n];try{in.readFully(b);}catch(IOException e){throw io(e);}String s=new String(b,java.nio.charset.StandardCharsets.UTF_8);if(s.length()>max)throw new RuntimeException("String too big");return s;}
 public void writeByteArray(byte[] b){writeVarInt(b.length);try{out.write(b);}catch(IOException e){throw io(e);}}
 public byte[] readByteArray(int max){int n=readVarInt();if(n<0||n>max)throw new RuntimeException("ByteArray with size "+n+" is bigger than allowed "+max);byte[] b=new byte[n];try{in.readFully(b);}catch(IOException e){throw io(e);}return b;}
 public void writeBlockPos(net.minecraft.core.BlockPos p){writeInt(p.getX());writeInt(p.getY());writeInt(p.getZ());}
 public net.minecraft.core.BlockPos readBlockPos(){return new net.minecraft.core.BlockPos(readInt(),readInt(),readInt());} }'''
S['net/minecraft/core/BlockPos.java'] = '''package net.minecraft.core; public class BlockPos { public static final BlockPos ZERO=new BlockPos(0,0,0); final int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;} public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public BlockPos immutable(){return this;} public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;} public int hashCode(){return x*31*31+y*31+z;} }'''
S['net/minecraft/network/chat/Component.java'] = 'package net.minecraft.network.chat; public record Component(String getString){ public static Component literal(String s){return new Component(s);} }'
# Level / chunk doubles: any synchronous chunk access throws - the collector may only use LoadedBlocks.chunk.
S['net/minecraft/world/level/Level.java'] = '''package net.minecraft.world.level; public class Level {
 public Object getChunk(int x,int z){throw new IllegalStateException("sync chunk load "+x+","+z);}
 public Object getBlockState(Object pos){throw new IllegalStateException("getBlockState may load a chunk");}
 public int getHeight(Object type,int x,int z){throw new IllegalStateException("getHeight may load a chunk");} }'''
S['net/minecraft/world/level/chunk/LevelChunk.java'] = '''package net.minecraft.world.level.chunk; public class LevelChunk { public final int cx,cz; public LevelChunk(int cx,int cz){this.cx=cx;this.cz=cz;} }'''
S['com/yourname/radaraddon/world/LoadedBlocks.java'] = '''package com.yourname.radaraddon.world; import net.minecraft.world.level.Level; import net.minecraft.world.level.chunk.LevelChunk; import java.util.*;
public final class LoadedBlocks { public static final Set<Long> LOADED=new HashSet<>(); public static final List<long[]> CALLS=new ArrayList<>();
 public static long key(int cx,int cz){return ((long)cx<<32)|(cz&0xffffffffL);}
 public static LevelChunk chunk(Level level,int cx,int cz){CALLS.add(new long[]{cx,cz});return LOADED.contains(key(cx,cz))?new LevelChunk(cx,cz):null;} }'''
S['com/yourname/radaraddon/gps/GpsObservedSampler.java'] = '''package com.yourname.radaraddon.gps; import net.minecraft.world.level.Level; import net.minecraft.world.level.chunk.LevelChunk;
public final class GpsObservedSampler { public static int samples;
 public static GpsMapSample sample(Level level,LevelChunk chunk,int index){ if(chunk==null) throw new IllegalStateException("null chunk"); samples++;
  int wx=(chunk.cx<<4)+(index&15), wz=(chunk.cz<<4)+(index>>4); return new GpsMapSample(wx,wz,1,0xff8a7f6a,70);} }'''
# CompanySnapshot dependencies
S['com/yourname/radaraddon/compat/taov/TaovFactionBridge.java'] = '''package com.yourname.radaraddon.compat.taov; public final class TaovFactionBridge {
 public static int researchPoints(net.minecraft.server.level.ServerPlayer p){return p.rp;}
 public static boolean giveResearchPoints(net.minecraft.server.level.ServerPlayer p,int n){if(!p.bridge)return false;p.rp+=n;return true;}
 public record Contact(long islandKey,long factionId,String name,String factionName,String ethics,String status,int x,int z,int dist,int level,double friendliness,boolean ally,boolean metro,boolean war,double food,double luxury,double steel,double parts,double bm){} }'''
S['com/yourname/radaraddon/economy/CommodityIds.java'] = 'package com.yourname.radaraddon.economy; public final class CommodityIds { public static String displayName(String id){return id;} }'
S['net/minecraft/server/level/ServerPlayer.java'] = '''package net.minecraft.server.level; public class ServerPlayer { public java.util.List<String> said=new java.util.ArrayList<>();
 public int money,rp; public boolean bridge=true; public java.util.UUID id=java.util.UUID.randomUUID();
 public java.util.UUID getUUID(){return id;} public ServerPlayer server=this, containerMenu=this;
 public ServerPlayer getPlayerList(){return this;} public void saveAll(){} public void broadcastChanges(){}
 public ServerLevel overworld(){return level();} public ServerPlayer getInventory(){return this;} public void setChanged(){}
 public net.minecraft.nbt.CompoundTag tag=new net.minecraft.nbt.CompoundTag();
 public net.minecraft.nbt.CompoundTag getPersistentData(){return tag;}
 public java.util.List<Item> items=new java.util.ArrayList<>();
 public record Item(int type,int count){
  public boolean isEmpty(){return type==0;} public boolean hasTag(){return false;} public int getCount(){return count;}
  public boolean is(Item it){return type==it.type;} public int getMaxStackSize(){return 64;}
 }
 public void displayClientMessage(net.minecraft.network.chat.Component c,boolean b){said.add(c.getString());} public ServerLevel level(){return new ServerLevel();} }'''
S['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level; public class ServerLevel {
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return new net.minecraft.world.level.block.state.BlockState();} }'''
S['com/yourname/radaraddon/company/CompanyProfile.java'] = '''package com.yourname.radaraddon.company;
 public final class CompanyProfile {
  public long pendingMissionCheque, pendingMissionRp;
  public boolean isFounder(java.util.UUID player){return false;}
 }'''
S['com/yourname/radaraddon/company/CompanySavedData.java'] = '''package com.yourname.radaraddon.company;
 public final class CompanySavedData {
  public static CompanySavedData get(Object server){return new CompanySavedData();}
  public CompanyProfile byPlayer(java.util.UUID id){return null;}
  public void setDirty(){}
 }'''
S['com/yourname/radaraddon/company/DailyBoard.java'] = '''package com.yourname.radaraddon.company;
 public final class DailyBoard {public static final long DAY=24000;}'''
S['com/yourname/radaraddon/company/DailyOrders.java'] = '''package com.yourname.radaraddon.company;
 public final class DailyOrders {
  public static void acknowledge(Object player,java.util.UUID id,int day,boolean flip,boolean vehicle){}
 }'''
S['com/yourname/radaraddon/company/CompanyOps.java'] = '''package com.yourname.radaraddon.company; import net.minecraft.server.level.ServerPlayer; public final class CompanyOps {
 public static final double HALL_RANGE=16; public static String last="";
 public static CompanySnapshot snapshot(ServerPlayer p){return new CompanySnapshot();}
 public static String refreshOffers(ServerPlayer p){last="refresh";return null;} public static String create(ServerPlayer p,String s){return null;} public static String rename(ServerPlayer p,String s){return null;}
 public static String invite(ServerPlayer p,String s){return null;} public static String acceptInvite(ServerPlayer p){return null;} public static String leave(ServerPlayer p){return null;}
 public static String acceptOffer(ServerPlayer p,java.util.UUID u){return null;} public static String complete(ServerPlayer p,java.util.UUID u){return null;} public static String abandon(ServerPlayer p,java.util.UUID u){return null;}
 public static String strikePhoto(ServerPlayer p,java.util.UUID u){last="photo:"+u;return "photo";} }'''
# CompanyHallActionPacket dependencies
S['com/yourname/radaraddon/RadarAddonMod.java'] = '''package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final Reg COMPANY_HALL=new Reg(); public static class Reg { public Object get(){return this;} } }'''
S['net/minecraft/world/level/block/state/BlockState.java'] = 'package net.minecraft.world.level.block.state; public class BlockState { public boolean is(Object o){return true;} }'
S['net/minecraftforge/network/NetworkEvent.java'] = '''package net.minecraftforge.network; public class NetworkEvent { public static class Context {
 public net.minecraft.server.level.ServerPlayer sender; public void enqueueWork(Runnable r){r.run();} public void setPacketHandled(boolean b){}
 public net.minecraft.server.level.ServerPlayer getSender(){return sender;} } }'''
S['net/minecraftforge/network/PacketDistributor.java'] = '''package net.minecraftforge.network; public class PacketDistributor { public static final PacketDistributor PLAYER=new PacketDistributor();
 public Object with(java.util.function.Supplier<?> s){return s.get();} }'''
S['com/yourname/radaraddon/network/NetworkGuards.java'] = '''package com.yourname.radaraddon.network; public final class NetworkGuards {
 public static boolean requireNearBlock(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos pos,double r){return true;} }'''
S['com/yourname/radaraddon/network/RadarAddonNetwork.java'] = '''package com.yourname.radaraddon.network; public final class RadarAddonNetwork { public static final Chan INSTANCE=new Chan();
 public static final class Chan { public final java.util.List<Object> sent=new java.util.ArrayList<>(); public void send(Object target,Object msg){sent.add(msg);} } }'''
S['com/yourname/radaraddon/network/CompanyHallSyncPacket.java'] = '''package com.yourname.radaraddon.network; public class CompanyHallSyncPacket { public final com.yourname.radaraddon.company.CompanySnapshot snapshot;
 public CompanyHallSyncPacket(com.yourname.radaraddon.company.CompanySnapshot s){snapshot=s;} }'''
S['com/yourname/radaraddon/network/CompanyHallOpenPacket.java'] = '''package com.yourname.radaraddon.network; public class CompanyHallOpenPacket {
 public CompanyHallOpenPacket(com.yourname.radaraddon.company.CompanySnapshot s,net.minecraft.core.BlockPos p){} }'''

PROD = [
    'company/strike/StrikeConfig.java', 'company/strike/StrikeTarget.java', 'company/strike/StrikeHit.java',
    'company/strike/StrikeGrade.java', 'company/strike/StrikeResult.java', 'company/strike/StrikeScoring.java',
    'company/strike/StrikeContractData.java', 'company/strike/StrikeClaim.java', 'company/strike/StrikeTargetPicker.java',
    'company/strike/StrikeFont.java', 'company/strike/StrikePhotoInput.java', 'company/strike/StrikePhotoRenderer.java',
    'company/strike/StrikePhotoCodec.java', 'company/strike/StrikePhotoPalette.java', 'company/strike/StrikePhotoRaster.java',
    'company/strike/StrikePhotoCollector.java', 'company/strike/StrikeRules.java', 'company/CompanyContract.java', 'company/CompanyOffer.java',
    'company/DailyMission.java', 'company/DailyMissionKind.java',
    'company/CompanySnapshot.java', 'network/CompanyHallActionPacket.java', 'gps/GpsMapSample.java',
    'campaign/CampaignStrikeRaster.java', 'campaign/CampaignStrikeFlak.java', 'client/StrikeTargetClient.java',
]
PURE_DIRS = ['campaign/city', 'campaign/rail', 'campaign/siege']
PURE_SIEGE = ['SiegeSeeds.java', 'SiegeZone.java', 'SiegeSectors.java', 'SiegeLand.java', 'SiegeLayout.java', 'SiegeTerrain.java']


def main() -> int:
    args = sys.argv[1:]
    root = REPO
    if '--root' in args:
        root = pathlib.Path(args[args.index('--root') + 1]).resolve()
    src = root / 'src/main/java/com/yourname/radaraddon'
    preview = '--no-preview' not in args
    work = pathlib.Path(tempfile.mkdtemp(prefix='strike1-'))
    try:
        stub_dir = work / 'src'
        reward = (src / "campaign/CampaignRewards.java").read_text(encoding="utf8")
        S["com/yourname/radaraddon/campaign/CampaignRewards.java"] = """package com.yourname.radaraddon.campaign;
import java.util.*; import net.minecraft.nbt.*; import net.minecraft.server.level.ServerPlayer;
import com.yourname.radaraddon.compat.taov.TaovFactionBridge;
class Player { static final String PERSISTED_NBT_TAG="persistent"; }
class ShipYardConfig {static final int STACK_TO_CHEQUE=9;}
class ChequeCurrency {
 static boolean itemsPresent(){return true;}
 static ServerPlayer.Item stackItem(){return new ServerPlayer.Item(1,0);}
 static ServerPlayer.Item chequeItem(){return new ServerPlayer.Item(2,0);}
 static void giveChequePoints(ServerPlayer p,int n){p.money+=n;}
}
class CampaignSavedData {
 static CampaignSavedData get(Object level){return new CampaignSavedData();}
 Map<UUID,CompoundTag> rewards=CampaignRewards.rows;
 void setDirty(){}
}
public class CampaignRewards {
 public static final Map<UUID,CompoundTag> rows=new LinkedHashMap<>();
""" + reward[reward.index("    public record Balance"):]
        for rel, body in S.items():
            p = stub_dir / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding='utf-8')
        sources = [str(p) for p in stub_dir.rglob('*.java')]
        missing = []
        for rel in PROD:
            f = src / rel
            if f.exists():
                sources.append(str(f))
            else:
                missing.append(rel)
        for d in PURE_DIRS:
            for f in sorted((src / d).glob('*.java')):
                if d == 'campaign/siege' and f.name not in PURE_SIEGE:
                    continue
                sources.append(str(f))
        sources.append(str(REPO / 'tools/ai/strike-tests/StrikeChecks.java'))
        if missing:
            print('missing production sources:', ', '.join(missing))
        out = work / 'out'
        out.mkdir()
        javac = subprocess.run(['javac', '-encoding', 'UTF-8', '-nowarn', '-d', str(out), *sources], capture_output=True, text=True)
        if javac.returncode != 0:
            err = (javac.stdout + javac.stderr).strip().splitlines()
            print('\n'.join(err[:40]))
            print(f'FAIL: javac ({len(err)} lines)')
            return 1
        cp = str(out) + (';' if sys.platform == 'win32' else ':') + str(REPO / 'src/main/resources')
        cmd = ['java', '-Djava.awt.headless=true', '-cp', cp, 'StrikeChecks', str(REPO), str(root)]
        if preview:
            cmd.append(str(REPO / 'docs/ai/previews/strike1'))
        run = subprocess.run(cmd, cwd=str(REPO))
        return run.returncode
    finally:
        shutil.rmtree(work, ignore_errors=True)


if __name__ == '__main__':
    sys.exit(main())
