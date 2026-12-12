"""Exercise the production branch and NoiseChunk map handler using explicit boundary fixtures."""
from pathlib import Path
import tempfile, sys
ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0,str(ROOT/'tools/ai/airborne_reliability_regression'))
from contact_adapter_probe import java_block
from track_probe import compile_probe, run
src = ROOT/'src/main/java/com/yourname/radaraddon'
density = (src/'worldgen/continent/ContinentRegionDensity.java').read_text(encoding='utf8')
hook = (src/'mixin/MixinNoiseChunkWrapped.java').read_text(encoding='utf8')
java = r"""
import java.util.*;
import java.util.function.*;
class RegionProbe {
 static int distances, hashes, factories;
 static final double MARKER_MARGIN=32;
 static class ContinentRegion {static double OUTER=240,INNER=64;}
 static class TerrainWorldScope implements AutoCloseable {public void close(){}}
 static class TerrainWorldSnapshot {static Object active;static Object bound(){return active;}}
 static class ContinentTransitionSampler {
  boolean stale;
  void requireCurrent(){if(stale)throw new IllegalStateException();}
  TerrainWorldScope bind(){requireCurrent();return null;}
  ContinentTransitionSampler snapshot(){return this;}
  ContinentTransitionSampler table(){return this;}
  double distance(int x,int z){distances++;return x+z;}
 }
 interface FunctionContext {int blockX();int blockZ();}
 interface ContextProvider {
  FunctionContext forIndex(int i);
  default void fillAllDirectly(double[] vals,DensityFunction f){for(int i=0;i<vals.length;i++)vals[i]=f.compute(forIndex(i));}
 }
 interface Visitor {DensityFunction apply(DensityFunction f);}
 interface DensityFunction {
  double compute(FunctionContext c);
  default void fillArray(double[] v,ContextProvider p){p.fillAllDirectly(v,this);}
  default DensityFunction mapAll(Visitor v){return v.apply(this);}
  default double minValue(){return -1;}
  default double maxValue(){return 1;}
  default KeyDispatchDataCodec<? extends DensityFunction> codec(){return null;}
 }
 static class KeyDispatchDataCodec<T>{static <T> KeyDispatchDataCodec<T> of(Object o){return null;}}
 static class MapCodec {static Object unit(Supplier<?> s){return null;}}
 static class Holder {record Direct<T>(T value){}}
 static class DensityFunctions {record HolderHolder(Object function){}}
 record Leaf(int number) implements DensityFunction {
  public int hashCode(){hashes++;return number;}
  public double compute(FunctionContext c){return number+c.blockX()*.25+c.blockZ();}
 }
 record Previous(DensityFunction argument,boolean inner,ContinentTransitionSampler sampler){}
 static class Column implements FunctionContext,ContextProvider {
  int i; int[] xs=new int[384],zs=new int[384];
  public int blockX(){return xs[i];} public int blockZ(){return zs[i];}
  public FunctionContext forIndex(int index){i=index;return this;}
 }
 __GATE__
 __WRAP__
 public static void main(String[] args){
  var s=new ContinentTransitionSampler();
  var c=new Column();var a=new double[384];var b=a.clone();var rand=new Random(1122);
  for(boolean inner:new boolean[]{true,false}){
   var leaf=new Leaf(72);var gate=new BranchGate(leaf,inner,s);
   var previous=new Previous(leaf,inner,s);
   int expected=previous.hashCode();hashes=0;
   for(int i=0;i<10000;i++)assert gate.hashCode()==expected;
   assert hashes==1;
   assert gate.equals(new BranchGate(new Leaf(72),inner,s));
   assert !gate.equals(new BranchGate(leaf,!inner,s));
   assert !gate.equals(new BranchGate(leaf,inner,new ContinentTransitionSampler()));
   for(int t=0;t<512;t++){
    for(int i=0;i<384;i++){c.xs[i]=t<384?t:rand.nextInt(400);c.zs[i]=t<384?0:rand.nextInt(64)-32;}
    distances=0;gate.fillArray(a,c);
    if(t<384)assert distances==1;
    c.fillAllDirectly(b,gate);assert Arrays.equals(a,b);
   }
   s.stale=true;
   try{gate.fillArray(a,c);throw new AssertionError();}catch(IllegalStateException ok){}
   s.stale=false;
  }
  RegionProbe probe=new RegionProbe();Map<Object,Object> cache=new HashMap<>();
  Function<Object,Object> factory=k->{factories++;return k;};
  Object direct=new DensityFunctions.HolderHolder(new Holder.Direct<>(new Leaf(1)));
  TerrainWorldSnapshot.active=s;hashes=0;
  assert probe.radaraddon$regionalWrap(cache,direct,factory)==direct;
  assert hashes==0 && cache.isEmpty() && factories==1;
  for(Object key:new Object[]{"marker",new DensityFunctions.HolderHolder(new Leaf(4)),direct}){
   if(key==direct)TerrainWorldSnapshot.active=null;
   for(int i=0;i<5;i++)assert probe.radaraddon$regionalWrap(cache,key,factory)==key;
  }
  assert cache.size()==3 && factories==4;
  System.out.println("PASS 393216 scalar vs batch values, 384 to 1 distance lookups per vertical column, 10000 to 1 leaf hashes per reused gate, stale world and cache semantics");
 }
}
"""
java=java.replace('__GATE__',java_block(density,'private static final class BranchGate')).replace('__WRAP__',java_block(hook,'private Object radaraddon$regionalWrap('))
with tempfile.TemporaryDirectory() as td:
    cp=compile_probe(Path(td)/'classes',[],{'RegionProbe':java})
    print(run(['java','-ea','-cp',str(cp),'RegionProbe']).stdout)

