"""Whole original medium/far/VLS procedures with real crew radar handoff and receipt.

World/registry constructors, launch transforms, VLS physics and sound are explicit
boundaries. Checks exact-object initialization, Join ordering, refusal and native
consumption, not missile flight, motor or game animation.
"""
from test_crew_rack_radar import S as BASE, FILES as BASE_FILES, ROOT, B, run, method

S=dict(BASE)
S['net.minecraft.world.level.LevelAccessor']=S['net.minecraft.world.level.LevelAccessor'].replace('boolean isClientSide();','boolean isClientSide();boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags);')
S['net.minecraft.world.level.Level']=S['net.minecraft.world.level.Level'].replace('public boolean isClientSide;', '''public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){((net.minecraft.server.level.ServerLevel)this).states.put(p,s);return true;}
 public boolean isClientSide;''')
S['net.minecraft.world.level.block.Block']=S['net.minecraft.world.level.block.Block'].replace('public final boolean', '''public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this,0);}
 public net.minecraft.world.level.block.state.StateDefinition getStateDefinition(){return new net.minecraft.world.level.block.state.StateDefinition();}
 public final boolean''')
S['net.minecraft.world.level.block.state.StateDefinition']='''public class StateDefinition {public net.minecraft.world.level.block.state.properties.Property<?> getProperty(String name){return null;}}'''
S['net.minecraft.world.level.block.state.BlockState']=S['net.minecraft.world.level.block.state.BlockState'].replace('public boolean isAir()', '''public java.util.Map<net.minecraft.world.level.block.state.properties.Property<?>,Comparable<?>> getValues(){return java.util.Map.of();}
 public boolean is(net.minecraft.world.level.block.Block b){return block==b;}
 public boolean hasProperty(Object p){return p==com.yourname.radaraddon.bread.cannon.AirRoundMount.ALTERNATE && (kind==83||kind==20);}
 public boolean getValue(Object p){if(!hasProperty(p))throw new AssertionError("absent property");return kind==83;}
 public Comparable getValue(net.minecraft.world.level.block.state.properties.Property p){return null;}
 public BlockState setValue(net.minecraft.world.level.block.state.properties.Property p,Comparable v){return this;}
 public boolean isAir()''')
S['net.minecraft.world.level.block.Blocks']='''public class Blocks {public static final Block AIR=new Block(false,false){public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(null,0);}};}'''
S['net.minecraft.world.entity.projectile.Projectile']=S['net.minecraft.world.entity.projectile.Projectile'].replace('public void setOwner', '''public double x,y,z;public void setPos(double x,double y,double z){this.x=x;this.y=y;this.z=z;}
 public void shoot(double x,double y,double z,float s,float d){}
 public void setOwner''')
S[B+'bread.init.MianbaosModernwarfareModBlocks']='''public class MianbaosModernwarfareModBlocks {
 public record Entry(net.minecraft.world.level.block.Block get){}
 static Entry rail(){return new Entry(new net.minecraft.world.level.block.Block(true,true));}
 public static final Entry MEDIUM_MISSILE_RACK=rail(),MEDIUM_RADAR_D_RACK=rail(),CLOSE_MISSILE_1RACK=rail(),CLOSE_MISSILE_2RACK=rail();
 public static final Entry RACK=new Entry(new net.minecraft.world.level.block.Block(true,false)),FAR_MISSILE_2RACK=new Entry(new net.minecraft.world.level.block.Block(true,true));}'''
S[B+'bread.init.MianbaosModernwarfareModEntities']=S[B+'bread.init.MianbaosModernwarfareModEntities'].replace('public static final TestEntry','public static final TestEntry FARMISSILE_1TANSHE=new TestEntry(),FARMISSILE_2TANSHE=new TestEntry(),MISSILE_2TANSHE=new TestEntry(),GROUNDMISSILE_3TANSHE=new TestEntry();public static final TestEntry')
S[B+'bread.init.MianbaosModernwarfareModEntities']=S[B+'bread.init.MianbaosModernwarfareModEntities'].replace('public static final TestEntry FARMISSILE_1TANSHE','''
 public static class RoundType {
  public RoundType get(){return this;}
  public net.minecraft.world.entity.projectile.AbstractArrow create(net.minecraft.world.level.Level level){
   var e=new com.yourname.radaraddon.bread.entity.Missile2tansheEntity(this,(net.minecraft.server.level.ServerLevel)level);
   e.getPersistentData().putBoolean("imported",true);return e;
  }
 }
 public static final RoundType MEDIUM_RADAR_A=new RoundType(),MEDIUM_RADAR_D=new RoundType(),
  LIGHT_IR_A=new RoundType(),LIGHT_IR_B=new RoundType(),LIGHT_IR_C=new RoundType();
 public static final TestEntry FARMISSILE_1TANSHE''')
S[B+'aam.AamRackSettings']='''public class AamRackSettings {public record Data(double pitchDeg){}public static double pitchBiasFromDeg(double d){return d;}}'''
S[B+'aam.RackTune']='''public class RackTune {public static AamRackSettings.Data read(Object w,Object p){return new AamRackSettings.Data(0);}}'''
mount=(ROOT/'bread/cannon/AirRoundMount.java').read_text(encoding='utf-8')
medium=(ROOT/'bread/entity/Missile2tansheEntity.java').read_text(encoding='utf-8')
S[B+'bread.cannon.AirRoundMount']='''import com.yourname.radaraddon.bread.init.*;
 import net.minecraft.world.entity.projectile.AbstractArrow;import net.minecraft.world.level.Level;
 import net.minecraft.world.level.block.state.BlockState;
 public class AirRoundMount {
 public static final Object ALTERNATE=new Object(),THIRD_IR=new Object();
''' + method(mount,'public static boolean fitted(') + method(mount,'public static AbstractArrow create(') + '}'
S[B+'bread.entity.Missile2tansheEntity']='''import com.yourname.radaraddon.guidance.aam.*;
 import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModEntities;
 public class Missile2tansheEntity extends net.minecraft.world.entity.projectile.AbstractArrow implements MediumAamSource {
 private final Object type;public Object getType(){return type;}
 public Missile2tansheEntity(net.minecraft.server.level.ServerLevel l){this(null,l);}
 public Missile2tansheEntity(Object type,net.minecraft.server.level.ServerLevel l){super(l);this.type=type;}
''' + method(medium,'public AamKind mediumKind(') + '}'
S[B+'bread.procedures.BlockPersistentNbt']=S[B+'bread.procedures.BlockPersistentNbt'].replace('public static double', '''public static boolean getBoolean(net.minecraft.world.level.LevelAccessor l,net.minecraft.core.BlockPos p,String key){return l.getBlockEntity(p).getPersistentData().getBoolean(key);}
 public static String getString(net.minecraft.world.level.LevelAccessor l,net.minecraft.core.BlockPos p,String key){return l.getBlockEntity(p).getPersistentData().getString(key);}
 public static double''')
S[B+'bread.procedures.RackVsLaunch']=S[B+'bread.procedures.RackVsLaunch'].replace('public static double', '''public static net.minecraft.world.phys.Vec3 seekerBoresight(Object w,double x,double y,double z){return new net.minecraft.world.phys.Vec3(0,0,1);}
 public static RackLaunchSpawn resolveAlongFacing(Object w,double x,double y,double z){return resolveSeat(w,x,y,z,0);}
 public static void copyVlsCellTarget(net.minecraft.world.entity.Entity e,net.minecraft.world.level.LevelAccessor w,net.minecraft.core.BlockPos p){e.getPersistentData().putLong("target_ship",999);}
 public static double''')
S[B+'AamDropSafe']=S[B+'AamDropSafe'].replace('public static void markFromRack','public static void setLaunchDir(Object...a){}public static void markFromRackSeat(Object...a){}public static void markFromRack')
S[B+'network.RackFlightSoundPacket']='public class RackFlightSoundPacket {public static void play(Object...a){}}'
S[B+'munition.MunitionLoad']=S[B+'munition.MunitionLoad'].replace('public static boolean', '''public static int fuel=100;public static int vlsFuelPct(Object w,Object p){return fuel;}
 public static boolean''',1)
S[B+'munition.VlsFlight']='''public class VlsFlight {
 public static boolean prepare(net.minecraft.world.entity.Entity e,Object w,Object p){e.getPersistentData().putBoolean("prepared",true);return true;}
 public static void leaveTube(net.minecraft.world.entity.Entity e,Object launch){e.getPersistentData().putBoolean("leftTube",true);}}'''

TEST='''package com.yourname.radaraddon.crew;
import com.yourname.radaraddon.*;import com.yourname.radaraddon.bread.cannon.*;import com.yourname.radaraddon.bread.procedures.*;
import com.yourname.radaraddon.bread.init.*;import com.yourname.radaraddon.guidance.*;import com.yourname.radaraddon.guidance.aam.*;
import com.yourname.radaraddon.crew.backend.*;import net.minecraft.core.*;import net.minecraft.server.level.*;
import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
public class RackRadarNativeTest {
 static int checks;static void ok(boolean v,String why){checks++;if(!v)throw new AssertionError(why);}
 public static void main(String[] args){
  var l=RackRadarTest.l;var p=RackRadarTest.p;var op=RackRadarTest.op;CrewGun.operator=op;l.ships.put(p,1L);RackRadarTest.lock(202);
  var rack=new CrewRackTarget(l,1L,null,p);
  for(int kind:new int[]{14,17,20,83,87,12}) for(int outcome=0;outcome<3;outcome++){
   var block=switch(kind){
    case 17 -> MianbaosModernwarfareModBlocks.FAR_MISSILE_2RACK.get();
    case 20,83 -> MianbaosModernwarfareModBlocks.MEDIUM_MISSILE_RACK.get();
    case 87 -> MianbaosModernwarfareModBlocks.MEDIUM_RADAR_D_RACK.get();
    default -> new Block(true,true);
   };
   var state=new BlockState(block,1);state.kind=(byte)kind;
   l.states.put(p,state);var be=new BlockEntity(p,state);l.cells.put(p,be);be.getPersistentData().putBoolean("锁定模式",true);be.getPersistentData().putString("频道","source-channel");
   l.admit=outcome!=1;l.powered=outcome!=2;int calls=WeaponAssignment.calls,adds=l.adds;
   l.callback=()->{var e=l.last;var data=e.getPersistentData();ok(data.getLong("target_ship")==202&&WeaponAssignment.calls==calls,"crew target before original Join");
    if(kind==12)ok(data.getBoolean("prepared")&&!data.getBoolean("leftTube")&&AamKind.fromEntity(e)==AamKind.VLS_SAM,"VLS original preparation before admission");
    else{
     ok(data.getString("频道").equals("source-channel")&&data.getBoolean("锁定模式"),"exact channel before Join");
     var expected=switch(kind){
      case 20 -> AamKind.SARH_FOX1;
      case 83 -> AamKind.ARH_FOX3_MED;
      case 87 -> AamKind.ARH_FOX3_MED_2;
      default -> AamKind.ARH_FOX3_FAR;
     };
     ok(AamKind.fromEntity(e)==expected,"native actual AAM profile "+kind);
     if(kind==20||kind==83||kind==87)ok(expected.name().equals(data.getString(AamKind.NBT_KIND)),"physical tag before Join "+kind);
     if(kind==83||kind==87)ok(data.getBoolean("imported"),"native imported factory preserved");
    }};
   LaserPodRackScan.route=(world,pos)->{if(kind==12)Groundmissile3goProcedure.execute(world,pos.getX(),pos.getY(),pos.getZ());else if(kind==20||kind==83||kind==87)Missile2rackgoProcedure.execute(world,pos.getX(),pos.getY(),pos.getZ());else FarMissile1rackgoProcedure.execute(world,pos.getX(),pos.getY(),pos.getZ());return true;};
   boolean fired=rack.fire(op,()->RackNativeFire.fire(l,p,op));ok(fired==(outcome==0),"native receipt "+kind+"/"+outcome);
   ok(RackNativeFire.rounds(l,p)==(outcome==0?0:1),"only successful launch consumes original rack");
   ok(WeaponAssignment.calls==calls+(outcome==0?1:0),"only accepted native projectile assigned");
   if(outcome==2)ok(l.adds==adds,"off radar never calls native world");
   else if(kind==12)ok(l.last.getPersistentData().getBoolean("leftTube")==fired,"leaveTube only after native acceptance");
  }
  l.admit=true;l.powered=true;l.callback=null;
  var state=new BlockState(new Block(true,true),1);state.kind=12;l.states.put(p,state);l.cells.put(p,new BlockEntity(p,state));com.yourname.radaraddon.munition.MunitionLoad.fuel=0;int adds=l.adds;
  ok(!rack.fire(op,()->RackNativeFire.fire(l,p,op))&&RackNativeFire.rounds(l,p)==1&&l.adds==adds,"original VLS fuel gate preserved");
  System.out.println("PASS "+checks+" original medium/far/VLS launch and radar receipt checks (registry/physics/world boundaries)");
 }
}'''

if __name__=='__main__':
    from test_crew_rack_radar import TEST as SHARED
    # The packet-only constructor is bound to the legacy type. Both active rounds must use the typed factory.
    registry=(ROOT/'bread/init/MianbaosModernwarfareModEntities.java').read_text(encoding='utf-8')
    for key in ('medium_radar_a','medium_radar_d_missile'):
        entry=registry.split('register("'+key+'",',1)[1].split(';',1)[0]
        assert 'of(Missile2tansheEntity::new' in entry and 'setCustomClientFactory' not in entry,key
    files={**BASE_FILES,'RackRadarTest':SHARED,'RackRadarNativeTest':TEST,
           'FleetRackKinds':(ROOT/'fleet/FleetRackKinds.java').read_text(encoding='utf-8'),
           'MediumAamSource':(ROOT/'guidance/aam/MediumAamSource.java').read_text(encoding='utf-8')}
    for name in ['FarMissile1rackgoProcedure','Missile2rackgoProcedure','Groundmissile3goProcedure']:
        files[name]=(ROOT/('bread/procedures/'+name+'.java')).read_text(encoding='utf-8')
    run(files,S,B+'crew.RackRadarNativeTest',[
      ('Missile2rackgoProcedure','AamKind.fromEntity(_entityToSpawn).tag(_entityToSpawn);','AamKind.SARH_FOX1.tag(_entityToSpawn);'),
      ('Missile2rackgoProcedure','_entityToSpawn.getPersistentData().putString','new Missile2tansheEntity(MianbaosModernwarfareModEntities.MISSILE_2TANSHE.get(), projectileLevel).getPersistentData().putString'),
      ('FarMissile1rackgoProcedure','if (!com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn)) return;','com.yourname.radaraddon.bread.cannon.RackNativeFire.add(projectileLevel, BlockPos.containing(x, y, z), _entityToSpawn);'),
    ])
