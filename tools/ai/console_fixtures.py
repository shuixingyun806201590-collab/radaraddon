"""javac fixture kit for the PL-008 console (D2a) tests.

Compiles REAL `console/` sources (HEAD worktree, or an older revision for --old, or a mutated copy for --mutate)
next to explicit Minecraft/Forge boundary stubs. The FriendlyByteBuf stub is byte-exact (same layout as vanilla:
BlockPos = long, VarInt, UTF with length prefix) so packet sizes measured here are the wire sizes.
Nothing here starts Minecraft; results are "stub-harness passes", never "game verified".
"""
import os
import shutil
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/java"
PKG = "com/yourname/radaraddon/"
# integrate-20261014 head when D2a started: no console/ package exists there.
OLD_REV = "8ff6eba5"
# feat/pl008-int head when D2b (wiring) started: panels/parts exist, no ConsoleGraph / ConsoleSignal / ConsoleCorePorts.
OLD_REV_D2B = "adb5dfc6"

# Real production classes compiled by every console test (pure + packet layer).
REAL = [
    "console/ConsolePanelKind.java", "console/ConsoleFaceFrame.java", "console/ConsoleHit.java",
    "console/ConsolePartPortSpec.java", "console/ConsolePartField.java", "console/ConsoleAct.java",
    "console/ConsolePartType.java", "console/ConsolePartTypes.java", "console/ConsolePart.java", "console/ConsoleAntMsg.java",
    "console/ConsolePanelParts.java", "console/ConsoleActGate.java", "console/ConsolePartLease.java",
    "console/ConsoleActRules.java", "console/ConsoleActPacket.java", "console/ConsolePanelSyncPacket.java",
    "console/ConsoleValueEntry.java", "console/ConsoleValuePacket.java", "console/ConsolePartCensus.java",
    # D1 pure membership (ConsoleCableEnd reads ConsoleMembers.MAX_DEPTH)
    "console/ConsoleNodeKind.java", "console/ConsoleScan.java", "console/ConsoleMeasure.java",
    "console/ConsolePlaceVerdict.java", "console/ConsoleMembers.java",
    # D2b wiring: pure graph layer + feedback packet
    "console/ConsoleSignal.java", "console/ConsoleCableEnd.java", "console/ConsoleCable.java", "console/ConsolePort.java",
    "console/ConsoleCorePorts.java", "console/ConsoleCoreInputs.java", "console/ConsoleGraphHost.java",
    "console/ConsoleGraph.java", "console/ConsoleFeedbackPacket.java", "console/ConsolePartPorts.java",
    "console/ConsoleCablePath.java", "console/ConsolePortGeometry.java", "console/ConsoleVideoHandle.java",
]


def javac():
    env = os.environ.get("RADAR_JAVAC")
    if env:
        return env
    home = os.environ.get("JAVA_HOME")
    suffix = ".exe" if os.name == "nt" else ""
    if home and (Path(home) / "bin" / ("javac" + suffix)).is_file():
        return str(Path(home) / "bin" / ("javac" + suffix))
    found = shutil.which("javac")
    if not found:
        raise SystemExit("no javac")
    return found


def java():
    return str(Path(javac()).with_name("java.exe" if os.name == "nt" else "java"))


def source(rel, rev=None):
    if rev is None:
        p = JAVA / PKG / rel
        return p.read_text(encoding="utf-8-sig") if p.is_file() else None
    r = subprocess.run(["git", "-C", str(ROOT), "show", f"{rev}:src/main/java/{PKG}{rel}"],
                       capture_output=True, text=True, encoding="utf-8", errors="replace")
    return r.stdout if r.returncode == 0 else None


class Tree:
    def __init__(self):
        self.files = {}

    def add(self, name, body):
        pkg, _, _cls = name.rpartition(".")
        self.files[name.replace(".", "/") + ".java"] = ("package " + pkg + ";\n" if pkg else "") + body
        return self

    def real(self, rel, rev=None, mutate=None):
        text = source(rel, rev)
        if text is None:
            raise FileNotFoundError(rel)
        if mutate:
            old, new = mutate
            if old not in text:
                raise AssertionError(f"mutation anchor missing in {rel}: {old!r}")
            text = text.replace(old, new, 1)
        self.files[PKG + rel] = text
        return self


def compile_run(tree, main, timeout=90):
    with tempfile.TemporaryDirectory(prefix="console-") as d:
        p = Path(d)
        for k, v in tree.files.items():
            dest = p / "src" / k
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text(v, encoding="utf-8")
        sources = [str(x) for x in (p / "src").rglob("*.java")]
        c = subprocess.run([javac(), "-encoding", "UTF-8", "-nowarn", "-d", str(p / "classes"), *sources],
                           capture_output=True, text=True, encoding="utf-8", errors="replace")
        if c.returncode:
            return False, "COMPILE\n" + c.stdout + c.stderr
        env = dict(os.environ)
        env.pop("JAVA_TOOL_OPTIONS", None)
        r = subprocess.run([java(), "-Djava.awt.headless=true", "-cp", str(p / "classes"), main],
                           capture_output=True, text=True, encoding="utf-8", errors="replace",
                           timeout=timeout, cwd=str(ROOT), env=env)
        return r.returncode == 0, r.stdout + r.stderr


# ---------------------------------------------------------------- Minecraft / Forge boundary stubs

DIRECTION = '''public enum Direction {
 DOWN(0,-1,0), UP(0,1,0), NORTH(0,0,-1), SOUTH(0,0,1), WEST(-1,0,0), EAST(1,0,0);
 public enum Axis { X, Y, Z; public boolean isHorizontal(){return this!=Y;} public boolean isVertical(){return this==Y;} }
 private final int sx,sy,sz; Direction(int x,int y,int z){sx=x;sy=y;sz=z;}
 public int getStepX(){return sx;} public int getStepY(){return sy;} public int getStepZ(){return sz;}
 public Axis getAxis(){return sx!=0?Axis.X:(sy!=0?Axis.Y:Axis.Z);}
 public Direction getOpposite(){switch(this){case DOWN:return UP;case UP:return DOWN;case NORTH:return SOUTH;case SOUTH:return NORTH;case WEST:return EAST;default:return WEST;}}
 /** vanilla: N->E->S->W->N viewed from above */
 public Direction getClockWise(){switch(this){case NORTH:return EAST;case EAST:return SOUTH;case SOUTH:return WEST;case WEST:return NORTH;default:throw new IllegalStateException();}}
 public Direction getCounterClockWise(){switch(this){case NORTH:return WEST;case WEST:return SOUTH;case SOUTH:return EAST;case EAST:return NORTH;default:throw new IllegalStateException();}}
 public int get2DDataValue(){switch(this){case SOUTH:return 0;case WEST:return 1;case NORTH:return 2;case EAST:return 3;default:return -1;}}
}'''

BLOCKPOS = '''public final class BlockPos {
 private final int x,y,z; public static final BlockPos ZERO=new BlockPos(0,0,0);
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;}
 public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public BlockPos immutable(){return this;}
 public long asLong(){return (((long)x&0x3FFFFFF)<<38)|(((long)z&0x3FFFFFF)<<12)|((long)y&0xFFF);}
 public static BlockPos of(long v){return new BlockPos((int)(v>>38),(int)(v<<52>>52),(int)(v<<26>>38));}
 public BlockPos relative(Direction d){return new BlockPos(x+d.getStepX(),y+d.getStepY(),z+d.getStepZ());}
 public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public String toShortString(){return x+", "+y+", "+z;}
 @Override public boolean equals(Object o){return o instanceof BlockPos b&&b.x==x&&b.y==y&&b.z==z;}
 @Override public int hashCode(){return (y+z*31)*31+x;} @Override public String toString(){return "BlockPos{"+x+","+y+","+z+"}";}
}'''

TAG = '''public interface Tag { int TAG_BYTE=1; int TAG_INT=3; int TAG_LONG=4; int TAG_FLOAT=5; int TAG_STRING=8; int TAG_LIST=9; int TAG_COMPOUND=10; int TAG_LONG_ARRAY=12; Tag copy(); }'''

COMPOUND = '''import java.util.*;
public class CompoundTag implements Tag {
 private final Map<String,Object> m=new LinkedHashMap<>();
 public void putBoolean(String k,boolean v){m.put(k,(byte)(v?1:0));} public boolean getBoolean(String k){return getByte(k)!=0;}
 public void putByte(String k,byte v){m.put(k,v);} public byte getByte(String k){Object o=m.get(k);return o instanceof Number n?n.byteValue():0;}
 public void putInt(String k,int v){m.put(k,v);} public int getInt(String k){Object o=m.get(k);return o instanceof Number n?n.intValue():0;}
 public void putLong(String k,long v){m.put(k,v);} public long getLong(String k){Object o=m.get(k);return o instanceof Number n?n.longValue():0;}
 public void putFloat(String k,float v){m.put(k,v);} public float getFloat(String k){Object o=m.get(k);return o instanceof Number n?n.floatValue():0f;}
 public void putString(String k,String v){m.put(k,v);} public String getString(String k){Object o=m.get(k);return o instanceof String s?s:"";}
 public void put(String k,Tag v){m.put(k,v);} public CompoundTag getCompound(String k){Object o=m.get(k);return o instanceof CompoundTag c?c:new CompoundTag();}
 public ListTag getList(String k,int type){Object o=m.get(k);return o instanceof ListTag l?l:new ListTag();}
 public boolean contains(String k){return m.containsKey(k);}
 public boolean contains(String k,int type){Object o=m.get(k);if(o==null)return false;switch(type){case TAG_INT:return o instanceof Integer;case TAG_LIST:return o instanceof ListTag;case TAG_COMPOUND:return o instanceof CompoundTag;case TAG_STRING:return o instanceof String;default:return true;}}
 public Set<String> getAllKeys(){return m.keySet();}
 public void putLongArray(String k,long[] v){m.put(k,v.clone());} public long[] getLongArray(String k){Object o=m.get(k);return o instanceof long[] a?a.clone():new long[0];}
 public void remove(String k){m.remove(k);} public boolean isEmpty(){return m.isEmpty();}
 public void merge(CompoundTag o){for(var e:o.m.entrySet()){Object v=e.getValue();m.put(e.getKey(),v instanceof Tag t?t.copy():v);}}
 public CompoundTag copy(){CompoundTag c=new CompoundTag();for(var e:m.entrySet()){Object v=e.getValue();c.m.put(e.getKey(),v instanceof Tag t?t.copy():v instanceof long[] a?a.clone():v);}return c;}
 @Override public boolean equals(Object o){if(!(o instanceof CompoundTag c)||c.m.size()!=m.size())return false;for(var e:m.entrySet()){Object a=e.getValue(),b=c.m.get(e.getKey());if(a instanceof long[] x){if(!(b instanceof long[] y)||!Arrays.equals(x,y))return false;}else if(!Objects.equals(a,b))return false;}return true;}
 @Override public int hashCode(){return m.keySet().hashCode();}
 @Override public String toString(){return m.toString();}
}'''

LISTTAG = '''import java.util.*;
public class ListTag extends ArrayList<Tag> implements Tag {
 public CompoundTag getCompound(int i){Tag t=get(i);return t instanceof CompoundTag c?c:new CompoundTag();}
 public ListTag copy(){ListTag c=new ListTag();for(Tag t:this)c.add(t.copy());return c;}
}'''

# Byte-exact vanilla layout.
BYTEBUF = '''import java.io.*;import java.nio.charset.StandardCharsets;import net.minecraft.core.BlockPos;
public class FriendlyByteBuf {
 private final ByteArrayOutputStream out=new ByteArrayOutputStream(); private final DataOutputStream o=new DataOutputStream(out);
 private DataInputStream in; private byte[] src;
 public FriendlyByteBuf(){} public FriendlyByteBuf(byte[] b){src=b;in=new DataInputStream(new ByteArrayInputStream(b));}
 public byte[] bytes(){return out.toByteArray();}
 /** like a netty buffer: a write-only buffer can be read back from its start */
 private DataInputStream in(){if(in==null)in=new DataInputStream(new ByteArrayInputStream(out.toByteArray()));return in;}
 private RuntimeException io(IOException e){return new IllegalStateException("buffer underflow",e);}
 public FriendlyByteBuf writeByte(int v){try{o.writeByte(v);}catch(IOException e){throw io(e);}return this;}
 public byte readByte(){try{return in().readByte();}catch(IOException e){throw io(e);}}
 public FriendlyByteBuf writeBoolean(boolean v){return writeByte(v?1:0);} public boolean readBoolean(){return readByte()!=0;}
 public FriendlyByteBuf writeShort(int v){try{o.writeShort(v);}catch(IOException e){throw io(e);}return this;}
 public short readShort(){try{return in().readShort();}catch(IOException e){throw io(e);}}
 public FriendlyByteBuf writeInt(int v){try{o.writeInt(v);}catch(IOException e){throw io(e);}return this;}
 public int readInt(){try{return in().readInt();}catch(IOException e){throw io(e);}}
 public FriendlyByteBuf writeLong(long v){try{o.writeLong(v);}catch(IOException e){throw io(e);}return this;}
 public long readLong(){try{return in().readLong();}catch(IOException e){throw io(e);}}
 public FriendlyByteBuf writeFloat(float v){try{o.writeFloat(v);}catch(IOException e){throw io(e);}return this;}
 public float readFloat(){try{return in().readFloat();}catch(IOException e){throw io(e);}}
 public FriendlyByteBuf writeVarInt(int v){while((v&-128)!=0){writeByte(v&127|128);v>>>=7;}writeByte(v);return this;}
 public int readVarInt(){int r=0,n=0;byte b;do{b=readByte();r|=(b&127)<<(n++*7);if(n>5)throw new IllegalStateException("VarInt too big");}while((b&128)==128);return r;}
 public FriendlyByteBuf writeBlockPos(BlockPos p){return writeLong(p.asLong());} public BlockPos readBlockPos(){return BlockPos.of(readLong());}
 public FriendlyByteBuf writeLongArray(long[] a){writeVarInt(a.length);for(long x:a)writeLong(x);return this;}
 /** vanilla throws DecoderException past max; the stub throws IllegalStateException */
 public long[] readLongArray(long[] into,int max){int n=readVarInt();if(n>max)throw new IllegalStateException("LongArray with size "+n+" is bigger than allowed "+max);long[] a=new long[n];for(int i=0;i<n;i++)a[i]=readLong();return a;}
 public FriendlyByteBuf writeUtf(String s,int max){if(s.length()>max)throw new IllegalArgumentException("String too long");byte[] b=s.getBytes(StandardCharsets.UTF_8);if(b.length>max*3)throw new IllegalArgumentException("String too big");writeVarInt(b.length);try{o.write(b);}catch(IOException e){throw io(e);}return this;}
 public String readUtf(int max){int n=readVarInt();if(n>max*3||n<0)throw new IllegalStateException("String too big");byte[] b=new byte[n];try{in().readFully(b);}catch(IOException e){throw io(e);}String s=new String(b,StandardCharsets.UTF_8);if(s.length()>max)throw new IllegalStateException("String too long");return s;}
}'''

NETWORK_EVENT = '''public class NetworkEvent { public static class Context { public void enqueueWork(Runnable r){r.run();} public net.minecraft.server.level.ServerPlayer getSender(){return null;} public void setPacketHandled(boolean b){} } }'''


def base_tree():
    t = Tree()
    t.add("net.minecraft.core.Direction", DIRECTION)
    t.add("net.minecraft.core.BlockPos", BLOCKPOS)
    t.add("net.minecraft.nbt.Tag", TAG)
    t.add("net.minecraft.nbt.CompoundTag", COMPOUND)
    t.add("net.minecraft.nbt.ListTag", LISTTAG)
    t.add("net.minecraft.network.FriendlyByteBuf", BYTEBUF)
    t.add("net.minecraft.server.level.ServerPlayer", "public class ServerPlayer {}")
    t.add("net.minecraft.world.level.Level", "public class Level {}")
    t.add("net.minecraft.world.level.block.entity.BlockEntity", "public class BlockEntity {}")
    t.add("net.minecraftforge.network.NetworkEvent", NETWORK_EVENT)
    t.add("net.minecraftforge.api.distmarker.Dist", "public enum Dist { CLIENT, DEDICATED_SERVER }")
    t.add("net.minecraftforge.fml.DistExecutor",
          "public class DistExecutor { public static <T> T unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist d, java.util.function.Supplier<Runnable> r){return null;} }")
    t.add("org.jetbrains.annotations.Nullable",
          "import java.lang.annotation.*; @Retention(RetentionPolicy.CLASS) public @interface Nullable {}")
    # production glue that needs the live server: stubbed so the packet layer compiles
    t.add("com.yourname.radaraddon.console.ConsoleActServer",
          "public final class ConsoleActServer { public static int handled; public static void handle(ConsoleActPacket p, net.minecraft.server.level.ServerPlayer s){handled++;} }")
    t.add("com.yourname.radaraddon.console.ConsolePanelBlockEntity",
          "public class ConsolePanelBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity { public ConsolePanelParts parts(){return new ConsolePanelParts();}"
          " public net.minecraft.core.BlockPos getBlockPos(){return null;} public net.minecraft.core.BlockPos corePos(){return null;} }")
    t.add("com.yourname.radaraddon.world.ExistingBlockEntities",
          "public final class ExistingBlockEntities { public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l, net.minecraft.core.BlockPos p){return null;} }")
    t.add("com.yourname.radaraddon.client.console.ConsoleClientSync",
          "public final class ConsoleClientSync { public static Object lastFeedback; public static void applyPanel(Object p){} public static void applyValues(Object p){} public static void feedback(Object p){lastFeedback=p;} }")
    return t


def real_tree(rev=None, mutations=None):
    """All REAL console classes; `mutations` = {rel: (old, new)} applied to copies for --mutate."""
    t = base_tree()
    mutations = mutations or {}
    for rel in REAL:
        t.real(rel, rev, mutations.get(rel))
    return t


def run_mutations(harness_name, harness_src, mutations):
    """Each mutation must make the harness FAIL (compile error counts as killed only if the mutation
    removed an API on purpose; we require a runtime assertion failure or compile failure, both reported)."""
    killed = 0
    for label, (rel, old, new) in mutations.items():
        t = real_tree(mutations={rel: (old, new)})
        t.files[harness_name + ".java"] = harness_src
        ok, out = compile_run(t, harness_name)
        status = "KILLED" if not ok else "SURVIVED"
        if not ok:
            killed += 1
        tail = [x for x in out.strip().splitlines() if x.strip()][-1:] if out.strip() else []
        print(f"  mutation {label}: {status} {' '.join(tail)[:160]}")
    return killed
