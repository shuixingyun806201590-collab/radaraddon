"""PL-014 RADIO-R1 offline checks: compile the REAL tactical radio classes with javac and drive them
through world/player/network stand-ins.

Real classes compiled: RadioNetOps, RadioNetSavedData, RadioNetIndex, RadioStationSnap, RadioStationPublish,
RadioMarkSnap, RadioCallSnap, RadioNetPhrase(s), RadioNatoCatalog/Type, RadioNetRules, RadioNetView,
RadioJointTask/Member/Review, TacticalRadioBlockEntity, MiluNoGrief, RadioServerConfig, MiluStrikeJob, network.RadioNetSyncPacket,
client.RadioNetClient.  Stand-ins: Minecraft/Forge types, VS2 helpers, IFF registry, FCR/CIC blocks, network send.

Not a Forge/gradle compile and not an in-game test.

Usage: python tools/ai/test_radio_r1.py            (current tree, plus mutants and pre-fix baseline)
       python tools/ai/test_radio_r1.py --quick    (current tree only)
"""
from pathlib import Path
import os, re, shutil, subprocess, sys, tempfile

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
P = 'com/yourname/radaraddon/'
BASELINE = '032ced36'  # pre-RADIO-R1 integrate head; do not move


def jdk():
    for name in ('javac', 'java'):
        if not shutil.which(name):
            win = Path(r"C:\Program Files\BellSoft\LibericaJDK-17\bin")
            return str(win / 'javac.exe'), str(win / 'java.exe')
    return shutil.which('javac'), shutil.which('java')


S = {}


def stub(name, body):
    pkg = name.rsplit('/', 1)[0].replace('/', '.')
    S[name + '.java'] = 'package ' + pkg + ';\n' + body


# ---------------------------------------------------------------- annotations / misc
stub('org/jetbrains/annotations/Nullable', '@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS) public @interface Nullable {}')
stub('javax/annotation/Nullable', '@java.lang.annotation.Retention(java.lang.annotation.RetentionPolicy.CLASS) public @interface Nullable {}')

# ---------------------------------------------------------------- core MC types
stub('net/minecraft/core/BlockPos', '''public record BlockPos(int x, int y, int z) {
 public static final BlockPos ZERO = new BlockPos(0, 0, 0);
 public BlockPos immutable() { return this; }
 public long asLong() { return ((long) (x & 0x3FFFFFF) << 38) | ((long) (z & 0x3FFFFFF) << 12) | (y & 0xFFF); }
 public static BlockPos of(long n) { return new BlockPos((int) (n >> 38), (int) (n << 52 >> 52), (int) (n << 26 >> 38)); }
 public int getX() { return x; } public int getY() { return y; } public int getZ() { return z; }
}''')
stub('net/minecraft/world/phys/Vec3', '''public class Vec3 {
 public static final Vec3 ZERO = new Vec3(0, 0, 0);
 public final double x, y, z;
 public Vec3(double a, double b, double c) { x = a; y = b; z = c; }
 public double distanceToSqr(Vec3 v) { return distanceToSqr(v.x, v.y, v.z); }
 public double distanceToSqr(double a, double b, double c) { return (x-a)*(x-a)+(y-b)*(y-b)+(z-c)*(z-c); }
 public double distanceTo(Vec3 v) { return Math.sqrt(distanceToSqr(v)); }
}''')
stub('net/minecraft/world/phys/AABB', '''public class AABB { public double minX, minY, minZ, maxX, maxY, maxZ;
 public AABB() {}
 public AABB(Vec3 a, Vec3 b) { minX = Math.min(a.x, b.x); minY = Math.min(a.y, b.y); minZ = Math.min(a.z, b.z); maxX = Math.max(a.x, b.x); maxY = Math.max(a.y, b.y); maxZ = Math.max(a.z, b.z); }
 public AABB inflate(double r) { AABB o = new AABB(); o.minX = minX - r; o.minY = minY - r; o.minZ = minZ - r; o.maxX = maxX + r; o.maxY = maxY + r; o.maxZ = maxZ + r; return o; }
 public boolean contains(Vec3 v) { return v.x >= minX && v.x <= maxX && v.y >= minY && v.y <= maxY && v.z >= minZ && v.z <= maxZ; }
}''')
stub('net/minecraft/world/entity/Entity', '''public class Entity {
 public net.minecraft.world.phys.Vec3 pos; public boolean alive = true; final net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
 public Entity(double x, double y, double z) { pos = new net.minecraft.world.phys.Vec3(x, y, z); }
 public net.minecraft.nbt.CompoundTag getPersistentData() { return data; }
 public boolean isAlive() { return alive; }
}''')
stub('net/minecraftforge/common/ForgeConfigSpec', '''public class ForgeConfigSpec {
 public static class BooleanValue { public boolean get() { throw new IllegalStateException("not loaded"); } }
 public static class Builder {
  public Builder push(String s) { return this; } public Builder pop() { return this; } public Builder comment(String s) { return this; }
  public BooleanValue define(String k, boolean d) { return new BooleanValue(); } public ForgeConfigSpec build() { return new ForgeConfigSpec(); }
 }
}''')
stub('net/minecraft/world/phys/HitResult', '''public class HitResult {
 public enum Type { MISS, BLOCK, ENTITY }
 public Type type = Type.MISS; public Vec3 loc = Vec3.ZERO;
 public Type getType() { return type; } public Vec3 getLocation() { return loc; }
}''')
stub('net/minecraft/world/phys/BlockHitResult', 'public class BlockHitResult extends HitResult { public net.minecraft.core.BlockPos pos; public net.minecraft.core.BlockPos getBlockPos() { return pos; } }')
stub('net/minecraft/resources/ResourceKey', 'public record ResourceKey<T>(String id) {}')
stub('net/minecraft/network/chat/Component', 'public record Component(String text) { public static Component literal(String s) { return new Component(s); } }')
stub('net/minecraft/sounds/SoundEvent', 'public class SoundEvent {}')
stub('net/minecraft/sounds/SoundSource', 'public enum SoundSource { NEUTRAL }')
stub('net/minecraft/util/RandomSource', '''public class RandomSource {
 private final java.util.Random r = new java.util.Random(7);
 public int nextInt(int n) { return r.nextInt(n); }
 public double nextDouble() { return r.nextDouble(); }
}''')
stub('net/minecraft/world/item/Item', 'public class Item {}')
stub('net/minecraft/world/entity/EquipmentSlot', 'public enum EquipmentSlot { MAINHAND, OFFHAND, FEET, LEGS, CHEST, HEAD }')
stub('net/minecraft/world/item/ItemStack', '''public class ItemStack { public boolean on; public int iff;
 public static final ItemStack EMPTY = new ItemStack();
 public net.minecraft.world.item.Item item; net.minecraft.nbt.CompoundTag tag;
 public ItemStack() {} public ItemStack(net.minecraft.world.item.Item i) { item = i; }
 public boolean isEmpty() { return item == null; } public boolean is(net.minecraft.world.item.Item i) { return item != null && item == i; }
 public net.minecraft.nbt.CompoundTag getTag() { return tag; }
 public net.minecraft.nbt.CompoundTag getOrCreateTag() { if (tag == null) tag = new net.minecraft.nbt.CompoundTag(); return tag; }
}''')
stub('net/minecraft/world/level/block/Block', 'public class Block {}')
stub('net/minecraft/world/level/block/entity/BlockEntityType', 'public class BlockEntityType<T> {}')
stub('net/minecraft/world/level/block/state/BlockState', '''public class BlockState {
 public final net.minecraft.world.level.block.Block block;
 public BlockState(net.minecraft.world.level.block.Block b) { block = b; }
 public boolean is(net.minecraft.world.level.block.Block b) { return block == b; }
}''')
stub('net/minecraft/world/level/Level', '''public class Level {
 public final net.minecraft.resources.ResourceKey<Level> dim;
 public Level(String id) { dim = new net.minecraft.resources.ResourceKey<>(id); }
 public net.minecraft.resources.ResourceKey<Level> dimension() { return dim; }
 public boolean isClientSide() { return false; }
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p) { return null; }
}''')
stub('net/minecraft/world/level/block/entity/BlockEntity', '''public class BlockEntity {
 protected net.minecraft.world.level.Level level; protected final net.minecraft.core.BlockPos worldPosition; private boolean removed;
 public int changed;
 public BlockEntity(Object type, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState st) { worldPosition = pos; }
 public void setLevel(net.minecraft.world.level.Level l) { level = l; }
 public net.minecraft.core.BlockPos getBlockPos() { return worldPosition; }
 public void setChanged() { changed++; }
 public boolean isRemoved() { return removed; }
 public void setRemoved() { removed = true; }
 public void onLoad() {}
 protected void saveAdditional(net.minecraft.nbt.CompoundTag t) {}
 public void load(net.minecraft.nbt.CompoundTag t) {}
}''')
stub('net/minecraft/world/level/saveddata/SavedData', '''public abstract class SavedData {
 public int dirty; public void setDirty() { dirty++; }
 public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag n);
}''')
stub('net/minecraft/server/level/ServerLevel', '''public class ServerLevel extends net.minecraft.world.level.Level {
 public long now = 1000;
 public final net.minecraft.util.RandomSource random = new net.minecraft.util.RandomSource();
 public final java.util.List<ServerPlayer> players = new java.util.ArrayList<>();
 public final java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.state.BlockState> states = new java.util.HashMap<>();
 public final java.util.Map<net.minecraft.core.BlockPos, net.minecraft.world.level.block.entity.BlockEntity> bes = new java.util.HashMap<>();
 public final java.util.Map<net.minecraft.core.BlockPos, Long> ships = new java.util.HashMap<>();
 public final Storage storage = new Storage();
 public final java.util.List<net.minecraft.world.entity.Entity> entities = new java.util.ArrayList<>();
 public ServerLevel(String id) { super(id); }
 public <T extends net.minecraft.world.entity.Entity> java.util.List<T> getEntitiesOfClass(Class<T> c, net.minecraft.world.phys.AABB box, java.util.function.Predicate<? super T> f) {
  java.util.List<T> out = new java.util.ArrayList<>(); for (var e : entities) if (c.isInstance(e) && box.contains(e.pos) && f.test(c.cast(e))) out.add(c.cast(e)); return out; }
 public Storage getDataStorage() { return storage; }
 public long getGameTime() { return now; }
 public java.util.List<ServerPlayer> players() { return players; }
 public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p) { return states.get(p); }
 public void playSound(Object a, double x, double y, double z, net.minecraft.sounds.SoundEvent s, net.minecraft.sounds.SoundSource src, float v, float p) {}
 public static class Storage {
  public final java.util.Map<String, Object> data = new java.util.HashMap<>();
  @SuppressWarnings("unchecked")
  public <T> T computeIfAbsent(java.util.function.Function<net.minecraft.nbt.CompoundTag, T> load, java.util.function.Supplier<T> make, String key) {
   return (T) data.computeIfAbsent(key, k -> make.get());
  }
 }
}''')
stub('com/mojang/authlib/GameProfile', 'public record GameProfile(java.util.UUID id, String name) { public String getName() { return name; } }')
stub('net/minecraft/server/level/ServerPlayer', '''public class ServerPlayer {
 public final java.util.UUID uuid; public final String name; public ServerLevel lvl; public net.minecraft.world.phys.Vec3 pos;
 public net.minecraft.world.phys.HitResult pickResult = new net.minecraft.world.phys.HitResult();
 public net.minecraft.world.item.ItemStack laser, chest;
 public net.minecraft.world.item.ItemStack getItemBySlot(net.minecraft.world.entity.EquipmentSlot s) { return s == net.minecraft.world.entity.EquipmentSlot.CHEST && chest != null ? chest : net.minecraft.world.item.ItemStack.EMPTY; }
 public final java.util.List<String> bar = new java.util.ArrayList<>();
 public ServerPlayer(String n, ServerLevel l, double x, double y, double z) { name = n; uuid = java.util.UUID.nameUUIDFromBytes(n.getBytes()); lvl = l; pos = new net.minecraft.world.phys.Vec3(x, y, z); l.players.add(this); }
 public net.minecraft.world.level.Level level() { return lvl; }
 public ServerLevel serverLevel() { return lvl; }
 public java.util.UUID getUUID() { return uuid; }
 public com.mojang.authlib.GameProfile getGameProfile() { return new com.mojang.authlib.GameProfile(uuid, name); }
 public net.minecraft.world.phys.Vec3 position() { return pos; }
 public net.minecraft.core.BlockPos blockPosition() { return new net.minecraft.core.BlockPos((int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z)); }
 public net.minecraft.world.phys.HitResult pick(double d, float f, boolean b) { return pickResult; }
 public void displayClientMessage(net.minecraft.network.chat.Component c, boolean b) { bar.add(c.text()); }
}''')

# ---------------------------------------------------------------- NBT
stub('net/minecraft/nbt/Tag', 'public interface Tag { int TAG_COMPOUND = 10; }')
stub('net/minecraft/nbt/ListTag', '''public class ListTag extends java.util.ArrayList<Tag> implements Tag {
 public CompoundTag getCompound(int i) { return (CompoundTag) get(i); }
}''')
stub('net/minecraft/nbt/CompoundTag', '''public class CompoundTag implements Tag {
 private final java.util.Map<String, Object> m = new java.util.HashMap<>();
 private Object g(String k, Object d) { Object v = m.get(k); return v == null ? d : v; }
 public void putInt(String k, int v) { m.put(k, v); } public int getInt(String k) { return ((Number) g(k, 0)).intValue(); }
 public void putLong(String k, long v) { m.put(k, v); } public long getLong(String k) { return ((Number) g(k, 0L)).longValue(); }
 public void putDouble(String k, double v) { m.put(k, v); } public double getDouble(String k) { return ((Number) g(k, 0.0)).doubleValue(); }
 public void putByte(String k, byte v) { m.put(k, v); } public byte getByte(String k) { return ((Number) g(k, (byte) 0)).byteValue(); }
 public void putBoolean(String k, boolean v) { m.put(k, v); } public boolean getBoolean(String k) { return (Boolean) g(k, false); }
 public void putString(String k, String v) { m.put(k, v); } public String getString(String k) { return (String) g(k, ""); }
 public void putUUID(String k, java.util.UUID v) { m.put(k, v); } public java.util.UUID getUUID(String k) { return (java.util.UUID) m.get(k); }
 public boolean hasUUID(String k) { return m.get(k) instanceof java.util.UUID; }
 public void put(String k, Tag v) { m.put(k, v); }
 public CompoundTag getCompound(String k) { Object v = m.get(k); return v instanceof CompoundTag c ? c : new CompoundTag(); }
 public ListTag getList(String k, int type) { Object v = m.get(k); return v instanceof ListTag l ? l : new ListTag(); }
 public boolean contains(String k) { return m.containsKey(k); }
 public boolean contains(String k, int type) { Object v = m.get(k); return type == TAG_COMPOUND ? v instanceof CompoundTag : v != null; }
}''')

# ---------------------------------------------------------------- network
stub('net/minecraft/network/FriendlyByteBuf', '''public class FriendlyByteBuf {
 private byte[] b = new byte[256]; private int w, r;
 private void put(int v) { if (w == b.length) b = java.util.Arrays.copyOf(b, b.length * 2); b[w++] = (byte) v; }
 private int get() { if (r >= w) throw new IndexOutOfBoundsException("read past end"); return b[r++] & 0xFF; }
 public int readableBytes() { return w - r; }
 public void writeByte(int v) { put(v); } public byte readByte() { return (byte) get(); }
 public void writeBoolean(boolean v) { put(v ? 1 : 0); } public boolean readBoolean() { return get() != 0; }
 public void writeLong(long v) { for (int i = 7; i >= 0; i--) put((int) (v >>> (i * 8))); }
 public long readLong() { long v = 0; for (int i = 0; i < 8; i++) v = (v << 8) | get(); return v; }
 public void writeDouble(double d) { writeLong(Double.doubleToRawLongBits(d)); } public double readDouble() { return Double.longBitsToDouble(readLong()); }
 public void writeVarInt(int v) { while ((v & ~0x7F) != 0) { put((v & 0x7F) | 0x80); v >>>= 7; } put(v); }
 public int readVarInt() { int v = 0, s = 0, c; do { c = get(); v |= (c & 0x7F) << s; s += 7; if (s > 35) throw new RuntimeException("VarInt too big"); } while ((c & 0x80) != 0); return v; }
 public void writeUUID(java.util.UUID u) { writeLong(u.getMostSignificantBits()); writeLong(u.getLeastSignificantBits()); }
 public java.util.UUID readUUID() { return new java.util.UUID(readLong(), readLong()); }
 public void writeBlockPos(net.minecraft.core.BlockPos p) { writeLong(p.asLong()); } public net.minecraft.core.BlockPos readBlockPos() { return net.minecraft.core.BlockPos.of(readLong()); }
 public void writeUtf(String s, int max) {
  if (s.length() > max) throw new RuntimeException("String too big (was " + s.length() + " characters, max " + max + ")");
  byte[] u = s.getBytes(java.nio.charset.StandardCharsets.UTF_8); writeVarInt(u.length); for (byte x : u) put(x);
 }
 public String readUtf(int max) {
  int n = readVarInt(); if (n < 0 || n > max * 4) throw new RuntimeException("The received encoded string buffer length is longer than maximum allowed (" + n + ")");
  byte[] u = new byte[n]; for (int i = 0; i < n; i++) u[i] = (byte) get();
  String s = new String(u, java.nio.charset.StandardCharsets.UTF_8); if (s.length() > max) throw new RuntimeException("string too long"); return s;
 }
}''')
stub('net/minecraftforge/api/distmarker/Dist', 'public enum Dist { CLIENT, DEDICATED_SERVER }')
stub('net/minecraftforge/fml/loading/FMLEnvironment', 'public class FMLEnvironment { public static net.minecraftforge.api.distmarker.Dist dist = net.minecraftforge.api.distmarker.Dist.DEDICATED_SERVER; }')
stub('net/minecraftforge/network/NetworkEvent', '''public class NetworkEvent { public static class Context {
 public void enqueueWork(Runnable r) { r.run(); } public void setPacketHandled(boolean b) {}
 public net.minecraft.server.level.ServerPlayer getSender() { return null; } } }''')
stub('net/minecraftforge/network/PacketDistributor', '''public class PacketDistributor<T> {
 public static final PacketDistributor<net.minecraft.server.level.ServerPlayer> PLAYER = new PacketDistributor<>();
 public record PacketTarget(Object who) {}
 public PacketTarget with(java.util.function.Supplier<T> s) { return new PacketTarget(s.get()); }
}''')
stub(P + 'network/RadarAddonNetwork', '''public class RadarAddonNetwork {
 public record Sent(Object to, Object msg) {}
 public static final java.util.List<Sent> SENT = new java.util.ArrayList<>();
 public static final RadarAddonNetwork INSTANCE = new RadarAddonNetwork();
 public void send(net.minecraftforge.network.PacketDistributor.PacketTarget t, Object msg) { SENT.add(new Sent(t.who(), msg)); }
}''')
stub(P + 'radionet/AirSupportOps', '''public final class AirSupportOps {
 public static String summon(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos r, int t, net.minecraft.world.phys.Vec3 v) { return ""; }
 public static String strike(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos r, int c) { return ""; }
 public static String strike(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos r, int c, int hour) { return ""; }
 public static String dismiss(net.minecraft.server.level.ServerPlayer p) { return ""; } }''')
stub(P + 'network/RadioNetChannel', '''public class RadioNetChannel {
 public static final java.util.List<RadarAddonNetwork.Sent> SENT = new java.util.ArrayList<>();
 public static void sendTo(net.minecraft.server.level.ServerPlayer p, Object msg) { SENT.add(new RadarAddonNetwork.Sent(p, msg)); }
}''')
stub(P + 'network/NetworkGuards', '''public class NetworkGuards {
 public static boolean isFiniteVec(double x, double y, double z) { return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z); }
 public static boolean isFiniteVec(net.minecraft.world.phys.Vec3 v) { return v != null && isFiniteVec(v.x, v.y, v.z); }
 public static boolean requireNearBlock(net.minecraft.server.level.ServerPlayer p, net.minecraft.core.BlockPos pos, double r) {
  net.minecraft.world.phys.Vec3 c = com.yourname.radaraddon.vs2.VsShipCache.getBlockWorldPos(p.serverLevel(), pos); return p.position().distanceToSqr(c) <= r * r; }
 public static boolean isPlayerNear(net.minecraft.server.level.ServerPlayer p, net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos pos, double r) { return requireNearBlock(p, pos, r); }
}''')

# ---------------------------------------------------------------- mod seams
stub(P + 'Reg', 'public class Reg<T> implements java.util.function.Supplier<T> { final T v; public Reg(T t) { v = t; } public T get() { return v; } }')
stub(P + 'RadarAddonMod', '''public class RadarAddonMod {
 public static final Reg<net.minecraft.world.level.block.Block> TACTICAL_RADIO = new Reg<>(new net.minecraft.world.level.block.Block());
 public static final Reg<net.minecraft.world.level.block.Block> AIRBORNE_FCR_BLOCK = new Reg<>(new net.minecraft.world.level.block.Block());
 public static final Reg<net.minecraft.world.level.block.entity.BlockEntityType<?>> TACTICAL_RADIO_BE = new Reg<>(new net.minecraft.world.level.block.entity.BlockEntityType<>());
 public static final Reg<net.minecraft.world.item.Item> BACKPACK_RADIO = new Reg<>(new net.minecraft.world.item.Item());
 public static final Reg<net.minecraft.world.level.block.Block> BACKPACK_RADIO_BLOCK = new Reg<>(new net.minecraft.world.level.block.Block());
}''')
stub(P + 'bread/init/MianbaosModernwarfareModSounds', 'public class MianbaosModernwarfareModSounds { public static final com.yourname.radaraddon.Reg<net.minecraft.sounds.SoundEvent> RADIO = new com.yourname.radaraddon.Reg<>(new net.minecraft.sounds.SoundEvent()); }')
stub(P + 'IffRegistry', '''public class IffRegistry {
 public static final java.util.Map<Long, Integer> CODES = new java.util.HashMap<>();
 public static int clamp(int c) { return c < 0 ? 0 : Math.min(9999, c); }
 public static int get(net.minecraft.server.level.ServerLevel l, long ship) { return CODES.getOrDefault(ship, 0); }
 public static void setByPlayer(net.minecraft.server.level.ServerLevel l, long ship, int code, String src, net.minecraft.server.level.ServerPlayer p) { CODES.put(ship, code); }
 public static int adopt(net.minecraft.server.level.ServerLevel l, long ship, int code, String src) { Integer c = CODES.get(ship); if (c != null) return c; if (code != 0) CODES.put(ship, code); return code; }
}''')
stub(P + 'vs2/VS2ReflectionHelper', '''public class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l) { return l != null; }
 public static boolean isVS2Present() { return true; }
 public static Object getShipManagingPos(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { return l.ships.get(p); }
 public static long getShipId(Object ship) { return (Long) ship; }
 public static String getShipSlug(Object ship) { return "ship" + ship; }
 public static net.minecraft.world.phys.AABB getShipAABB(Object ship) { return null; }
}''')
stub(P + 'vs2/VsShipCache', 'public class VsShipCache { public static net.minecraft.world.phys.Vec3 getBlockWorldPos(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { return new net.minecraft.world.phys.Vec3(p.x() + 0.5, p.y() + 0.5, p.z() + 0.5); } }')
stub(P + 'radar/ScanContext', 'public class ScanContext { public static long ownShipId(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { Long s = l.ships.get(p); return s == null ? 0L : s; } }')
stub(P + 'world/ExistingBlockEntities', '''public class ExistingBlockEntities {
 public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { return l.bes.get(p); }
 public static void forEach(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p, int a, int b, int c, java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> f) {}
 public static void forEachBox(net.minecraft.server.level.ServerLevel l, int a, int b, int c, int d, int e, int g, java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> f) {}
}''')
stub(P + 'item/LaserPointerOps', '''public class LaserPointerOps {
 public static net.minecraft.world.item.ItemStack held(net.minecraft.server.level.ServerPlayer p) { return p.laser; }
 public static boolean isOn(net.minecraft.world.item.ItemStack s) { return s != null && s.on; }
 public static int iff(net.minecraft.world.item.ItemStack s) { return s == null ? 0 : s.iff; }
}''')
stub(P + 'airborne/AirborneCrewBus', 'public class AirborneCrewBus { public static com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity findFcr(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { return null; } }')
stub(P + 'block/entity/AirborneRadarBlockEntity', 'public class AirborneRadarBlockEntity { public int code; public int getIffCode() { return code; } public void setIffCode(int c, long ship, net.minecraft.server.level.ServerPlayer p) { code = c; } }')
stub(P + 'block/entity/AirborneFcrBlockEntity', '''public class AirborneFcrBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public static final java.util.Map<java.util.UUID, net.minecraft.core.BlockPos> GPS_OPERATORS = new java.util.HashMap<>();
 public String cs = ""; public int radioIff; public net.minecraft.world.phys.Vec3 gps;
 public AirborneFcrBlockEntity(net.minecraft.core.BlockPos p) { super(null, p, null); }
 public String getRadioCallsign() { return cs; } public void setRadioCallsign(String s) { cs = s; }
 public int getRadioIff() { return radioIff; } public void setRadioIff(int c) { radioIff = c; }
 public AirborneRadarBlockEntity pairedRadar(net.minecraft.server.level.ServerLevel l) { return null; }
 public void setGpsPoint(net.minecraft.world.phys.Vec3 v, long t) { gps = v; } public void forceClientSync() {}
}''')
stub(P + 'block/entity/NavalFireComputerBlockEntity', 'public class NavalFireComputerBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity { public NavalFireComputerBlockEntity(net.minecraft.core.BlockPos p) { super(null, p, null); } }')
stub(P + 'navalfc/NavalFcBoard', 'public class NavalFcBoard { public long ownShipId, cueShipId; public boolean cueIsShip; public net.minecraft.world.phys.Vec3 cuePoint; }')
stub(P + 'navalfc/NavalFcSavedData', '''public class NavalFcSavedData { static final NavalFcSavedData I = new NavalFcSavedData(); final java.util.Map<Long, NavalFcBoard> m = new java.util.HashMap<>();
 public static NavalFcSavedData get(net.minecraft.server.level.ServerLevel l) { return I; }
 public NavalFcBoard board(long id) { return m.computeIfAbsent(id, k -> new NavalFcBoard()); } public void setDirty() {} }''')
stub(P + 'navalfc/NavalFcSlewBridge', '''public class NavalFcSlewBridge {
 public static long shipIdAt(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p) { Long s = l.ships.get(p); return s == null ? 0L : s; }
 public static boolean aimOnOwnShip(net.minecraft.server.level.ServerLevel l, long id, net.minecraft.world.phys.Vec3 v) { return false; }
 public static net.minecraft.core.BlockPos consolePos(long id) { return null; } }''')
# client side
stub('net/minecraft/client/player/LocalPlayer', 'public class LocalPlayer { public java.util.UUID id = new java.util.UUID(1, 1); public java.util.UUID getUUID() { return id; } }')
stub('net/minecraft/client/multiplayer/ClientLevel', 'public class ClientLevel { public long time; public long getGameTime() { return time; } }')
stub('net/minecraft/client/Minecraft', '''public class Minecraft { static final Minecraft I = new Minecraft();
 public net.minecraft.client.player.LocalPlayer player; public net.minecraft.client.multiplayer.ClientLevel level;
 public static Minecraft getInstance() { return I; } }''')

REAL = ['radionet/RadioNetOps.java', 'radionet/RadioNetSavedData.java', 'radionet/RadioNetIndex.java',
        'radionet/RadioStationSnap.java', 'radionet/RadioStationPublish.java', 'radionet/RadioMarkSnap.java',
        'radionet/RadioCallSnap.java', 'radionet/RadioNetPhrase.java', 'radionet/RadioNetPhrases.java',
        'radionet/RadioNatoCatalog.java', 'radionet/RadioNatoType.java', 'radionet/RadioJointTask.java',
        'radionet/RadioJointMember.java', 'radionet/RadioJointReview.java', 'radionet/TacticalRadioBlockEntity.java',
        'network/RadioNetSyncPacket.java']
REAL_NEW = ['radionet/RadioNetRules.java', 'radionet/RadioNetView.java', 'radionet/MiluNoGrief.java',
            'radionet/RadioServerConfig.java', 'radionet/MiluStrikeJob.java', 'client/RadioNetClient.java',
            'radionet/RadioNetFeed.java', 'radionet/RadioNetFeedSub.java', 'network/RadioNetDeltaPacket.java',
            'network/RadioNetOpPacket.java', 'radionet/RadioWornKey.java', 'radionet/RadioWornStation.java']

PROBE = r'''
import com.yourname.radaraddon.*;
import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.network.*;
import com.yourname.radaraddon.block.entity.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import java.util.*;

public class RadioProbe {
 static int n; static final List<String> FAIL = new ArrayList<>();
 static void ck(boolean b, String m) { n++; if (!b) FAIL.add(m); }
 static ServerLevel W;
 static TacticalRadioBlockEntity radio(int x, int iff, String cs, long ship) {
  BlockPos p = new BlockPos(x, 64, 0);
  W.states.put(p, new BlockState(RadarAddonMod.TACTICAL_RADIO.get()));
  if (ship != 0) W.ships.put(p, ship);
  TacticalRadioBlockEntity be = new TacticalRadioBlockEntity(p, null);
  be.setLevel(W); W.bes.put(p, be);
  be.load(tag(iff, cs)); be.onLoad();
  return be;
 }
 static net.minecraft.nbt.CompoundTag tag(int iff, String cs) { var t = new net.minecraft.nbt.CompoundTag(); t.putInt("IffCode", iff); t.putString("Callsign", cs); return t; }
 static ServerPlayer at(String name, BlockPos p) { return new ServerPlayer(name, W, p.x() + 1.5, p.y(), p.z() + 0.5); }
 static RadioNetSavedData data() { return RadioNetSavedData.get(W); }
 static RadioCallSnap call(int id) { for (RadioCallSnap c : data().calls) if (c.id == id) return c; return null; }
 static RadioNetSyncPacket lastSyncTo(ServerPlayer p) {
  RadioNetSyncPacket last = null;
  for (var s : RadarAddonNetwork.SENT) if (s.to() == p && s.msg() instanceof RadioNetSyncPacket k) last = k;
  return last;
 }
 static RadioNetSyncPacket roundTrip(RadioNetSyncPacket k) {
  var b = new FriendlyByteBuf(); RadioNetSyncPacket.encode(k, b);
  try { var d = RadioNetSyncPacket.decode(b); ck(b.readableBytes() == 0, "decoder consumes the whole sync packet"); return d; }
  catch (RuntimeException e) { ck(false, "server sync packet decodes (" + e.getMessage() + ")"); return new RadioNetSyncPacket(null, null, null, null, null, false); }
 }
 static void fresh() { W = new ServerLevel("overworld"); RadarAddonNetwork.SENT.clear(); RadioNetChannel.SENT.clear(); RadioNetFeed.clear(); IffRegistry.CODES.clear(); RadioNetIndex.clearDimension(W.dimension()); W.now += 1000; }

 public static void main(String[] a) {
  // ---------------- R1-1 bounded sync, aligned decode
  fresh();
  TacticalRadioBlockEntity self = radio(0, 1234, "ALPHA", 0);
  for (int i = 1; i <= 70; i++) radio(1000 + i * 3, 1234, "S" + i, 0);
  RadioNetSavedData d = data();
  for (int i = 0; i < 70; i++) { var m = new RadioMarkSnap(); m.owner = new UUID(9, i); m.iff = 1234; m.code = 11 + (i % 80); m.createdTick = W.now - i; d.marks.add(m); }
  ServerPlayer alice = at("alice", self.getBlockPos());
  var mine = new RadioMarkSnap(); mine.owner = alice.getUUID(); mine.iff = 1234; mine.code = 99; mine.createdTick = W.now - 5000; d.marks.add(mine);
  for (int i = 0; i < 64; i++) { var c = new RadioCallSnap(); c.id = 500 + i; c.iff = 1234; c.toRadio = new BlockPos(1003, 64, 0); c.createdTick = W.now; d.calls.add(c); }
  RadioNetOps.sendSync(alice, self.getBlockPos());
  RadioNetSyncPacket k = lastSyncTo(alice);
  ck(k != null && k.stations.size() <= RadioNetView.MAX_PER_LIST && k.marks.size() <= RadioNetView.MAX_PER_LIST, "server sync bounded to 64 per list");
  ck(k != null && k.stations.stream().anyMatch(s -> s.pos.equals(self.getBlockPos())), "own station survives trimming");
  ck(k != null && k.marks.stream().anyMatch(m -> m.code == 99 && alice.getUUID().equals(m.owner)), "viewer's own oldest mark survives trimming");
  RadioNetSyncPacket back = roundTrip(k);
  ck(back.calls.size() == 64 && back.calls.get(63).id == 563, "calls after 70+ stations/marks decode aligned");
  // what the pre-fix server produced: every same-net station, unbounded
  var unbounded = roundTrip(new RadioNetSyncPacket(self.getBlockPos(), RadioNetIndex.get(W, self.getBlockPos()), RadioNetIndex.sameIff(W, 1234), List.of(), List.of(), false));
  ck(unbounded.stations.size() == 64, "71 same-net stations still produce a decodable packet");
  // raw over-declared packet (old/foreign encoder) still decodes aligned, keeps 64
  List<RadioStationSnap> many = RadioNetIndex.sameIff(W, 1234);
  var raw = new FriendlyByteBuf(); raw.writeBlockPos(BlockPos.ZERO); raw.writeBoolean(false); raw.writeBoolean(false);
  raw.writeVarInt(many.size()); for (var s : many) s.write(raw); raw.writeVarInt(0); raw.writeVarInt(1);
  var tail = new RadioCallSnap(); tail.id = 4242; tail.write(raw);
  RadioNetSyncPacket rd = null; String why = "";
  try { rd = RadioNetSyncPacket.decode(raw); } catch (RuntimeException e) { why = " (" + e.getMessage() + ")"; }
  ck(rd != null && rd.stations.size() == 64 && rd.calls.size() == 1 && rd.calls.get(0).id == 4242 && raw.readableBytes() == 0, "decoder skips surplus entries instead of misaligning" + why);
  boolean threw = false; var bad = new FriendlyByteBuf(); bad.writeBlockPos(BlockPos.ZERO); bad.writeBoolean(false); bad.writeBoolean(false); bad.writeVarInt(1 << 20);
  try { RadioNetSyncPacket.decode(bad); } catch (RuntimeException e) { threw = true; }
  ck(threw, "absurd declared list size rejected");

  // ---------------- R1-6 one publish implementation; syncNearNet only near-same-net players
  fresh();
  var onShip = radio(0, 2222, "BRAVO", 77L);
  RadioStationSnap snap = RadioNetIndex.get(W, onShip.getBlockPos());
  ck(snap != null && snap.iff == 2222 && "BRAVO".equals(snap.callsign) && snap.shipId == 77L && "ship77".equals(snap.shipSlug) && Math.abs(snap.wx - 0.5) < 1e-9, "BE publishes through RadioStationPublish with ship id/slug/world pos");
  var other = radio(200, 3333, "X", 0);
  ServerPlayer near = at("near", onShip.getBlockPos()), nearOther = at("nearOther", other.getBlockPos());
  ServerPlayer far = new ServerPlayer("far", W, 5000, 64, 5000);
  RadarAddonNetwork.SENT.clear();
  RadioNetOps.syncNearNet(W, 2222);
  ck(lastSyncTo(near) != null && lastSyncTo(nearOther) == null && lastSyncTo(far) == null, "syncNearNet reaches only players at a station of that net");

  // ---------------- R1-2 answer rights
  fresh();
  var A = radio(0, 1234, "A", 0); var B = radio(100, 1234, "B", 50L); var B2 = radio(110, 1234, "B2", 50L); var C = radio(300, 1234, "C", 60L);
  ServerPlayer pa = at("pa", A.getBlockPos()), pb = at("pb", B.getBlockPos()), pb2 = at("pb2", B2.getBlockPos()), pc = at("pc", C.getBlockPos());
  ck(RadioNetOps.markAt(pa, A.getBlockPos(), 400, 64, 0, RadioMarkSnap.packMeta((byte) 99, (byte) 200, RadioMarkSnap.SRC_WALKIE)).startsWith("§a"), "map mark placed");
  RadioMarkSnap placed = data().marks.get(0);
  ck(placed.affiliation == RadioMarkSnap.AFF_UNKNOWN && placed.function == RadioMarkSnap.FN_UNKNOWN, "bogus affiliation/function clamped to unknown");
  String r = RadioNetOps.call(pa, A.getBlockPos(), B.getBlockPos(), RadioCallSnap.AIR, "cas,cas,lzr,cas,bogus", "hi");
  ck(r.startsWith("§a"), "call placed: " + r);
  RadioCallSnap c1 = data().calls.get(data().calls.size() - 1);
  ck("cas,lzr".equals(c1.phrases), "phrases deduped and filtered: " + c1.phrases);
  RadioNetOps.ack(pc, C.getBlockPos(), c1.id, "wilco");
  ck(c1.status == RadioCallSnap.PENDING, "third station cannot answer a call addressed to another station by id");
  RadioNetOps.ack(pc, C.getBlockPos(), 0, "roger");
  ck(c1.status == RadioCallSnap.PENDING, "wheel ack (id 0) does not fall back to any call on the net");
  RadioNetOps.readback(pc, C.getBlockPos(), c1.id); RadioNetOps.mto(pc, C.getBlockPos(), c1.id);
  ck(c1.status == RadioCallSnap.PENDING && c1.mto.isEmpty(), "third station cannot read back or MTO");
  RadioNetOps.readback(pb2, B2.getBlockPos(), c1.id);
  ck(c1.status == RadioCallSnap.READBACK, "same-ship station may read back for the addressee");
  RadioNetOps.ack(pb, B.getBlockPos(), 0, "wilco");
  ck(c1.status == RadioCallSnap.ACKED && c1.phrases.contains("wilco"), "addressee wheel ack works");
  var ai = new RadioCallSnap(); ai.id = 900; ai.iff = 1234; ai.joint = new RadioJointTask(); ai.joint.team = 1; ai.joint.target = 2; data().calls.add(ai);
  RadioNetOps.ack(pb, B.getBlockPos(), 900, "wilco");
  ck(ai.status == RadioCallSnap.PENDING, "players cannot answer AI joint-task calls");
  // patch cannot forge laser source
  int code = placed.code;
  RadioNetOps.patch(pa, A.getBlockPos(), (code & 0xFF) | (RadioMarkSnap.packMeta(RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.FN_ARMOR, RadioMarkSnap.SRC_LASER) << 8));
  ck(placed.source == RadioMarkSnap.SRC_WALKIE && placed.function == RadioMarkSnap.FN_ARMOR, "patch changes symbol but never forges laser source");
  // crosshair mark cannot claim laser
  pa.pickResult = new HitResult(); RadioNetOps.clearMarks(pa, A.getBlockPos());
  RadioNetOps.mark(pa, A.getBlockPos(), 50, 64, 0, RadioMarkSnap.packMeta(RadioMarkSnap.AFF_HOSTILE, RadioMarkSnap.FN_INF, RadioMarkSnap.SRC_LASER));
  ck(!data().marks.isEmpty() && data().marks.get(data().marks.size() - 1).source == RadioMarkSnap.SRC_WALKIE, "crosshair mark cannot claim laser source");
  // laser mark through the checked path still works
  pa.laser = new net.minecraft.world.item.ItemStack(); pa.laser.on = true; pa.laser.iff = 1234;
  ck(RadioNetOps.markAt(pa, A.getBlockPos(), 60, 64, 0, RadioMarkSnap.packMeta(RadioMarkSnap.AFF_UNKNOWN, RadioMarkSnap.FN_LASER, RadioMarkSnap.SRC_LASER)).startsWith("§a")
     && data().marks.get(data().marks.size() - 1).source == RadioMarkSnap.SRC_LASER, "real laser designator mark keeps laser source");
  // IFF change into a net where the callsign is taken
  var D = radio(500, 5555, "B", 0); ServerPlayer pd = at("pd", D.getBlockPos());
  String sr = RadioNetOps.setIff(pd, D.getBlockPos(), 1234);
  ck(D.getIffCode() == 1234 && D.getCallsign().isEmpty() && sr.contains("代号"), "joining a net with a duplicate callsign clears it");

  // ---------------- R1-3 eviction and cooldown
  fresh();
  var E = radio(0, 4444, "E", 0); var F = radio(100, 4444, "F", 0);
  ServerPlayer pe = at("pe", E.getBlockPos());
  RadioNetOps.markAt(pe, E.getBlockPos(), 300, 64, 0, 0);
  for (int i = 0; i < RadioNetSavedData.MAX_CALLS; i++) { var j = new RadioCallSnap(); j.id = 100 + i; j.iff = 4444; j.createdTick = W.now; j.joint = new RadioJointTask(); j.joint.team = 1; j.joint.target = 5; data().calls.add(j); }
  r = RadioNetOps.call(pe, E.getBlockPos(), F.getBlockPos(), 0, "", "");
  ck(data().calls.size() == 64 && data().calls.stream().allMatch(c -> c.joint != null), "full inbox of live AI tasks: player call rejected, no task evicted (" + r + ")");
  data().calls.get(3).joint.phase = "END"; W.now += 40;
  r = RadioNetOps.call(pe, E.getBlockPos(), F.getBlockPos(), 0, "", "");
  ck(r.startsWith("§a") && call(103) == null && data().calls.size() == 64, "terminal AI task evicted before live ones");
  W.now += 40;
  r = RadioNetOps.call(pe, E.getBlockPos(), F.getBlockPos(), 0, "", "");
  ck(r.startsWith("§a") && data().calls.stream().filter(c -> c.joint == null).count() == 1, "older player call evicted before live AI tasks");
  String spam = RadioNetOps.call(pe, E.getBlockPos(), F.getBlockPos(), 0, "", "");
  ck(spam.contains("太快"), "same-tick second call throttled");
  W.now += RadioNetRules.CALL_COOLDOWN_TICKS;
  ck(RadioNetOps.call(pe, E.getBlockPos(), F.getBlockPos(), 0, "", "").startsWith("§a"), "call allowed after cooldown");

  // ---------------- save format unchanged
  var saved = data().save(new net.minecraft.nbt.CompoundTag());
  var loaded = RadioNetSavedData.load(saved);
  ck(loaded.calls.size() == data().calls.size() && loaded.marks.size() == data().marks.size() && loaded.nextCallId == data().nextCallId, "radio_net save/load round-trip unchanged");

  // ---------------- D6 open calls per player
  fresh();
  var G = radio(0, 6666, "G", 0); var H = radio(100, 6666, "H", 0);
  ServerPlayer pg = at("pg", G.getBlockPos());
  RadioNetOps.markAt(pg, G.getBlockPos(), 300, 64, 0, 0);
  for (int i = 0; i < RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER; i++) { W.now += RadioNetRules.CALL_COOLDOWN_TICKS; RadioNetOps.call(pg, G.getBlockPos(), H.getBlockPos(), 0, "", ""); }
  ck(RadioNetRules.openCalls(data().calls, pg.getUUID(), 6666) == RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER, "eight open calls accepted");
  W.now += RadioNetRules.CALL_COOLDOWN_TICKS;
  String ninth = RadioNetOps.call(pg, G.getBlockPos(), H.getBlockPos(), 0, "", "");
  ck(ninth.contains("未被收到") && data().calls.size() == RadioNetRules.MAX_OPEN_CALLS_PER_PLAYER, "ninth open call rejected");
  ServerPlayer ph = at("ph", H.getBlockPos()); RadioNetOps.ack(ph, H.getBlockPos(), 0, "roger");
  W.now += RadioNetRules.CALL_COOLDOWN_TICKS;
  ck(RadioNetOps.call(pg, G.getBlockPos(), H.getBlockPos(), 0, "", "").startsWith("§a"), "an acked call frees a slot");

  // ---------------- D2 Milu no-grief = own rounds only; D3 config default
  fresh();
  var round = new net.minecraft.world.entity.Entity(10, 64, 10); round.getPersistentData().putBoolean(MiluNoGrief.NBT_NOGRIEF, true);
  var enemy = new net.minecraft.world.entity.Entity(12, 64, 10);
  ck(MiluNoGrief.tagged(round) && !MiluNoGrief.tagged(enemy) && !MiluNoGrief.tagged(null), "only tagged Milu rounds are exempt");
  ck(!MiluNoGrief.taggedNear(W, new Vec3(12, 64, 10)), "no tagged round around: sourceless effect breaks blocks (no global window)");
  W.entities.add(round);
  ck(MiluNoGrief.taggedNear(W, new Vec3(15, 64, 10)), "sourceless effect at a live Milu no-grief round is attributed to it");
  ck(!MiluNoGrief.taggedNear(W, new Vec3(30, 64, 10)), "beyond 8 blocks nothing is protected");
  round.alive = false;
  ck(!MiluNoGrief.taggedNear(W, new Vec3(15, 64, 10)), "dead round protects nothing");
  ck(RadioServerConfig.miluAllowGrief(), "grief allowed by default (config not loaded)");

  // ---------------- R1-5 client cache lifecycle
  var mc = net.minecraft.client.Minecraft.getInstance(); mc.level = new net.minecraft.client.multiplayer.ClientLevel(); mc.player = new net.minecraft.client.player.LocalPlayer();
  var old = new RadioMarkSnap(); old.createdTick = 0; var cur = new RadioMarkSnap(); cur.createdTick = 20000; var lead = new RadioMarkSnap(); lead.createdTick = 20050;
  com.yourname.radaraddon.client.RadioNetClient.apply(new BlockPos(5, 5, 5), new RadioStationSnap(), List.of(new RadioStationSnap()), List.of(old, cur, lead), List.of(new RadioCallSnap()));
  mc.level.time = 20010;
  var live = com.yourname.radaraddon.client.RadioNetClient.liveMarks();
  ck(live.size() == 2 && !live.contains(old), "map drops marks past server TTL but keeps slightly-ahead ones");
  com.yourname.radaraddon.client.RadioNetClient.clear();
  ck(com.yourname.radaraddon.client.RadioNetClient.radio.equals(BlockPos.ZERO) && com.yourname.radaraddon.client.RadioNetClient.marks.isEmpty()
     && com.yourname.radaraddon.client.RadioNetClient.stations.isEmpty() && com.yourname.radaraddon.client.RadioNetClient.self == null, "logout clears the client radio cache");

  // ---------------- D8 live station check used by AI comms (real RadioStationPublish)
  fresh();
  var tr = radio(0, 7777, "T", 90L);
  ck(RadioStationPublish.isLiveStation(W, tr.getBlockPos(), 7777), "tactical radio of the net is a live station");
  ck(!RadioStationPublish.isLiveStation(W, tr.getBlockPos(), 1234), "tactical radio of another net is not");
  var fp = new BlockPos(40, 64, 0); var fcr = new AirborneFcrBlockEntity(fp); fcr.setLevel(W); fcr.setRadioIff(7777); W.bes.put(fp, fcr);
  ck(RadioStationPublish.isLiveStation(W, fp, 7777), "airborne FCR of the net is a live station (D8)");
  fcr.setRadioIff(1111);
  ck(!RadioStationPublish.isLiveStation(W, fp, 7777), "FCR of another net is not");
  tr.setRemoved();
  ck(!RadioStationPublish.isLiveStation(W, tr.getBlockPos(), 7777) && !RadioStationPublish.isLiveStation(W, new BlockPos(999, 1, 1), 7777), "removed or missing block entity is not a station");

  // ---------------- R2 / D5 incremental net picture for players who used a radio of the net
  fresh();
  var R = radio(0, 8888, "R", 0); var Q = radio(50, 9999, "Q", 0);
  ServerPlayer pf = at("pf", R.getBlockPos()), pw = at("pw", R.getBlockPos()), pq = at("pq", Q.getBlockPos());
  RadioNetOps.sendSync(pf, R.getBlockPos()); RadioNetOps.sendSync(pq, Q.getBlockPos());
  ck(RadioNetFeed.subscribedTo(pf.getUUID(), 8888) && RadioNetFeed.subscribedTo(pq.getUUID(), 9999), "full sync subscribes the player to that net");
  ck(RadioNetFeed.flush(pf) == null, "nothing changed since the full sync: no delta");
  pf.pos = new Vec3(5000, 64, 5000);   // walks away from every radio
  RadioNetOps.markAt(pw, R.getBlockPos(), 300, 64, 0, 0);
  RadioMarkSnap wm = data().marks.get(data().marks.size() - 1);
  var d1 = RadioNetFeed.flush(pf);
  ck(d1 != null && !d1.reset && d1.markUps.size() == 1 && d1.markUps.get(0).code == wm.code && d1.stationUps.isEmpty(), "away from the radio, a new net mark arrives as a one-mark delta");
  ck(RadioNetChannel.SENT.size() == 1 && RadioNetChannel.SENT.get(0).msg() == d1, "delta goes out on radaraddon:radionet");
  ck(RadioNetFeed.flush(pf) == null, "unchanged picture sends nothing");
  ck(RadioNetFeed.flush(pq) == null, "other net's subscriber sees nothing of this net");
  RadioNetOps.unmark(pw, R.getBlockPos(), wm.code);
  var d2 = RadioNetFeed.flush(pf);
  ck(d2 != null && d2.markGone.contains(wm.code) && d2.markUps.isEmpty(), "deleted mark arrives as a removal");
  var R2 = radio(80, 8888, "R2", 0);
  var d3 = RadioNetFeed.flush(pf);
  ck(d3 != null && d3.stationUps.size() == 1 && d3.stationUps.get(0).pos.equals(R2.getBlockPos()), "new station of the net arrives");
  // wire round trip and client apply
  try {
  RadioNetOps.markAt(pw, R.getBlockPos(), 310, 64, 0, 0);
  var d4 = RadioNetFeed.flush(pf);
  var buf = new FriendlyByteBuf(); RadioNetDeltaPacket.encode(d4, buf); var back4 = RadioNetDeltaPacket.decode(buf);
  ck(buf.readableBytes() == 0 && back4.iff == 8888 && back4.markUps.size() == 1, "delta round-trips on the wire");
  com.yourname.radaraddon.client.RadioNetClient.apply(R.getBlockPos(), RadioNetIndex.get(W, R.getBlockPos()), List.of(RadioNetIndex.get(W, R.getBlockPos())), List.of(), List.of());
  net.minecraft.client.Minecraft.getInstance().level.time = W.now;
  com.yourname.radaraddon.client.RadioNetClient.applyDelta(back4);
  ck(com.yourname.radaraddon.client.RadioNetClient.marks.size() == 1 && com.yourname.radaraddon.client.RadioNetClient.marks.get(0).code == back4.markUps.get(0).code, "client applies the delta to its map cache");
  com.yourname.radaraddon.client.RadioNetClient.applyDelta(new RadioNetDeltaPacket(9999, true, List.of(), List.of(), List.of(), List.of()));
  ck(com.yourname.radaraddon.client.RadioNetClient.marks.size() == 1, "delta of another net is ignored");
  com.yourname.radaraddon.client.RadioNetClient.applyDelta(new RadioNetDeltaPacket(8888, false, List.of(), List.of(), List.of(), List.of(back4.markUps.get(0).code)));
  ck(com.yourname.radaraddon.client.RadioNetClient.marks.isEmpty(), "client removal by mark code");
  } catch (RuntimeException e) { ck(false, "R2 wire/client section: " + e); }
  // expiry and logout
  W.now += RadioNetFeed.SUBSCRIBE_TICKS + 1;
  RadioNetOps.markAt(pw, R.getBlockPos(), 320, 64, 0, 0);
  ck(RadioNetFeed.flush(pf) == null && !RadioNetFeed.subscribedTo(pf.getUUID(), 8888), "subscription lapses five minutes after last radio use");
  RadioNetFeed.forget(pq.getUUID());
  ck(!RadioNetFeed.subscribedTo(pq.getUUID(), 9999), "logout forgets the subscription");

  // @@D7-BEGIN
  // ---------------- D7 call chosen marks, addressee completes, caller cancels
  fresh();
  var K1 = radio(0, 4321, "K1", 0); var K2 = radio(100, 4321, "K2", 0); var K3 = radio(200, 4321, "K3", 0);
  ServerPlayer pk1 = at("pk1", K1.getBlockPos()), pk2 = at("pk2", K2.getBlockPos()), pk3 = at("pk3", K3.getBlockPos());
  RadioNetOps.markAt(pk3, K3.getBlockPos(), 500, 64, 0, 0);
  int teamMark = data().marks.get(0).code;
  String cm = RadioNetOps.callMarks(pk1, K1.getBlockPos(), K2.getBlockPos(), RadioCallSnap.FIRE, new int[]{teamMark, teamMark, 77}, "", "");
  RadioCallSnap sel = data().calls.isEmpty() ? null : data().calls.get(data().calls.size() - 1);
  ck(cm.startsWith("§a") && sel != null && sel.markCodes.equals(String.format("%02d", teamMark)) && pk1.getUUID().equals(sel.from), "call carries the chosen (teammate's) mark only, deduped, unknown dropped: " + cm);
  ck(RadioNetOps.callMarks(pk1, K1.getBlockPos(), K2.getBlockPos(), 0, new int[]{55}, "", "").contains("不存在"), "call with no existing chosen mark rejected");
  W.now += RadioNetRules.CALL_COOLDOWN_TICKS;
  ck(RadioNetOps.complete(pk3, K3.getBlockPos(), sel.id).contains("不是发给本台") && !sel.closed(), "third station cannot mark a call done");
  ck(RadioNetOps.cancel(pk2, K2.getBlockPos(), sel.id).contains("只能撤销自己") && !sel.closed(), "only the caller can cancel");
  ck(RadioNetOps.complete(pk2, K2.getBlockPos(), sel.id).startsWith("§a") && sel.status == RadioCallSnap.DONE && "已完成".equals(sel.statusLabel()), "addressee marks the call done");
  ck(RadioNetOps.ack(pk2, K2.getBlockPos(), sel.id, "wilco").contains("已完成") && sel.status == RadioCallSnap.DONE, "a done call cannot be answered again");
  ck(RadioNetOps.cancel(pk1, K1.getBlockPos(), sel.id).contains("已完成"), "a done call cannot be cancelled");
  W.now += RadioNetRules.CALL_COOLDOWN_TICKS;
  RadioNetOps.callMarks(pk1, K1.getBlockPos(), K2.getBlockPos(), RadioCallSnap.SPOT, new int[]{teamMark}, "", "");
  RadioCallSnap sel2 = data().calls.get(data().calls.size() - 1);
  ck(RadioNetOps.cancel(pk1, K1.getBlockPos(), sel2.id).startsWith("§a") && sel2.status == RadioCallSnap.CANCELLED, "caller cancels own call");
  ck(RadioNetRules.openCalls(data().calls, pk1.getUUID(), 4321) == 0, "done/cancelled calls free open-call slots");
  RadioNetOps.ack(pk2, K2.getBlockPos(), 0, "roger");
  ck(sel2.status == RadioCallSnap.CANCELLED, "wheel ack skips closed calls");
  var evict = new ArrayList<RadioCallSnap>(); var openC = new RadioCallSnap(); var shut = new RadioCallSnap(); shut.status = RadioCallSnap.CANCELLED; evict.add(openC); evict.add(shut);
  ck(RadioNetRules.evictIndex(evict) == 1, "closed calls evicted before open ones");
  var ob = new FriendlyByteBuf(); RadioNetOpPacket.encode(RadioNetOpPacket.callMarks(K1.getBlockPos(), K2.getBlockPos(), 1, new int[]{11, 12, 13, 14, 15}), ob);
  var op = RadioNetOpPacket.decode(ob);
  ck(op.op == RadioNetOpPacket.OP_CALL_MARKS && op.target.equals(K2.getBlockPos()) && op.marks.length == RadioNetRules.MAX_CALL_MARKS && ob.readableBytes() == 0, "op packet round-trips, marks capped at 3");
  var sb = new FriendlyByteBuf(); RadioNetOpPacket.encode(RadioNetOpPacket.summon(K1.getBlockPos(), 2, 10.5, 70, -3.25), sb);
  var sop = RadioNetOpPacket.decode(sb);
  ck(sop.op == RadioNetOpPacket.OP_SUMMON && sop.mission == 2 && sop.x == 10.5 && sop.y == 70 && sop.z == -3.25 && sb.readableBytes() == 0, "R6 summon op carries type and point (protocol 3)");
  var kb = new FriendlyByteBuf(); RadioNetOpPacket.encode(RadioNetOpPacket.supportStrike(K1.getBlockPos(), 37, 7), kb);
  var kop = RadioNetOpPacket.decode(kb);
  ck(kop.op == RadioNetOpPacket.OP_SUPPORT_STRIKE && kop.callId == 37 && kop.mission == 7 && kb.readableBytes() == 0, "RW-3 support strike carries the mark and the attack-from hour (protocol 4)");
  var kb0 = new FriendlyByteBuf(); RadioNetOpPacket.encode(RadioNetOpPacket.supportStrike(K1.getBlockPos(), 37), kb0);
  ck(RadioNetOpPacket.decode(kb0).mission == 0, "a strike without a direction sends hour 0 (any)");
  // @@D7-END

  if (!FAIL.isEmpty()) { System.out.println("FAIL " + FAIL.size() + "/" + n); for (String f : FAIL) System.out.println("  - " + f); System.exit(1); }
  System.out.println("PASS radio_r1 " + n + " assertions");
 }
}
'''


def sources(overrides=None, legacy_ops=False):
    """legacy_ops: pre-fix RadioNetOps has no D7 entry points, so drop the D7 section and its packet."""
    files = dict(S)
    for rel in REAL + REAL_NEW:
        if legacy_ops and rel == 'network/RadioNetOpPacket.java':
            continue
        files[P + rel] = (SRC / rel).read_text(encoding='utf-8')
    for k, v in (overrides or {}).items():
        files[P + k] = v
    probe = PROBE
    if legacy_ops:
        probe = re.sub(r'  // @@D7-BEGIN.*?  // @@D7-END\n', '', probe, flags=re.S)
    files['RadioProbe.java'] = probe
    return files


def run(files):
    javac, java = jdk()
    with tempfile.TemporaryDirectory(prefix='radio-r1-') as d:
        paths = []
        for name, src in files.items():
            p = Path(d) / name
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(src, encoding='utf-8')
            paths.append(str(p))
        c = subprocess.run([javac, '-encoding', 'UTF-8', '-nowarn', '-d', d, *paths], capture_output=True, text=True)
        if c.returncode:
            return 2, c.stderr
        r = subprocess.run([java, '-ea', '-cp', d, 'RadioProbe'], capture_output=True, text=True)
        return r.returncode, r.stdout + '\n'.join(l for l in r.stderr.splitlines() if not l.startswith('Picked up'))


def mutate(rel, old, new):
    s = (SRC / rel).read_text(encoding='utf-8')
    assert old in s, (rel, old)
    return {rel: s.replace(old, new)}


def baseline(rel):
    return subprocess.check_output(['git', 'show', BASELINE + ':src/main/java/' + P + rel], cwd=ROOT).decode('utf-8')


def expect_fail(label, overrides, needle):
    code, out = run(sources(overrides))
    assert code == 1 and needle in out, (label, code, out[-3000:])
    print('EXPECTED FAILURE [' + label + ']: ' + needle)


if __name__ == '__main__':
    code, out = run(sources())
    print('\n'.join(l for l in out.splitlines() if not l.startswith('Picked up JAVA_TOOL_OPTIONS')))
    assert code == 0, out
    if '--quick' in sys.argv:
        sys.exit(0)
    # mutants on the new code
    expect_fail('canAnswer only checks net', mutate('radionet/RadioNetRules.java', 'if (call.joint != null) return false;\n        BlockPos to = call.toRadio;',
                'if (true) return true;\n        BlockPos to = call.toRadio;'), 'third station cannot answer')
    expect_fail('evict oldest regardless', mutate('radionet/RadioNetRules.java', 'if (c == null || c.joint == null) return i;', 'return i;'), 'no task evicted')
    expect_fail('decode stops at 64', mutate('network/RadioNetSyncPacket.java', 'for (int i = 0; i < ns; i++) {', 'for (int i = 0; i < ns && i < MAX_LIST; i++) {'), 'decoder skips surplus')
    expect_fail('patch keeps requested source', mutate('radionet/RadioNetRules.java', 'public static byte patchedSource(byte current, byte requested) {\n        return current;', 'public static byte patchedSource(byte current, byte requested) {\n        return requested != 0 ? requested : current;'), 'never forges laser')
    # pre-fix production code (baseline) fails the same checks
    expect_fail('baseline sync packet', {'network/RadioNetSyncPacket.java': baseline('network/RadioNetSyncPacket.java')}, 'decoder skips surplus')
    base_ops = baseline('radionet/RadioNetOps.java')
    code, out = run(sources({'radionet/RadioNetOps.java': base_ops}, legacy_ops=True))
    assert code == 1 and 'third station cannot answer' in out and 'no task evicted' in out and 'never forges laser' in out, out[-3000:]
    print('EXPECTED FAILURE [baseline RadioNetOps]: answer rights / eviction / laser forge')
    expect_fail('isLiveStation ignores FCR', mutate('radionet/RadioStationPublish.java', 'if (be instanceof AirborneFcrBlockEntity fcr) return !fcr.isRemoved() && iffOfFcr(sl, fcr) == iff;', ''), 'airborne FCR of the net is a live station')
    expect_fail('feed resends unchanged', mutate('radionet/RadioNetFeed.java', 'if (old == null || old != h) mUps.add(m);', 'mUps.add(m);'), 'unchanged picture sends nothing')
    expect_fail('feed never lapses', mutate('radionet/RadioNetFeed.java', '|| now - sub.lastUse > SUBSCRIBE_TICKS', ''), 'subscription lapses')
    expect_fail('complete without addressee check', mutate('radionet/RadioNetOps.java', '''        RadioCallSnap hit = callId > 0 ? findCall(sl, data, self, callId, true) : null;
        if (hit == null) return "§e没有这条呼叫";
        if (!answerable(sl, self, hit)) return "§c这条呼叫不是发给本台的";''', '''        RadioCallSnap hit = callId > 0 ? findCall(sl, data, self, callId, true) : null;
        if (hit == null) return "§e没有这条呼叫";'''), 'third station cannot mark a call done')
    expect_fail('MiluNoGrief ignores tag', mutate('radionet/MiluNoGrief.java', 'return e != null && e.getPersistentData().getBoolean(NBT_NOGRIEF);', 'return false;'), 'only tagged Milu rounds are exempt')
    expect_fail('open-call cap off', mutate('radionet/RadioNetRules.java', 'public static final int MAX_OPEN_CALLS_PER_PLAYER = 8;', 'public static final int MAX_OPEN_CALLS_PER_PLAYER = 999;'), 'ninth open call rejected')
    # Wiring contracts for classes not compiled here (MiluStrikeOps, BreadSpreadFields, RadarAddonMod): source checks, not behaviour.
    milu = (SRC / 'radionet/MiluStrikeOps.java').read_text(encoding='utf-8')
    assert 'Zones' not in milu and 'ZONES' not in milu, 'global no-grief window still referenced'
    assert milu.count('public static boolean mayBreakAt(') == 2 and milu.count('        return true;\n    }') >= 2, 'mayBreakAt must no longer protect coordinates'
    assert 'return !MiluNoGrief.tagged(e);' in milu and 'MiluNoGrief.taggedNear(sl, at)' in milu
    assert 'boolean grief = p.grief && RadioServerConfig.miluAllowGrief();' in milu and 'volleys, grief, player.position()' in milu
    spread = (ROOT / 'src/main/java' / P / 'munitions/BreadSpreadFields.java').read_text(encoding='utf-8')
    assert spread.count('MiluNoGrief.taggedNear(') == 2 and 'if (paintingNoGrief ||' in spread and 'if (!noGrief && st.isAir()' in spread
    mod = (SRC / 'RadarAddonMod.java').read_text(encoding='utf-8')
    assert 'ModConfig.Type.SERVER,\n         com.yourname.radaraddon.radionet.RadioServerConfig.SPEC' in mod
    assert 'com.yourname.radaraddon.network.RadioNetChannel.register();' in mod, 'radaraddon:radionet channel not registered'
    chan = (ROOT / 'src/main/java' / P / 'network/RadioNetChannel.java').read_text(encoding='utf-8')
    assert 'PROTOCOL = "4"' in chan and 'RadioNetOpPacket.class' in chan, 'radionet protocol must be 4 (D7 ops + R6 support ops + RW-3 strike hour)'
    assert 'RadioNetFeed.subscribed(player, sl, radio, iff, stations, marks);' in (SRC / 'radionet/RadioNetOps.java').read_text(encoding='utf-8')
    print('CONTRACT OK: Milu window removed, grief gated by server config, spread fields attributed, config registered')
    print('ALL radio_r1 checks done')
