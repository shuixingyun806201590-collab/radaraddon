"""Compile full real JDAM single/mixed rack procedures; canceled admission must preserve stock."""
from pathlib import Path
import subprocess,tempfile
from test_ds_learning_b2_link import JAVA,SRC,ROOT
P='com/yourname/radaraddon/'
S={}
def stub(path,body):
 pkg,_=path.rsplit('/',1);S[path+'.java']='package '+pkg.replace('/','.')+'; '+body
stub('net/minecraft/core/BlockPos','public record BlockPos(int x,int y,int z){public static BlockPos containing(double x,double y,double z){return new BlockPos((int)x,(int)y,(int)z);}}')
stub('net/minecraft/world/level/LevelAccessor','public interface LevelAccessor {net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p);boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags);}')
stub('net/minecraft/world/level/Level',"""public class Level implements LevelAccessor {
 public net.minecraft.world.level.block.state.BlockState state;public boolean live=true;public int writes;
 public boolean isClientSide(){return false;}public net.minecraft.world.level.block.state.BlockState getBlockState(net.minecraft.core.BlockPos p){return state;}
 public boolean setBlock(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s,int flags){state=s;writes++;return true;}
 public void playSound(Object o,net.minecraft.core.BlockPos p,Object s,Object source,float a,float b){}
 public void playLocalSound(double x,double y,double z,Object s,Object source,float a,float b,boolean q){}
}""")
stub('net/minecraft/server/level/ServerLevel','public class ServerLevel extends net.minecraft.world.level.Level {public boolean admit=true;public int emitted;public boolean addFreshEntity(net.minecraft.world.entity.projectile.Projectile p){if(!admit)return false;emitted++;return true;}}')
stub('net/minecraft/world/entity/projectile/Projectile','public class Projectile {public void setPos(double x,double y,double z){}}')
stub('net/minecraft/world/entity/projectile/AbstractArrow','public class AbstractArrow extends Projectile {}')
stub('net/minecraft/world/level/block/state/properties/Property','public class Property<T extends Comparable<T>> {public String getName(){return "";}}')
stub('net/minecraft/world/level/block/state/BlockState',"""public class BlockState {
 private final com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.Block b;
 public BlockState(com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.Block b){this.b=b;}
 public com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks.Block getBlock(){return b;}
 public java.util.Map<net.minecraft.world.level.block.state.properties.Property<?>,Comparable<?>> getValues(){return java.util.Map.of();}
 public Comparable getValue(net.minecraft.world.level.block.state.properties.Property p){return null;}public BlockState setValue(net.minecraft.world.level.block.state.properties.Property p,Comparable v){return this;}
}""")
stub(P+'bread/init/MianbaosModernwarfareModBlocks',"""public class MianbaosModernwarfareModBlocks {
 public static class Block {public final int stock;public Block(int n){stock=n;}public Block get(){return this;}public net.minecraft.world.level.block.state.BlockState defaultBlockState(){return new net.minecraft.world.level.block.state.BlockState(this);}
 public Block getStateDefinition(){return this;}public net.minecraft.world.level.block.state.properties.Property getProperty(String s){return null;}}
 public static final Block RACK=new Block(0),MIXEDBOMBRACK=new Block(0),MIXEDJDAMRACK_3=new Block(3),MIXEDJDAMRACK_2=new Block(2),MIXEDJDAMRACK_1=new Block(1);
}""")
stub(P+'bread/init/MianbaosModernwarfareModEntities','public class MianbaosModernwarfareModEntities {public static final Value JDAM_1TANSHE=new Value();public static class Value {public Object get(){return null;}}}')
stub(P+'bread/entity/Jdam1tansheEntity','public class Jdam1tansheEntity extends net.minecraft.world.entity.projectile.Projectile {public Jdam1tansheEntity(Object t,net.minecraft.server.level.ServerLevel l){}}')
stub(P+'bread/procedures/McreatorArrow','public class McreatorArrow {public static net.minecraft.world.entity.projectile.Projectile of(net.minecraft.world.entity.projectile.Projectile p,int a,int b){return p;}}')
stub(P+'bread/procedures/RackLaunchSpawn','public record RackLaunchSpawn(double x,double y,double z) {}')
stub(P+'bread/procedures/RackVsLaunch','public class RackVsLaunch {public static RackLaunchSpawn resolveBombDrop(net.minecraft.world.level.LevelAccessor l,double x,double y,double z){return new RackLaunchSpawn(x,y,z);}public static void tagBombDrop(net.minecraft.world.entity.projectile.Projectile p,net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos b,RackLaunchSpawn s){}}')
stub(P+'vs2/VS2ReflectionHelper','public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.server.level.ServerLevel l){return l.live;}}')
stub('net/minecraft/resources/ResourceLocation','public record ResourceLocation(String value) {}')
stub('net/minecraftforge/registries/ForgeRegistries','public class ForgeRegistries {public static final ForgeRegistries SOUND_EVENTS=new ForgeRegistries();public Object getValue(Object o){return null;}}')
stub('net/minecraft/sounds/SoundSource','public enum SoundSource {BLOCKS}')
for path in ['net/minecraft/world/phys/Vec3','net/minecraft/world/phys/Vec2','net/minecraft/network/chat/Component','net/minecraft/commands/CommandSourceStack','net/minecraft/commands/CommandSource']:
 stub(path,'public class '+path.rsplit('/',1)[1]+' {}')
H="""
import com.yourname.radaraddon.bread.procedures.*;import com.yourname.radaraddon.bread.init.MianbaosModernwarfareModBlocks;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.level.Level;
public class RackTransactionProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[]a){
  ServerLevel l=new ServerLevel();l.state=MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_1.defaultBlockState();l.admit=false;
  Jdam1rackgoProcedure.execute(l,0,0,0);ck(l.state.getBlock().stock==1&&l.emitted==0&&l.writes==0,"canceled JDAM admission must retain physical rack");
  l.admit=true;Jdam1rackgoProcedure.execute(l,0,0,0);ck(l.state.getBlock().stock==0&&l.emitted==1,"successful JDAM consumes once");
  l.state=MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.defaultBlockState();l.admit=false;
  MixedjdamrackfireProcedure.execute(l,0,0,0);ck(l.state.getBlock().stock==3&&l.emitted==1,"mixed rack rejection preserves all three");
  l.admit=true;MixedjdamrackfireProcedure.execute(l,0,0,0);ck(l.state.getBlock().stock==2&&l.emitted==2,"mixed rack admits and decrements exactly one");
  l.live=false;MixedjdamrackfireProcedure.execute(l,0,0,0);ck(l.state.getBlock().stock==2&&l.emitted==2,"FakeLevel cannot mutate stock");
  Level client=new Level();client.state=MianbaosModernwarfareModBlocks.MIXEDJDAMRACK_3.defaultBlockState();MixedjdamrackfireProcedure.execute(client,0,0,0);ck(client.writes==0,"non-server call cannot decrement rack");
  System.out.println("PASS "+n+" real rack transaction assertions");
 }
}"""
def run(old=False):
 files=dict(S)
 for name in ['Jdam1rackgoProcedure','MixedjdamrackfireProcedure']:
  rel='bread/procedures/'+name+'.java';files[P+rel]=(SRC/rel).read_text(encoding='utf-8') if not old else subprocess.check_output(['git','show','e7dd2a0e:src/main/java/'+P+rel],cwd=ROOT).decode('utf-8')
 files['RackTransactionProbe.java']=H
 with tempfile.TemporaryDirectory(prefix='rack-transaction-') as d:
  paths=[]
  for name,body in files.items():
   p=Path(d)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
  c=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',d,*paths],capture_output=True,text=True)
  if c.returncode:raise RuntimeError(c.stderr)
  r=subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',d,'RackTransactionProbe'],capture_output=True,text=True);return r.returncode,r.stdout+r.stderr
if __name__=='__main__':
 code,msg=run();print(msg,end='')
 if code:raise SystemExit(code)
 code,msg=run(True)
 if not code or 'canceled JDAM admission must retain physical rack' not in msg:raise AssertionError(msg)
 print('EXPECTED OLD-CODE FAILURE: '+msg.splitlines()[0])
