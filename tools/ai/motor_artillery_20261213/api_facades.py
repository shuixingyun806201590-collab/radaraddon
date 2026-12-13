"""Declaration-only boundaries for focused production API compilation.

These are project and unavailable edited-CBC signatures, never gameplay evidence.
The original Minecraft jar plus the genuine Forge extension interface supply engine APIs.
"""
from pathlib import Path

ROOT_PACKAGE = 'com.yourname.radaraddon.'
SOURCES = {
'RadarAddonMod': '''public final class RadarAddonMod { public static final String MOD_ID="radaraddon";
 public static final org.slf4j.Logger LOGGER=org.slf4j.LoggerFactory.getLogger("motor-api-check");
 public static java.util.function.Supplier<net.minecraft.world.entity.EntityType<?>> NAVAL_HE_SHELL_ENTITY=()->null; }''',
'BreadMissileVsSafety': '''public final class BreadMissileVsSafety {
 public static void rememberLaunchContext(net.minecraft.world.entity.Entity e){}
 public static void alignLookToDir(net.minecraft.world.entity.Entity e,net.minecraft.world.phys.Vec3 v,boolean b){} }''',
'WeaponFlightChunkSupport': 'public final class WeaponFlightChunkSupport { public static void pulse(net.minecraft.server.level.ServerLevel l,net.minecraft.world.entity.Entity e){} }',
'bread.cannon.FarRocketOps': 'public final class FarRocketOps { public static void lockBallistic(net.minecraft.world.entity.Entity e){} }',
'item.LaserPointerOps': '''public final class LaserPointerOps {
 public static final String NBT_LAUNCH_IFF="iff";
 public static net.minecraft.world.item.ItemStack held(net.minecraft.server.level.ServerPlayer p){return null;}
 public static boolean isOn(net.minecraft.world.item.ItemStack s){return false;} }''',
'network.MiluHoldSnapPacket': 'public final class MiluHoldSnapPacket { public static final byte HOLD=1,HOT=2,IDLE=0; public MiluHoldSnapPacket(byte b){} }',
'network.MiluStrikePacket': 'public final class MiluStrikePacket { public net.minecraft.core.BlockPos radio; public byte ammo,kind,scatter; public int volleys; public boolean grief; }',
'network.NetworkGuards': '''public final class NetworkGuards {
 public static boolean isFiniteVec(double x,double y,double z){return true;}
 public static boolean isFiniteVec(net.minecraft.world.phys.Vec3 v){return true;} }''',
'network.RadarAddonNetwork': 'public final class RadarAddonNetwork { public static void sendToClient(net.minecraft.server.level.ServerPlayer p,Object o){} }',
'shipyard.ChequeCurrency': '''public final class ChequeCurrency {
 public static boolean itemsPresent(){return false;}
 public static int balanceInInventory(net.minecraft.world.entity.player.Inventory i){return 0;}
 public static boolean tryTake(net.minecraft.server.level.ServerPlayer p,int c){return false;}
 public static void giveChequePoints(net.minecraft.server.level.ServerPlayer p,int c){} }''',
'vs2.VS2ReflectionHelper': '''public final class VS2ReflectionHelper {
 public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level l){return l!=null;}
 public static Object getShipManagingPos(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return null;} }''',
'radionet.RadioStationSnap': 'public final class RadioStationSnap { public net.minecraft.core.BlockPos pos; public int iff; }',
'radionet.RadioNetOps': '''public final class RadioNetOps {
 public static RadioStationSnap findNear(net.minecraft.server.level.ServerPlayer p){return null;}
 public static boolean nearRadio(net.minecraft.server.level.ServerPlayer p,net.minecraft.core.BlockPos b){return false;} }''',
'radionet.RadioNetIndex': 'public final class RadioNetIndex { public static RadioStationSnap get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return null;} }',
'radionet.RadioNetRules': 'public final class RadioNetRules { public static void forget(java.util.UUID u){} }',
'radionet.MiluNoGrief': '''public final class MiluNoGrief {
 public static final String NBT_NOGRIEF="nogrief";
 public static boolean tagged(net.minecraft.world.entity.Entity e){return false;}
 public static boolean taggedNear(net.minecraft.server.level.ServerLevel l,net.minecraft.world.phys.Vec3 p){return false;} }''',
'eo.OpticalWeaponService': 'public final class OpticalWeaponService { public static boolean defaultAgmBeforeSpawn(net.minecraft.world.entity.Entity e,Object n){return true;} }',
'campaign.soldier.SoldierPose': 'public final class SoldierPose { public static final int HOLD=0,WALK=1,AIM=2,RELOAD=3,SIGNAL=4,CROUCH=5,RUSH=6,PRONE=7,THROW=8,DRAG=9,DOWNED=10; }',
'campaign.soldier.SoldierBody': 'public interface SoldierBody {}',
'campaign.soldier.SiegeSoldier': '''public abstract class SiegeSoldier extends net.minecraft.world.entity.PathfinderMob implements SoldierBody {
 public SiegeSoldier(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.PathfinderMob> t,net.minecraft.world.level.Level l){super(t,l);}
 int town=-1,squad,member; double goalX,goalZ; boolean hasGoal;
 public int town(){return town;} public int squad(){return squad;} public long stamp(){return 0;} public void setKind(int k){} public int roleId(){return 0;}
 }''',
'campaign.soldier.SoldierSearch': 'public final class SoldierSearch {}',
'campaign.soldier.SoldierPlayers': '''public final class SoldierPlayers {
 public static java.util.List<net.minecraft.server.level.ServerPlayer> of(net.minecraft.server.level.ServerLevel l){return java.util.List.of();}
 public static net.minecraft.world.phys.Vec3 at(net.minecraft.server.level.ServerLevel l,net.minecraft.server.level.ServerPlayer p){return null;} }''',
'campaign.siege.SiegeSightings': '''public final class SiegeSightings { public static final int PERSON=0,HULL=1,SOLDIER=2;
 public static void report(int town,int kind,long id,double x,double y,double z,long now,int source){} }''',
'campaign.soldier.SoldierShout': '''public final class SoldierShout {
 public static final int URGENT_GAP=60;
 public static long[] fresh(){return new long[0];}
 public static boolean allow(long last,long[] urgent,long now,int line){return false;}
 public static long record(long last,long[] urgent,long now,int line){return now;} }''',
'campaign.soldier.SoldierDuck': 'public final class SoldierDuck { public int serial; }',
'campaign.soldier.SoldierClaims': 'public final class SoldierClaims {}',
'campaign.soldier.SoldierPatrol': '''public final class SoldierPatrol { public static final long GIVE_UP=100;
 public static boolean arrived(double x,double z,double[] xs,double[] zs){return false;} }''',
'campaign.soldier.SoldierRetreat': '''public final class SoldierRetreat { public static final long MAX_RUN=100,HOLD=100;
 public static boolean over(long since,double distance){return false;} }''',
'campaign.soldier.SoldierSmoke': 'public final class SoldierSmoke { public static final long THROW_TIMEOUT=100,RELEASE=50; }',
'campaign.soldier.SoldierThreats': 'public final class SoldierThreats { public static final double SPREAD=5; }',
'campaign.soldier.SoldierContent': 'public final class SoldierContent { public static net.minecraft.world.entity.EntityType<SiegeSoldier> SOLDIER; }',
'campaign.soldier.SoldierSquads': 'public final class SoldierSquads { public static double[] offset(int i,int n){return new double[2];} }',
'campaign.soldier.SoldierGround': 'public interface SoldierGround { boolean standable(int x,int y,int z); }',
'campaign.soldier.SoldierWorld': '''public final class SoldierWorld implements SoldierGround {
 public SoldierWorld(net.minecraft.server.level.ServerLevel l){}
 public boolean loaded(int x,int z){return true;} public boolean standable(int x,int y,int z){return true;} }''',
'campaign.soldier.SoldierWhere': 'public final class SoldierWhere { public static boolean inWorld(double x,double z){return true;} }',
'campaign.CampaignSiegeInfantryOrder': '''public final class CampaignSiegeInfantryOrder {
 public int town,kind,count,sector; public double x,z;public long at;
 public CampaignSiegeInfantryOrder(int t,int k,int c,int s,double x,double z,long a){town=t;kind=k;count=c;sector=s;this.x=x;this.z=z;at=a;} }''',
}

SIEGE_CONTEXT = '''
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.CampaignSiegeInfantryOrder;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import java.util.*;
public final class SiegeInfantry {
 private static final int MOTOR_TEST=999;
 private static int squads;
 private static final Set<Integer> SEEN=new HashSet<>(),FIRST=new HashSet<>();
 private static final Map<Integer,SoldierSquad> SQUADS=new HashMap<>();
 private static final Map<Integer,Set<SiegeSoldier>> BY_TOWN=new HashMap<>();
 private static final Map<Integer,Object> SEARCH=new HashMap<>(),SECTORS=new HashMap<>(),WAITING=new HashMap<>();
 static SoldierSquad squad(SiegeSoldier s){return null;}
 public static java.util.Collection<SiegeSoldier> of(int t){return java.util.List.of();}
 static boolean wanted(ServerLevel l,SiegeSoldier s){return false;}
 public static int alive(int town){return 0;}
 private static boolean testSpace(ServerLevel l,int[][] cells,int y){return false;}
 static double[] aside(SiegeSoldier s){return null;}
 static net.minecraft.world.phys.Vec3 searchSpot(SiegeSoldier s,long now){return null;}
 static void visited(SiegeSoldier s){}
 static SoldierSearch searchOf(int town){return null;}
 static boolean relocate(ServerLevel l,SiegeSoldier s){return false;}
 static void sighted(SiegeSoldier s,double x,double z,long now){}
'''


def write(root, base, method_extractor):
    sources=dict(SOURCES)
    catalog=(base/'radionet/MiluStrikeCatalog.java').read_text()
    import re
    names=sorted(set(re.findall(r'MianbaosModernwarfareModEntities\.([A-Z_0-9]+)',catalog)))
    sources['bread.init.MianbaosModernwarfareModEntities']='public final class MianbaosModernwarfareModEntities {'+'\n'.join('public static java.util.function.Supplier<net.minecraft.world.entity.EntityType<?>> '+n+'=()->null;' for n in names)+'}'
    audio=(base/'radionet/MiluStrikeVolleyAudio.java').read_text()
    names=sorted(set(re.findall(r'ModSounds\.([A-Z_0-9]+)',audio)))
    sources['init.ModSounds']='public final class ModSounds {'+'\n'.join('public static java.util.function.Supplier<net.minecraft.sounds.SoundEvent> '+n+'=()->null;' for n in names)+'}'
    files=[]
    for name,body in sources.items():
        fq=ROOT_PACKAGE+name
        package,simple=fq.rsplit('.',1)
        file=root/(fq.replace('.','/')+'.java');file.parent.mkdir(parents=True,exist_ok=True)
        file.write_text('package '+package+';\n'+body+'\n');files.append(file)
    name='rbasamoyai/createbigcannons/munitions/big_cannon/FuzedBigCannonProjectile.java'
    path=root/name;path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text('''package rbasamoyai.createbigcannons.munitions.big_cannon;
public abstract class FuzedBigCannonProjectile extends net.minecraft.world.entity.projectile.Projectile {
 public FuzedBigCannonProjectile(net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.projectile.Projectile> t,net.minecraft.world.level.Level l){super(t,l);}
 public void setFuze(net.minecraft.world.item.ItemStack stack){}
}\n''');files.append(path)
    siege=(base/'campaign/soldier/SiegeInfantry.java').read_text()
    extracted=[]
    for declaration in ['private static boolean spawn(ServerLevel l,','static String motorTest(ServerPlayer player,','public static void clear(int town)']:
        extracted.append((declaration,method_extractor(siege,declaration)))
    path=root/'com/yourname/radaraddon/campaign/soldier/SiegeInfantry.java'
    path.write_text('package com.yourname.radaraddon.campaign.soldier;\n'+SIEGE_CONTEXT+'\n'.join(m for _,m in extracted)+'\n}\n');files.append(path)
    return files,extracted
