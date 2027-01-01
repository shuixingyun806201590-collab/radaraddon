#!/usr/bin/env python3
"""CALL-1 call radio (ex company radio): solo contracts, personal pay/penalty, old company save split, renamed texts.

Compiles the REAL CompanyOps, CompanySavedData, CompanyProfile, CompanyContract/Offer/Snapshot, StrikeOps,
StrikePhotoService, StrikeHooks, StrikeRules and the strike core against Minecraft/Forge/TAOV stand-ins, then runs:
  - SoloRegression  (a player with no company opens the daily board and accepts an order) -
    this is the regression that fails on the code before CALL-1 ("先成立或加入公司");
  - CallRadioChecks (everything, incl. the save split and the renamed strings).
Usage: python tools/ai/test_call_radio_solo.py [--root <other checkout>] [--only-regression]
Does not claim: Forge compile, the client screen, TAOV runtime, in-game behaviour.
"""
import pathlib
import shutil
import subprocess
import sys
import tempfile

from test_strike1_bomb_contract import S as STRIKE_STUBS

REPO = pathlib.Path(__file__).resolve().parents[2]

S = {k: v for k, v in STRIKE_STUBS.items() if k in (
    'net/minecraft/nbt/Tag.java', 'net/minecraft/nbt/ListTag.java', 'net/minecraft/nbt/CompoundTag.java',
    'net/minecraft/network/FriendlyByteBuf.java', 'net/minecraft/network/chat/Component.java',
    'net/minecraft/world/level/chunk/LevelChunk.java', 'com/yourname/radaraddon/world/LoadedBlocks.java',
    'com/yourname/radaraddon/gps/GpsObservedSampler.java')}
S['net/minecraft/core/BlockPos.java'] = '''package net.minecraft.core; public class BlockPos { public static final BlockPos ZERO=new BlockPos(0,0,0); final int x,y,z;
 public BlockPos(int x,int y,int z){this.x=x;this.y=y;this.z=z;} public int getX(){return x;} public int getY(){return y;} public int getZ(){return z;}
 public static BlockPos of(long k){return new BlockPos((int)(k>>38),(int)(k<<52>>52),(int)(k<<26>>38));}
 public long asLong(){return ((long)(x&0x3FFFFFF)<<38)|((long)(z&0x3FFFFFF)<<12)|(y&0xFFF);}
 public int distManhattan(BlockPos o){return Math.abs(x-o.x)+Math.abs(y-o.y)+Math.abs(z-o.z);}
 public BlockPos immutable(){return this;} public boolean equals(Object o){return o instanceof BlockPos p&&p.x==x&&p.y==y&&p.z==z;} public int hashCode(){return x*961+y*31+z;} }'''
S['net/minecraft/resources/ResourceKey.java'] = 'package net.minecraft.resources; public final class ResourceKey<T> { public final String id; public ResourceKey(String id){this.id=id;} }'
S['net/minecraft/world/level/Level.java'] = '''package net.minecraft.world.level; import net.minecraft.resources.ResourceKey;
public class Level { public static final ResourceKey<Level> OVERWORLD=new ResourceKey<>("minecraft:overworld"); public static final ResourceKey<Level> NETHER=new ResourceKey<>("minecraft:the_nether");
 public ResourceKey<Level> dim=OVERWORLD; public ResourceKey<Level> dimension(){return dim;}
 public Object getChunk(int x,int z){throw new IllegalStateException("sync chunk load");} }'''
S['net/minecraft/world/phys/Vec3.java'] = 'package net.minecraft.world.phys; public class Vec3 { public final double x,y,z; public Vec3(double x,double y,double z){this.x=x;this.y=y;this.z=z;} }'
S['net/minecraft/world/level/saveddata/SavedData.java'] = '''package net.minecraft.world.level.saveddata; public abstract class SavedData { private boolean dirty;
 public void setDirty(){dirty=true;} public void setDirty(boolean b){dirty=b;} public boolean isDirty(){return dirty;}
 public abstract net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag t); }'''
S['net/minecraft/world/level/storage/DimensionDataStorage.java'] = '''package net.minecraft.world.level.storage; import java.util.*; import java.util.function.*; import net.minecraft.nbt.CompoundTag;
public class DimensionDataStorage { public final Map<String,Object> data=new HashMap<>();
 @SuppressWarnings("unchecked") public <T> T computeIfAbsent(Function<CompoundTag,T> load,Supplier<T> make,String name){return (T)data.computeIfAbsent(name,k->make.get());} }'''
S['net/minecraft/server/level/ServerLevel.java'] = '''package net.minecraft.server.level; public class ServerLevel extends net.minecraft.world.level.Level {
 public final net.minecraft.server.MinecraftServer server; public long time; public final net.minecraft.world.level.storage.DimensionDataStorage storage=new net.minecraft.world.level.storage.DimensionDataStorage();
 public ServerLevel(net.minecraft.server.MinecraftServer s){server=s;}
 public java.util.List<ServerPlayer> players(){return new java.util.ArrayList<>(server.list.players.values());} public long getGameTime(){return time;} public net.minecraft.server.MinecraftServer getServer(){return server;} public int getSeaLevel(){return 63;}
 public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage(){return storage;} }'''
S['net/minecraft/server/MinecraftServer.java'] = '''package net.minecraft.server; public class MinecraftServer { public net.minecraft.server.level.ServerLevel overworld=new net.minecraft.server.level.ServerLevel(this);
 public final net.minecraft.server.players.PlayerList list=new net.minecraft.server.players.PlayerList(); public int tick;
 public net.minecraft.server.level.ServerLevel overworld(){return overworld;} public net.minecraft.server.players.PlayerList getPlayerList(){return list;} public int getTickCount(){return tick;} }'''
S['net/minecraft/server/players/PlayerList.java'] = '''package net.minecraft.server.players; import java.util.*; import net.minecraft.server.level.ServerPlayer;
public class PlayerList { public final Map<UUID,ServerPlayer> players=new LinkedHashMap<>(); public ServerPlayer getPlayer(UUID u){return players.get(u);}
 public ServerPlayer getPlayerByName(String n){for(ServerPlayer p:players.values())if(p.name.equals(n))return p;return null;} }'''
S['com/mojang/authlib/GameProfile.java'] = 'package com.mojang.authlib; public record GameProfile(java.util.UUID id,String getName){}'
S['net/minecraft/server/level/ServerPlayer.java'] = '''package net.minecraft.server.level; import java.util.*;
public class ServerPlayer { public final net.minecraft.server.MinecraftServer server; public final UUID id=UUID.randomUUID(); public final String name;
 public final net.minecraft.world.entity.player.Inventory inv=new net.minecraft.world.entity.player.Inventory(); public final List<String> said=new ArrayList<>(); public final List<net.minecraft.world.item.ItemStack> dropped=new ArrayList<>();
 public ServerPlayer(net.minecraft.server.MinecraftServer s,String name){server=s;this.name=name;s.list.players.put(id,this);}
 public boolean isAlive(){return true;} public boolean isSpectator(){return false;} public UUID getUUID(){return id;} public ServerLevel serverLevel(){return server.overworld();} public ServerLevel level(){return server.overworld();}
 public com.mojang.authlib.GameProfile getGameProfile(){return new com.mojang.authlib.GameProfile(id,name);}
 public net.minecraft.world.entity.player.Inventory getInventory(){return inv;}
 public void displayClientMessage(net.minecraft.network.chat.Component c,boolean b){said.add(c.getString());}
 public double x,y=70,z; public double getY(){return y;} public double distanceToSqr(double a,double b,double c){double dx=x-a,dy=y-b,dz=z-c;return dx*dx+dy*dy+dz*dz;}
 public void drop(net.minecraft.world.item.ItemStack s,boolean b){dropped.add(s);} }'''
S['net/minecraft/world/item/Item.java'] = 'package net.minecraft.world.item; public class Item { public final String id; public Item(String id){this.id=id;} }'
S['net/minecraft/world/item/ItemStack.java'] = '''package net.minecraft.world.item; import net.minecraft.nbt.CompoundTag;
public class ItemStack { public static final ItemStack EMPTY=new ItemStack(null); final Item item; int count; CompoundTag tag;
 public ItemStack(Item i){this(i,1);} public ItemStack(Item i,int n){item=i;count=i==null?0:n;}
 public Item getItem(){return item;} public boolean isEmpty(){return item==null||count<=0;} public int getCount(){return count;} public void shrink(int n){count-=n;}
 public boolean hasTag(){return tag!=null;} public boolean is(Item i){return item==i;} public CompoundTag getTag(){return tag;} public CompoundTag getOrCreateTag(){if(tag==null)tag=new CompoundTag();return tag;} }'''
S['net/minecraft/world/entity/player/Inventory.java'] = '''package net.minecraft.world.entity.player; import java.util.*; import net.minecraft.world.item.*;
public class Inventory { public final List<ItemStack> items=new ArrayList<>();
 public boolean add(ItemStack s){items.add(s);return true;} public int getContainerSize(){return items.size();} public ItemStack getItem(int i){return items.get(i);}
 public int countItem(Item it){int n=0;for(ItemStack s:items)if(s.getItem()==it)n+=s.getCount();return n;} }'''
S['com/yourname/radaraddon/RadarAddonMod.java'] = '''package com.yourname.radaraddon; public class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final net.minecraft.world.item.Item PHOTO=new net.minecraft.world.item.Item("radaraddon:recon_photo");
 public static final Reg RECON_PHOTO=new Reg(); public static class Reg { public net.minecraft.world.item.Item get(){return PHOTO;} }
 public static final Log LOGGER=new Log(); public static class Log { public final java.util.List<String> lines=new java.util.ArrayList<>();
  public void info(String s,Object...a){lines.add("I "+s);} public void warn(String s,Object...a){lines.add("W "+s);} public void error(String s,Object...a){lines.add("E "+s);} } }'''
S['com/yourname/radaraddon/shipyard/ChequeCurrency.java'] = '''package com.yourname.radaraddon.shipyard; import java.util.*; import net.minecraft.server.level.ServerPlayer;
public final class ChequeCurrency { public static final Map<UUID,Integer> BAL=new HashMap<>(); public static final List<String> LOG=new ArrayList<>();
 public static int balanceInInventory(net.minecraft.world.entity.player.Inventory inv){for(var e:OWN.entrySet())if(e.getValue()==inv)return BAL.getOrDefault(e.getKey(),0);return 0;}
 public static final Map<UUID,net.minecraft.world.entity.player.Inventory> OWN=new HashMap<>();
 public static void track(ServerPlayer p){OWN.put(p.getUUID(),p.getInventory());}
 public static void giveChequePoints(ServerPlayer p,int n){BAL.merge(p.getUUID(),n,Integer::sum);LOG.add("give "+p.name+" "+n);}
 public static boolean tryTake(ServerPlayer p,int n){int b=BAL.getOrDefault(p.getUUID(),0);if(b<n)return false;BAL.put(p.getUUID(),b-n);LOG.add("take "+p.name+" "+n);return true;}
 public static long payable(PlayerYardProfile a,ServerPlayer p){return Math.max(0,a.pendingBalance)+BAL.getOrDefault(p.getUUID(),0);}
 public static boolean pay(PlayerYardProfile a,ServerPlayer p,int n){if(n<=0)return true;if(payable(a,p)<n)return false;long fb=Math.min(Math.max(0,a.pendingBalance),n);int rest=(int)(n-fb);if(rest>0&&!tryTake(p,rest))return false;a.pendingBalance-=fb;if(fb>0)LOG.add("balance "+p.name+" "+fb);return true;} }'''
S['com/yourname/radaraddon/shipyard/PlayerYardProfile.java'] = 'package com.yourname.radaraddon.shipyard; public class PlayerYardProfile { public long pendingBalance; }'
S['com/yourname/radaraddon/shipyard/ShipYardSavedData.java'] = '''package com.yourname.radaraddon.shipyard; import java.util.*;
public class ShipYardSavedData { static final ShipYardSavedData ONE=new ShipYardSavedData(); public final Map<UUID,PlayerYardProfile> profiles=new HashMap<>(); public int dirty;
 public static ShipYardSavedData get(net.minecraft.server.MinecraftServer s){return ONE;} public PlayerYardProfile profile(UUID id){return profiles.computeIfAbsent(id,k->new PlayerYardProfile());}
 public void setDirty(){dirty++;} }'''
S['com/yourname/radaraddon/network/CompanyHallActionPacket.java'] = '''package com.yourname.radaraddon.network; public final class CompanyHallActionPacket {
 public static final java.util.List<String> SYNCS=new java.util.ArrayList<>(); public static void sync(net.minecraft.server.level.ServerPlayer p,boolean photos){SYNCS.add(p.name+(photos?":full":":lite"));} }'''
S['com/yourname/radaraddon/economy/MarketConfig.java'] = '''package com.yourname.radaraddon.economy; public final class MarketConfig {
 public static int dailyProfitCap(int rep){if(rep>=80)return 180;if(rep>=40)return 100;if(rep>=15)return 50;return 24;} }'''
S['com/yourname/radaraddon/economy/CommodityIds.java'] = '''package com.yourname.radaraddon.economy; public final class CommodityIds {
 public record StockDef(String id){} public static final net.minecraft.world.item.Item IRON=new net.minecraft.world.item.Item("minecraft:iron_ingot");
 public static StockDef find(String id){return new StockDef(id);} public static net.minecraft.world.item.Item itemOf(StockDef d){return IRON;}
 public static String displayName(String id){return id;} }'''
# Personal contracts here have no campaign rewards. StrikeChecks covers the real campaign claim.
S['com/yourname/radaraddon/campaign/CampaignRewards.java'] = '''package com.yourname.radaraddon.campaign;
public final class CampaignRewards {
 public record Balance(long money,long research){}
 public static Balance pending(net.minecraft.server.level.ServerPlayer p){return new Balance(0,0);} }'''
S['com/yourname/radaraddon/compat/taov/TaovFactionBridge.java'] = '''package com.yourname.radaraddon.compat.taov; import java.util.*; import net.minecraft.server.level.*;
public final class TaovFactionBridge { public static boolean AVAILABLE; public static final double ISLAND_RANGE=96, AFFECT_RANGE=160, CONTACT_RANGE=4000;
 public static final List<Contact> CONTACTS=new ArrayList<>(); public static final Set<UUID> NEAR=new HashSet<>();
 public record Contact(long islandKey,long factionId,String name,String factionName,String ethics,String status,int x,int z,int dist,int level,double friendliness,boolean ally,boolean metro,boolean war,double food,double luxury,double steel,double parts,double bm){}
 public static int researchPoints(ServerPlayer p){return 0;}
 public static boolean available(){return AVAILABLE;} public static List<Contact> listContacts(ServerPlayer p,double r){return new ArrayList<>(CONTACTS);}
 public static String teamKey(ServerPlayer p){return null;} public static boolean isNearIsland(ServerPlayer p,long k,double r){return NEAR.contains(p.getUUID());}
 public static String pickCargoId(Contact c){return "minecraft:iron_ingot";} public static int chebyshevIslands(long a,long b){return 500;}
 public static void bumpFriendliness(ServerLevel l,ServerPlayer p,long k,double d){} public static boolean islandFactionStill(ServerLevel l,long k,long f){return true;} }'''
S['com/yourname/radaraddon/campaign/CampaignIntel.java'] = '''package com.yourname.radaraddon.campaign; public final class CampaignIntel {
 public static net.minecraft.world.phys.Vec3 playerPos(net.minecraft.server.level.ServerPlayer p){return new net.minecraft.world.phys.Vec3(p.x,p.y,p.z);} }'''
S['com/yourname/radaraddon/campaign/CampaignStrikeSites.java'] = '''package com.yourname.radaraddon.campaign; import java.util.*; import net.minecraft.server.level.ServerLevel;
public final class CampaignStrikeSites { public static final List<CampaignStrikeSite> SITES=new ArrayList<>();
 public static List<CampaignStrikeSite> builtSites(ServerLevel l){return new ArrayList<>(SITES);}
 public static com.yourname.radaraddon.campaign.city.CityHeights heights(ServerLevel l,int slot){return null;}
 public static java.util.concurrent.CompletableFuture<com.yourname.radaraddon.campaign.city.CityPlan> replan(ServerLevel l,int slot){return null;}
 public static final java.util.Set<Integer> PHANTOM=new java.util.HashSet<>();
 public static boolean validTarget(ServerLevel l,int slot){return !PHANTOM.contains(slot);}
 public static String planStatus(ServerLevel l,int slot){return "stub slot "+slot;}
 public static int[] journalTops(ServerLevel l,int slot,int x0,int z0,int size){int[] t=new int[size*size];java.util.Arrays.fill(t,Integer.MIN_VALUE);return t;} }'''

# The campaign press observes outcomes without changing the personal contract ledger.
S['com/yourname/radaraddon/campaign/DispatchFront.java'] = '''package com.yourname.radaraddon.campaign;
public final class DispatchFront {
 public static void expireOffers(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.company.CompanyProfile p,long now){} }'''
S['com/yourname/radaraddon/campaign/FieldDispatchData.java'] = '''package com.yourname.radaraddon.campaign;
public final class FieldDispatchData {
 public static void hit(net.minecraft.server.level.ServerLevel l,String key){}
 public static void urgent(net.minecraft.server.level.ServerLevel l,String key,String detail){} }'''

# Physical targets and world-side hooks are outside this isolated board test.
S['com/yourname/radaraddon/company/DailyScript.java'] = '''package com.yourname.radaraddon.company;
public class DailyScript {
 public static DailyScript of(DailyMissionKind kind){return new DailyScript();}
 public DailyMission offer(CompanyProfile p,net.minecraft.server.level.ServerPlayer player,DailyMissionKind kind){
  if(kind==DailyMissionKind.CITY_BOMBING) return null; // No surveyed footprint in this board fixture.
  return new DailyMission(java.util.UUID.randomUUID(),kind,1000+kind.ordinal()*500,1000);
 }
}'''
S['com/yourname/radaraddon/company/DailyMissionSpawner.java'] = '''package com.yourname.radaraddon.company;
public class DailyMissionSpawner {
 public static void start(Object l,DailyMission m){} public static void retire(Object l,java.util.UUID id){}
 public static boolean failed(Object d,DailyMission m){return false;}
}'''
S['com/yourname/radaraddon/company/MissionSpawnLedger.java'] = '''package com.yourname.radaraddon.company;
import net.minecraft.nbt.CompoundTag;
public class MissionSpawnLedger {
 public java.util.UUID missionId;
 public boolean conflicts(int x,int z){return false;}
 public CompoundTag save(){throw new AssertionError();} public static MissionSpawnLedger load(CompoundTag t){throw new AssertionError();}
}'''
S['com/yourname/radaraddon/campaign/CampaignStrikeDensity.java'] = '''package com.yourname.radaraddon.campaign;
public class CampaignStrikeDensity {
 public static void prepare(Object l){} public static void clear(){}
 public static boolean valid(net.minecraft.server.level.ServerLevel l,com.yourname.radaraddon.company.strike.StrikeTarget t){return CampaignStrikeSites.validTarget(l,t.slot);}
}'''
for path, body in {
 'net/minecraft/world/entity/Entity': 'class Entity { public Entity getType(){return this;} public boolean is(Object t){return false;} public java.util.UUID getUUID(){return null;} public net.minecraft.nbt.CompoundTag getPersistentData(){throw new AssertionError();} }',
 'net/minecraft/world/entity/player/Player':'class Player extends net.minecraft.world.entity.Entity {}',
 'net/minecraft/world/entity/projectile/Projectile':'class Projectile extends net.minecraft.world.entity.Entity {public net.minecraft.world.entity.Entity getOwner(){return null;}}',
 'net/minecraftforge/event/entity/EntityJoinLevelEvent':'class EntityJoinLevelEvent {public Object getLevel(){return null;} public Object getEntity(){return null;}}',
 'net/minecraftforge/event/level/ExplosionEvent':'class ExplosionEvent {public static class Detonate {public Object getLevel(){return null;} public ExplosionEvent getExplosion(){return null;}} public net.minecraft.world.entity.Entity getExploder(){return null;} public net.minecraft.world.phys.Vec3 getPosition(){return null;}}',
 'net/minecraftforge/event/server/ServerStoppingEvent':'class ServerStoppingEvent {}',
 'net/minecraftforge/eventbus/api/EventPriority':'enum EventPriority { LOWEST }',
 'net/minecraftforge/eventbus/api/SubscribeEvent':'@interface SubscribeEvent {EventPriority priority() default EventPriority.LOWEST;}',
 'net/minecraftforge/fml/common/Mod':'class Mod {public @interface EventBusSubscriber {String modid();}}',
 'com/yourname/radaraddon/dhground/DhGroundServer':'class DhGroundServer {public static int cachedSurface(Object l,int x,int z){return Integer.MIN_VALUE;}}',
 'com/yourname/radaraddon/bread/BombFallAudio':'class BombFallAudio {public static boolean isBombClass(Object e){return false;}}',
 'com/yourname/radaraddon/combat/ShipDamageEvents':'class ShipDamageEvents { public static long launchShipOf(Object o){return 0;} }',
 'com/yourname/radaraddon/destruction/DestructionExplosion':'class DestructionExplosion extends net.minecraftforge.event.level.ExplosionEvent {}',
 'com/yourname/radaraddon/munitions/TaovHeBlast':'class TaovHeBlast { public static double bombHe(Object e){return 0;} }',
 'com/yourname/radaraddon/testflight/craft/CraftSessions':'class CraftSessions { public static boolean activeFlightSeat(Object p,long s,Object h){return false;} }',
 'com/yourname/radaraddon/vs2/VsPhysics':'class VsPhysics { public static Object loadedShipById(Object l,long s){return null;} }',
 'com/yourname/radaraddon/weaponecho/WeaponEchoTags':'class WeaponEchoTags { public static final Object FALL_WHISTLE=new Object(); }',
}.items():
    S[path + '.java'] = 'package ' + path.rsplit('/',1)[0].replace('/','.') + '; public ' + body

PROD = [
    'company/DailyMission.java', 'company/DailyMissionKind.java', 'company/DailyBoard.java', 'company/DailyOrders.java',
    'company/CompanyOps.java', 'company/CompanySavedData.java', 'company/CompanyProfile.java', 'company/CompanyContract.java',
    'company/CompanyOffer.java', 'company/CompanySnapshot.java', 'campaign/CampaignStrikeSite.java', 'campaign/CampaignStrikeRaster.java', 'campaign/CampaignStrikeFlak.java', 'gps/GpsMapSample.java',
]
OPTIONAL_DIRS = ['company/strike']
PURE_DIRS = ['campaign/city', 'campaign/rail']


def run(root: pathlib.Path, mains) -> int:
    src = root / 'src/main/java/com/yourname/radaraddon'
    work = pathlib.Path(tempfile.mkdtemp(prefix='call1-'))
    try:
        sd = work / 'src'
        for rel, body in S.items():
            p = sd / rel
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(body, encoding='utf-8')
        sources = [str(p) for p in sd.rglob('*.java')]
        sources += [str(src / r) for r in PROD if (src / r).exists()]
        for d in OPTIONAL_DIRS:
            for f in sorted((src / d).glob('*.java')):
                sources.append(str(f))
        for d in PURE_DIRS:
            sources += [str(f) for f in sorted((src / d).glob('*.java'))]
        sources += [str(REPO / 'tools/ai/strike-tests' / (m + '.java')) for m in mains]
        out = work / 'out'
        out.mkdir()
        javac = subprocess.run(['javac', '-J-Dfile.encoding=UTF-8', '-encoding', 'UTF-8', '-nowarn', '-d', str(out), *sources], capture_output=True, encoding="utf-8", errors="replace")
        if javac.returncode != 0:
            err = (javac.stdout + javac.stderr).strip().splitlines()
            print('\n'.join(err[:30]))
            print(f'FAIL: javac ({len(err)} lines)')
            return 1
        rc = 0
        for m in mains:
            r = subprocess.run(['java', '-Dfile.encoding=UTF-8', '-Djava.awt.headless=true', '-cp', str(out), m, str(root)], cwd=str(REPO))
            rc = rc or r.returncode
        return rc
    finally:
        shutil.rmtree(work, ignore_errors=True)


def main() -> int:
    args = sys.argv[1:]
    root = pathlib.Path(args[args.index('--root') + 1]).resolve() if '--root' in args else REPO
    mains = ['SoloRegression'] if '--only-regression' in args else ['SoloRegression', 'CallRadioChecks']
    return run(root, mains)


if __name__ == '__main__':
    sys.exit(main())
