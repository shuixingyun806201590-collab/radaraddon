"""Execute production reload, state-swap and multiblock methods against a deterministic fake world.
The harness substitutes Minecraft services, not the methods under test. No Minecraft GUI claim.
"""
from pathlib import Path
import subprocess,re
ROOT=Path(__file__).resolve().parents[2]
J=ROOT/'src/main/java/com/yourname/radaraddon'
def method(file,signature):
    s=(J/file).read_text(encoding='utf-8');a=s.index(signature);b=s.index('{',a);depth=1;i=b+1
    while depth:
        depth+=(s[i]=='{')-(s[i]=='}');i+=1
    return s[a:i].replace('@Nullable ','')
def main():
    reload=method('bread/cannon/RackLoadMap.java','public static boolean tryPlayerReload(LevelAccessor world, BlockPos pos, @Nullable Player player, InteractionHand hand)')
    reload=reload.replace('com.yourname.radaraddon.munition.MunitionLoad','MunitionLoad').replace('com.yourname.radaraddon.vs2.VsPhysics','VsPhysics')
    swap=method('bread/cannon/RackStateSwap.java','public static void setKeepingData(')
    load=method('munitions/kg/KgDrop.java','public static BlockState nextLoaded(')
    footprint=method('munitions/kg/KgBayBlock.java','public static BlockPos[] footprint(')
    anchor=method('munitions/kg/KgBayPartBlock.java','public static BlockPos anchor(')
    structure=(J/'munitions/kg/KgBayStructure.java').read_text(encoding='utf-8')
    structure=structure[structure.index('public final class'):].replace('public final class','static final class',1).replace('com.yourname.radaraddon.vs2.VsPhysics','VsPhysics')
    source=r'''import java.util.*;
public class BayProbe {
 static int checks;
 static void check(boolean b,String message){checks++;if(!b)throw new AssertionError(message);}
 enum InteractionHand {MAIN_HAND,OFF_HAND}
 enum KgBombType {KG110,KG240,KG540,KG870,FIRE250,FIRE500,FIRE1000,CLUSTER250,CLUSTER500,CLUSTER1000}
 enum Direction {NORTH,EAST,SOUTH,WEST;
  Direction getClockWise(){return values()[(ordinal()+1)%4];} Direction getOpposite(){return values()[(ordinal()+2)%4];}}
 record BlockPos(int x,int y,int z){
  BlockPos above(int n){return new BlockPos(x,y+n,z);} BlockPos below(int n){return above(-n);}
  BlockPos relative(Direction d,int n){return switch(d){case NORTH->new BlockPos(x,y,z-n);case EAST->new BlockPos(x+n,y,z);case SOUTH->new BlockPos(x,y,z+n);case WEST->new BlockPos(x-n,y,z);};}
  int getX(){return x;}int getY(){return y;}int getZ(){return z;}}
 static class Prop<T>{}
 static class Block { boolean air;Block(){}Block(boolean air){this.air=air;}BlockState defaultBlockState(){return new BlockState(this);}}
 static class BlockState {
  Block b;Map<Prop<?>,Object> values=new HashMap<>();BlockState(Block b){this.b=b;}
  Block getBlock(){return b;}boolean canBeReplaced(){return b.air;}
  @SuppressWarnings("unchecked") <T>T getValue(Prop<T> p){return (T)values.get(p);}
  <T>BlockState setValue(Prop<T> p,T v){BlockState s=new BlockState(b);s.values.putAll(values);s.values.put(p,v);return s;}
  public boolean equals(Object o){return o instanceof BlockState s&&s.b==b&&s.values.equals(values);}public int hashCode(){return values.hashCode();}}
 static class KgBayBlock extends Block {
  static final int CAPACITY=6;static final Prop<Integer> AMMO=new Prop<>();static final Prop<KgBombType>BOMB_TYPE=new Prop<>();static final Prop<Direction>FACING=new Prop<>();
  FOOTPRINT
 }
 static class KgBayPartBlock extends Block {static final Prop<Integer>PART=new Prop<>();ANCHOR}
 static class KgRackBlock extends Block {}
 static class KgLoadedRackBlock extends KgRackBlock {}
 record Ref<T>(T value){T get(){return value;}}
 static class KgBombRegistry {static KgBombType itemType(Item i){return i instanceof KgBombItem b?b.type:null;}static final Ref<Block>BAY_PART=new Ref<>(new KgBayPartBlock());static Map<KgBombType,Ref<Block>>LOADED=new EnumMap<>(KgBombType.class);static{for(var t:KgBombType.values())LOADED.put(t,new Ref<>(new KgLoadedRackBlock()));}}
 static class Item {}
 static class KgBombItem extends Item {KgBombType type;KgBombItem(KgBombType t){type=t;}}
 static class ItemStack {Item item;int count;ItemStack(Item i,int n){item=i;count=n;}Item getItem(){return item;}boolean isEmpty(){return count==0;}void shrink(int n){count-=n;}}
 static class Abilities {boolean instabuild;}
 static class Player {Abilities abilities=new Abilities();ItemStack main,off;Player(KgBombType t){main=new ItemStack(new KgBombItem(t),16);off=new ItemStack(new Item(),0);}ItemStack getItemInHand(InteractionHand h){return h==InteractionHand.MAIN_HAND?main:off;}Abilities getAbilities(){return abilities;}}
 static class KgBayBlockEntity extends BlockEntity {boolean reserving;}
 static class CompoundTag {}
 static class BlockEntity {boolean removed;CompoundTag tag=new CompoundTag();CompoundTag saveWithFullMetadata(){return tag;}void setRemoved(){removed=true;}void load(CompoundTag t){tag=t;}void setChanged(){}}
 interface LevelAccessor {BlockState getBlockState(BlockPos p);boolean setBlock(BlockPos p,BlockState s,int flags);BlockEntity getBlockEntity(BlockPos p);}
 static final Block AIR=new Block(true);
 static class Level implements LevelAccessor {
  Map<BlockPos,BlockState> blocks=new HashMap<>();Map<BlockPos,BlockEntity>bes=new HashMap<>();boolean client,live=true;int sets;BlockPos fail,unloaded;
  public BlockState getBlockState(BlockPos p){return blocks.getOrDefault(p,AIR.defaultBlockState());}
  public BlockEntity getBlockEntity(BlockPos p){return bes.get(p);}
  public boolean setBlock(BlockPos p,BlockState s,int flags){if(p.equals(fail))return false;sets++;blocks.put(p,s);return true;}
  boolean isClientSide(){return client;}boolean hasChunkAt(BlockPos p){return !p.equals(unloaded);}boolean isOutsideBuildHeight(BlockPos p){return p.y()<0||p.y()>319;}
  Border getWorldBorder(){return new Border();}void removeBlock(BlockPos p,boolean moving){blocks.remove(p);}
  void playSound(Object a,BlockPos b,Object c,Object d,float e,float f){}void playLocalSound(double a,double b,double c,Object d,Object e,float f,float g,boolean h){}
 }
 static class Border{boolean isWithinBounds(BlockPos p){return Math.abs(p.x())<10000;}}
 static class VsPhysics{static boolean isLiveLevel(Level l){return l.live;}}
 static class SoundSource{static Object BLOCKS=new Object();}record ResourceLocation(String s){}
 static class Registry{Object getValue(ResourceLocation p){return new Object();}}
 static class ForgeRegistries{static Registry SOUND_EVENTS=new Registry();}
 static class RocketpodOps{static boolean isRocketAmmo(ItemStack s){return false;}}
 static class MunitionLoad{static void onInserted(LevelAccessor l,BlockPos p){}}
 static class Logger{void warn(String s,Object...a){}}
 static class MianbaosModernwarfareMod{static Logger LOGGER=new Logger();}
 static class MountableWeaponRack{static BlockState copyFacing(BlockState a,BlockState b){return b.setValue(KgBayBlock.FACING,a.getValue(KgBayBlock.FACING));}}
 static class RackStateSwap{SWAP}
 static class RackLoadMap{LOAD RELOAD}
 STRUCTURE
 static BlockState bay(KgBombType t,int n,Direction d){return new KgBayBlock().defaultBlockState().setValue(KgBayBlock.AMMO,n).setValue(KgBayBlock.BOMB_TYPE,t).setValue(KgBayBlock.FACING,d);}
 public static void main(String[]args){
  BlockPos p=new BlockPos(10,20,30);
  for(var t:KgBombType.values())for(var hand:InteractionHand.values()){
   Level w=new Level();BlockState s=bay(KgBombType.KG110,0,Direction.NORTH);w.blocks.put(p,s);BlockEntity be=new BlockEntity();w.bes.put(p,be);Player user=new Player(t);
   if(hand==InteractionHand.OFF_HAND){user.off=user.main;user.main=new ItemStack(new Item(),0);}
   for(int n=1;n<=6;n++){check(RackLoadMap.tryPlayerReload(w,p,user,hand),"load "+t+hand+n);check(w.getBlockState(p).getValue(KgBayBlock.AMMO)==n,"count");check(w.getBlockState(p).getValue(KgBayBlock.BOMB_TYPE)==t,"chosen type");check(!be.removed,"BE remains live");}
   check(user.getItemInHand(hand).count==10,"consume exactly six");check(!RackLoadMap.tryPlayerReload(w,p,user,hand),"full");check(user.getItemInHand(hand).count==10,"full no loss");
   BlockState partial=w.getBlockState(p).setValue(KgBayBlock.AMMO,1);w.blocks.put(p,partial);Player other=new Player(KgBombType.values()[(t.ordinal()+1)%KgBombType.values().length]);check(!RackLoadMap.tryPlayerReload(w,p,other,InteractionHand.MAIN_HAND),"mixed rejected");
   w.blocks.put(p,partial.setValue(KgBayBlock.AMMO,0));check(RackLoadMap.tryPlayerReload(w,p,other,InteractionHand.MAIN_HAND),"empty switches type");
   w.client=true;int sets=w.sets,count=other.main.count;check(RackLoadMap.tryPlayerReload(w,p,other,InteractionHand.MAIN_HAND),"client predicts");check(w.sets==sets&&other.main.count==count,"client no mutation");
   w.client=false;w.fail=p;check(!RackLoadMap.tryPlayerReload(w,p,other,InteractionHand.MAIN_HAND),"failed set");check(other.main.count==count,"failed set no consume");
   w.fail=null;other.abilities.instabuild=true;check(RackLoadMap.tryPlayerReload(w,p,other,InteractionHand.MAIN_HAND),"creative load");check(other.main.count==count,"creative no consume");
   RackStateSwap.setKeepingData(w,p,w.getBlockState(p).setValue(KgBayBlock.AMMO,0));check(w.getBlockEntity(p)==be&&!be.removed,"same-state swap retains BE");
  }
  for(var face:Direction.values()){
   Level w=new Level();BlockState core=bay(KgBombType.KG870,6,face);w.blocks.put(p,core);BlockPos[] cells=KgBayBlock.footprint(p,face);
   check(cells.length==120&&new HashSet<>(Arrays.asList(cells)).size()==120,"120 unique cells");
   check(KgBayStructure.ensure(w,p,core),"reserve");check(w.blocks.size()==120,"all occupied");int sets=w.sets;
   check(KgBayStructure.ensure(w,p,core)&&sets==w.sets,"idempotent");
   for(int i=1;i<120;i++)check(KgBayPartBlock.anchor(cells[i],w.getBlockState(cells[i])).equals(p),"proxy resolves core");
   Block foreign=new Block();w.blocks.put(cells[119],foreign.defaultBlockState());KgBayStructure.removeParts(w,p,core);check(w.blocks.size()==2&&w.getBlockState(cells[119]).getBlock()==foreign,"cleanup preserves foreign");
   check(!KgBayStructure.ensure(w,p,core),"blocked reservation");check(w.blocks.size()==2,"blocked no writes");w.blocks.remove(cells[119]);w.unloaded=cells[80];check(!KgBayStructure.ensure(w,p,core),"unloaded refused");check(w.blocks.size()==1,"no chunk write");
   w.unloaded=null;w.fail=cells[50];check(!KgBayStructure.ensure(w,p,core),"partial failure");check(w.blocks.values().stream().filter(q->q.getBlock() instanceof KgBayPartBlock).count()==0,"rollback parts");
   w.fail=null;w.live=false;check(!KgBayStructure.ensure(w,p,core),"fake level refused");
  }
  System.out.println("PASS production Java methods: "+checks+" assertions");
 }
}'''
    for key,value in [('FOOTPRINT',footprint),('ANCHOR',anchor),('SWAP',swap),('LOAD',load),('RELOAD',reload),('STRUCTURE',structure)]:source=re.sub(r"\b"+key+r"\b", lambda m:value, source)
    out=ROOT/'build/kg-bay-probe';out.mkdir(parents=True,exist_ok=True);(out/'BayProbe.java').write_text(source,encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(out),str(out/'BayProbe.java')],check=True)
    subprocess.run(['java','-cp',str(out),'BayProbe'],check=True)
if __name__=='__main__':main()
