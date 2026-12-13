#!/usr/bin/env python3
"""Independent full APS -> guard core -> campaign budget integration behavior check.

Uses production classes for every budget/interception/callback. Minecraft storage,
ship and Create registration, optics, target discovery, and unused offensive guns
are explicit engine boundaries. Does not claim native runtime or disk persistence.
"""
from pathlib import Path
import argparse, hashlib, importlib.util, json, shutil, subprocess

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
SRC = ROOT / 'src/main/java'
APS = ROOT / 'tools/ai/nz90m_20261213/aps'
PRIOR = ROOT / 'tools/ai/turret_weapons_20261213/aps'

def module(name, path):
    spec = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m

def method(source, decl):
    return module('aps_extract', APS / 'check.py').method(source, decl)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--jdk', type=Path, default=Path('/workspace/scratch/6437c2debb1a/weather-vis3-runtime/jdk/jdk-17.0.21.1+2'))
    args = ap.parse_args()
    build = HERE / 'build/aps-integration'
    if build.exists(): shutil.rmtree(build)
    fixtures = build / 'fixtures'; classes = build / 'classes'
    fixtures.mkdir(parents=True); classes.mkdir()
    f = module('review_aps_facades', PRIOR / 'facades.py')
    f.FACADES.update(module('review_aps_bridge', PRIOR / 'bridge_facades.py').FACADES)
    module('review_aps_ai', PRIOR / 'ai_facades.py').extend(f.FACADES)
    fa = f.FACADES
    def add(name, text): fa[name] = text
    def amend(name, old, new):
        assert old in fa[name], name
        fa[name] = fa[name].replace(old, new)

    amend('net/minecraft/world/level/block/entity/RandomizableContainerBlockEntity', 'public abstract boolean canPlaceItem',
          'public void setItem(int slot,net.minecraft.world.item.ItemStack item){getItems().set(slot,item);setChanged();}public abstract boolean canPlaceItem')
    amend('net/minecraft/world/entity/Entity', 'public boolean removed,friendly;',
          'public net.minecraft.world.level.Level world;public net.minecraft.world.level.Level level(){return world;}public boolean removed,friendly;')
    amend('com/yourname/radaraddon/energy/RadarFeBuffer', 'dirty.run();', '')
    add('net/minecraft/core/particles/ParticleTypes', 'public final class ParticleTypes {public static final Object FLASH=new Object();}')
    add('com/yourname/radaraddon/bread/fx/BreadCombatEffects', '''public final class BreadCombatEffects {
      public static void particles(net.minecraft.server.level.ServerLevel l,Object p,net.minecraft.world.phys.Vec3 at,int n,double x,double y,double z,double speed){l.particles++;}
      public static void sound(net.minecraft.server.level.ServerLevel l,net.minecraft.sounds.SoundEvent s,net.minecraft.sounds.SoundSource source,net.minecraft.world.phys.Vec3 at,float v,float pitch){l.sounds.add(at);}
    }''')
    add('net/minecraft/nbt/Tag', 'public interface Tag {int TAG_BYTE=1,TAG_INT=3,TAG_COMPOUND=10;}')
    add('net/minecraft/nbt/ListTag', 'public class ListTag extends java.util.ArrayList<Tag> implements Tag {}')
    amend('net/minecraft/nbt/CompoundTag', 'public class CompoundTag {', 'public class CompoundTag implements Tag {')
    amend('net/minecraft/nbt/CompoundTag', 'public boolean contains(String k,int type){return type==Tag.TAG_BYTE&&data.get(k) instanceof Boolean;}', '''
      public boolean contains(String k,int type){return type==Tag.TAG_BYTE&&data.get(k) instanceof Boolean||type==Tag.TAG_INT&&data.get(k) instanceof Integer;}
      public boolean contains(String k){return data.containsKey(k);}
      public long getLong(String k){return data.get(k) instanceof Number n?n.longValue():0;}
      public void putLong(String k,long v){data.put(k,v);}
      public double getDouble(String k){return data.get(k) instanceof Number n?n.doubleValue():0;}
      public void putDouble(String k,double v){data.put(k,v);}
      public String getString(String k){return data.get(k) instanceof String s?s:"";}
      public void putString(String k,String v){data.put(k,v);}
      public void putUUID(String k,java.util.UUID v){data.put(k,v);}
      public java.util.UUID getUUID(String k){return (java.util.UUID)data.get(k);}
      public boolean hasUUID(String k){return data.get(k) instanceof java.util.UUID;}
      public void put(String k,Tag v){data.put(k,v);}
      public CompoundTag getCompound(String k){return data.get(k) instanceof CompoundTag c?c:new CompoundTag();}
      public ListTag getList(String k,int type){return data.get(k) instanceof ListTag l?l:new ListTag();}
    ''')
    add('org/joml/Quaterniond', '''public class Quaterniond {public double x,y,z,w=1;
      public Quaterniond set(double x,double y,double z,double w){this.x=x;this.y=y;this.z=z;this.w=w;return this;}
      public double lengthSquared(){return x*x+y*y+z*z+w*w;}public Quaterniond normalize(){double l=Math.sqrt(lengthSquared());x/=l;y/=l;z/=l;w/=l;return this;}}''')
    add('com/yourname/radaraddon/campaign/CampaignVehicles','public class CampaignVehicles {public static final int TOR_CELLS=8;}')
    add('com/yourname/radaraddon/campaign/CampaignPacCycle','public class CampaignPacCycle {public static boolean launcher(CampaignKind k){return false;}public static int capacity(CampaignKind k){throw new AssertionError("out of scope");}}')
    add('com/yourname/radaraddon/campaign/CampaignSavedData', '''public class CampaignSavedData {
      private static final java.util.Map<net.minecraft.server.level.ServerLevel,CampaignSavedData> ALL=new java.util.IdentityHashMap<>();
      public static CampaignSavedData get(net.minecraft.server.level.ServerLevel l){return ALL.computeIfAbsent(l,k->new CampaignSavedData());}
      public CampaignUnit unit;public int dirties;public CampaignUnit byShip(long ship){return unit!=null&&unit.shipId==ship?unit:null;}public void setDirty(){dirties++;}}''')
    add('net/minecraftforge/event/TickEvent', 'public class TickEvent {public enum Phase {START,END}public static class ServerTickEvent {public Phase phase=Phase.END;}}')
    add('net/minecraftforge/fml/common/Mod','public class Mod {public @interface EventBusSubscriber {String modid();Bus bus() default Bus.FORGE;enum Bus {FORGE}}}')
    add('com/yourname/radaraddon/RadarAddonMod','public class RadarAddonMod {public static final String MOD_ID="radaraddon";}')
    add('com/yourname/radaraddon/arena/TaovAiBridge','public class TaovAiBridge {public static boolean pooled;public static boolean pooled(long ship){return pooled;}}')
    add('com/yourname/radaraddon/ai/ground/body/GroundTankSpawner','public class GroundTankSpawner {public static boolean building(net.minecraft.server.level.ServerLevel l,long ship){return false;}}')
    add('com/yourname/radaraddon/ai/ground/core/GroundCoreBlockEntity', '''public class GroundCoreBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
      public boolean blocked;public GroundCoreBlockEntity(net.minecraft.core.BlockPos p){super(new net.minecraft.world.level.block.entity.BlockEntityType<>(),p,new net.minecraft.world.level.block.Block().defaultBlockState());}
      public void setGuardCombatBlocked(boolean b){blocked=b;}}''')
    add('com/yourname/radaraddon/ai/ground/GroundTacSight','public class GroundTacSight {public static GroundTacSight of(net.minecraft.server.level.ServerLevel l){return new GroundTacSight();}public void own(long id,net.minecraft.world.phys.AABB b){}}')
    add('com/yourname/radaraddon/ai/ground/GroundOpticalSight','public class GroundOpticalSight {public GroundOpticalSight(net.minecraft.server.level.ServerLevel l,GroundTacSight t){}public boolean rayClear(double a,double b,double c,double d,double e,double f){return true;}}')
    add('com/yourname/radaraddon/ai/ground/ifv/GroundIfvTarget','public record GroundIfvTarget(String key,long shipId,net.minecraft.world.phys.Vec3 position,net.minecraft.world.phys.Vec3 velocity) {}')
    add('com/yourname/radaraddon/ai/ground/ifv/GroundIfvTargets', '''public class GroundIfvTargets {
      public static GroundIfvTarget refresh(net.minecraft.server.level.ServerLevel l,long ship,net.minecraft.world.phys.Vec3 c,double range,GroundIfvTarget t){return t;}
      public static int gather(net.minecraft.server.level.ServerLevel l,long ship,net.minecraft.world.phys.Vec3 c,double range,GroundIfvTarget[] out){return 0;}
      public static boolean friendlyInPath(net.minecraft.server.level.ServerLevel l,long ship,net.minecraft.world.phys.Vec3[] path,GroundIfvTarget t){return false;}}''')
    for name in ['GroundGuardCannon','GroundGuardHeavyGun']:
        params=',net.minecraft.world.level.block.entity.BlockEntity core' if name.endswith('Cannon') else ''
        add('com/yourname/radaraddon/ai/ground/guards/'+name,'public class '+name+' {public static GroundGuardGun find(net.minecraft.server.level.ServerLevel l,long ship'+params+'){return null;}}')
    add('com/yourname/radaraddon/crew/CrewShipScan', '''public class CrewShipScan {
      public static void forEach(net.minecraft.server.level.ServerLevel l,Object ship,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> out){for(var be:java.util.List.copyOf(l.bes.values()))out.accept(be);}}''')
    add('com/yourname/radaraddon/rcws/RcwsStationBlockEntity', '''public class RcwsStationBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
      public RcwsStationBlockEntity(){super(null,null,null);}public boolean heavy(){return false;}}''')
    add('com/yourname/radaraddon/rcws/RcwsCrewControl','public class RcwsCrewControl {public static void end(RcwsStationBlockEntity st,net.minecraft.server.level.ServerLevel l){}}')
    add('com/yourname/radaraddon/bread/block/BreadHmgGun','public interface BreadHmgGun {}')
    add('com/yourname/radaraddon/ai/ground/secondary/GroundUr77Guns','public class GroundUr77Guns {public static boolean supported(net.minecraft.world.level.block.entity.BlockEntity b){return false;}}')
    add('com/yourname/radaraddon/ai/ground/secondary/GroundSecondaryGuns', '''public class GroundSecondaryGuns {
      public static boolean manual(net.minecraft.server.level.ServerLevel l,net.minecraft.world.level.block.entity.BlockEntity b,net.minecraft.core.BlockPos p){return false;}
      public static boolean service(net.minecraft.server.level.ServerLevel l,long s,GroundSecondaryRef r,net.minecraft.world.phys.Vec3 t,net.minecraft.world.phys.Vec3 v,double range,long now,int ticks,java.util.function.Predicate<net.minecraft.world.phys.Vec3[]> p){return false;}}''')
    amend('com/yourname/radaraddon/vs2/VsPhysics', 'return o==null?0:7;', 'return o==null?0:o==ship?7:99;')
    amend('com/yourname/radaraddon/vs2/VsPhysics', 'public static Object ship;', '''public static Object ship;
      public static net.minecraft.world.level.Level shipLevel(net.minecraft.server.level.ServerLevel l,Object s){return l;}
      public static net.minecraft.world.phys.Vec3 worldPos(Object s){return new net.minecraft.world.phys.Vec3(1000,80,2000);}
      public static net.minecraft.world.phys.AABB worldBounds(Object s){return new net.minecraft.world.phys.AABB(995,75,1995,1005,85,2005);}''')
    amend('com/yourname/radaraddon/vs2/VS2ReflectionHelper', 'public class VS2ReflectionHelper{', '''public class VS2ReflectionHelper{
      public static net.minecraft.server.level.ServerLevel resolveShipyardLevel(Object s,net.minecraft.server.level.ServerLevel l){return l;}''')
    amend('com/yourname/radaraddon/contraption/weapon/ContraptionWeapons', 'public static WeaponMount scope;', '''
      public static java.util.List<WeaponMount> all(net.minecraft.server.level.ServerLevel l){var out=new java.util.ArrayList<WeaponMount>();for(var entry:bound.entrySet())if(entry.getValue().level()==l&&entry.getValue().blockEntity()==entry.getKey())out.add(entry.getValue());return out;}
      public static WeaponMount resolve(net.minecraft.server.level.ServerLevel l,WeaponAddress a){for(var m:all(l))if(m.address().equals(a))return m;return null;}
      public static WeaponMount scope;''')
    amend('net/minecraft/resources/ResourceLocation', 'public record ResourceLocation(String namespace,String path) {}','public record ResourceLocation(String namespace,String path) {public String getNamespace(){return namespace;}public String getPath(){return path;}}')
    amend('net/minecraftforge/registries/ForgeRegistries','public class ForgeRegistries {','public class ForgeRegistries {public static final BlockRegistry BLOCKS=new BlockRegistry();public static class BlockRegistry {public net.minecraft.resources.ResourceLocation getKey(Object block){return new net.minecraft.resources.ResourceLocation("test","block");}}')

    written = f.write(fixtures)
    # Launcher constructor is a registry boundary; interaction and power ticker bodies are the exact production methods.
    launcher_source = (SRC/'com/yourname/radaraddon/bread/hardkill/BreadApsLauncherBlock.java').read_text()
    original_check = (APS/'check.py').read_text()
    # These static header strings are public fixture data. Read via AST, never execute the test runner.
    import ast
    main_ast=next(n for n in ast.parse(original_check).body if isinstance(n,ast.FunctionDef) and n.name=='main')
    values={n.targets[0].id:ast.literal_eval(n.value) for n in main_ast.body if isinstance(n,ast.Assign) and len(n.targets)==1 and isinstance(n.targets[0],ast.Name) and n.targets[0].id in ('imports','header','declarations')}
    path=fixtures/'com/yourname/radaraddon/bread/hardkill/BreadApsLauncherBlock.java'
    path.write_text(values['imports']+values['header']+'\n'.join(method(launcher_source,d) for d in values['declarations'])+'\n}\n');written.append(path)
    path=fixtures/'com/yourname/radaraddon/bread/hardkill/BreadApsBaseBlock.java'
    base_source=(SRC/'com/yourname/radaraddon/bread/hardkill/BreadApsBaseBlock.java').read_text()
    path.write_text(values['imports']+'public class BreadApsBaseBlock extends Block {private final BreadApsColor color;public BreadApsBaseBlock(BreadApsColor c){color=c;}public BreadApsColor color(){return color;}\n'+method(base_source,'public net.minecraft.world.InteractionResult use(')+'\n}\n');written.append(path)
    prefix='com/yourname/radaraddon/'
    names=['bread/hardkill/'+n for n in ['BreadApsBlockEntity','BreadApsContraptionDevice','BreadApsFrame','BreadApsEngage','BreadApsShipPower','BreadApsPower','BreadApsRules','BreadApsKind','BreadApsColor','BreadApsEligibility']]
    names+=['ai/ground/secondary/'+n for n in ['GroundTankAps','GroundTankApsLease','GroundGuardDevices','GroundSecondaryMounts','GroundSecondaryRef']]
    names+=['ai/ground/guards/'+n for n in ['GroundGuardCombat','GroundGuardState','GroundGuardRules','GroundGuardGun']]
    names+=['ai/ground/ifv/GroundIfvFireGate','campaign/CampaignGuardAps','campaign/CampaignUnit','campaign/CampaignKind']
    prod=[SRC/(prefix+n+'.java') for n in names]
    hashes={str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in prod}
    cmd=[args.jdk/'bin/javac','--release','17','-proc:none','-encoding','UTF-8','-d',classes,*prod,*written,HERE/'ApsIntegrationChecks.java']
    r=subprocess.run(list(map(str,cmd)),capture_output=True,text=True)
    (HERE/'aps-integration-compile.log').write_text(r.stdout+r.stderr)
    if r.returncode:print(r.stdout+r.stderr);raise SystemExit(r.returncode)
    r=subprocess.run([str(args.jdk/'bin/java'),'-ea','-cp',str(classes),'com.yourname.radaraddon.bread.hardkill.ApsIntegrationChecks'],capture_output=True,text=True)
    report={'compileExit':0,'runExit':r.returncode,'productionClasses':len(prod),'sourceSha256':hashes,
            'sourcesUnchanged':all(hashlib.sha256((ROOT/p).read_bytes()).hexdigest()==v for p,v in hashes.items()),
            'output':r.stdout+r.stderr,'boundary':'Actual 23 complete production classes across APS/core/campaign. Engine/NBT storage, ship/Create registries, sight/target feeds, unused offensive guns are fixtures; no real gameplay or disk restart claim.'}
    (HERE/'aps-integration-result.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
    print(r.stdout+r.stderr,end='')
    raise SystemExit(r.returncode)

if __name__=='__main__':main()
