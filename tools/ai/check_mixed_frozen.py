"""Run production bake/finish control flow with synthetic Forge layers and counted buffers."""
from pathlib import Path
import subprocess, tempfile
p=Path("src/main/java/com/yourname/radaraddon/ai/ground/debris/client/FrozenBlockMesh.java")
s=p.read_text(encoding="utf8")
src="""import java.util.*;
import java.nio.*;
""" + s[s.index("final class FrozenBlockMesh"):s.index("    private final class Capture")] + """
    private final class Capture { Capture(Object model){} }
""" + s[s.index("    private int cursor;"):s.index("    void draw(")] + """
    static FrozenBlockMesh bake(TurretDebrisRenderPart data) {
        if(data.cells.size()>4096)return null;
        var mesh=new FrozenBlockMesh();
        while(!mesh.captureSlice(data,Long.MAX_VALUE)) {}
        return mesh.complete()?mesh:null;
    }
    static void check(boolean ok) {if(!ok)throw new AssertionError();}
    public static void main(String[] args){
        var a=RenderType.solid();var b=RenderType.translucent();var c=RenderType.cutout();
        var d=new TurretDebrisRenderPart();
        d.add(false,a,b);d.add(true,b,c);d.add(false,c,new RenderType());d.add(true,a);d.add(false,b);
        var m=bake(d);
        check(m.cachedCells==4 && m.vertices==24 && m.sortedVertices==12);
        check(m.live.size()==3 && m.uncached.size()==1 && m.uncached.contains(d.cells.get(2)));
        check(m.batches.size()==2 && m.batches.get(0).gpu()==null && m.batches.get(1).gpu()!=null);
        check(m.batches.get(0).vertices().ids.equals(List.of(0,1,4)));
        check(m.batches.get(1).vertices().ids.equals(List.of(0,1,3)));
        var slow=new TurretDebrisRenderPart();
        for(int i=0;i<33;i++)slow.add(false,a,b);
        var slicing=new FrozenBlockMesh();
        check(!slicing.captureSlice(slow,0)&&slicing.vertices==0);
        check(!slicing.captureSlice(slow,Long.MAX_VALUE)&&slicing.cachedCells==16);
        check(!capturing&&!opaque.building()&&!sorted.building()&&BufferBuilder.outstanding==0);
        check(!slicing.captureSlice(slow,Long.MAX_VALUE)&&slicing.cachedCells==32);
        check(slicing.captureSlice(slow,Long.MAX_VALUE)&&slicing.cachedCells==33);
        check(slicing.complete()&&slicing.sortedVertices==132&&slicing.vertices==264);
        var bad=new TurretDebrisRenderPart();bad.add(false,a,b);bad.add(false,new RenderType());
        Minecraft.fail=true;
        try{bake(bad);throw new AssertionError();}catch(IllegalStateException expected){}
        check(!capturing && !opaque.building() && !sorted.building());
        Minecraft.fail=false;
        check(bake(bad).vertices==8);
        var empty=new TurretDebrisRenderPart();
        empty.add(false,new RenderType());
        check(bake(empty)==null);
        var large=new TurretDebrisRenderPart();
        for(int i=0;i<4097;i++)large.add(false,a);
        check(bake(large)==null);
        check(BufferBuilder.outstanding==0);
        System.out.println("Mixed layers, ordering, unsupported cells, live entities, error cleanup and bounds passed");
    }
}
class TextureAtlasSprite{}
class ModelData{}
class RenderShape{ static int MODEL=1; }
class OverlayTexture{static int NO_OVERLAY;}
class RandomSource {static int create(long x){return 0;}}
class DefaultVertexFormat {static int NEW_ENTITY=36;}
class VertexFormat {static class Mode{static int QUADS=7;}}
class RenderType {
 static RenderType a=new RenderType(),b=new RenderType(),c=new RenderType(),d=new RenderType();
 static RenderType solid(){return a;} static RenderType cutout(){return b;}
 static RenderType cutoutMipped(){return c;} static RenderType translucent(){return d;}
 int format(){return 36;} int mode(){return 7;}
}
class RenderTypeHelper{static RenderType getEntityRenderType(RenderType r,boolean b){return r;}}
class PoseStack{void pushPose(){} void popPose(){} void translate(int a,int b,int c){} int last(){return 0;}}
record Pos(int getX,int getY,int getZ){}
record BlockState(int id,List<RenderType> layers){
 int getRenderShape(){return 1;}
 List<RenderType> getRenderTypes(Object s,int rng,Object data){return layers;}
}
record TurretDebrisCell(Pos pos,BlockState state){}
class TurretDebrisRenderPart{
 TurretDebrisRenderPart part=this;
 List<TurretDebrisCell> cells=new ArrayList<>();
 Set<Pos> failed=new HashSet<>();
 Map<Pos,ModelData> models=new HashMap<>(),entities=new HashMap<>();
 List<TurretDebrisCell> cells(){return cells;}
 void add(boolean live,RenderType... types){
   int id=cells.size();var pos=new Pos(id,0,0);
   cells.add(new TurretDebrisCell(pos,new BlockState(id,List.of(types))));
   models.put(pos,new ModelData());if(live)entities.put(pos,new ModelData());
 }
}
class Minecraft {
 static boolean fail;
 static Minecraft getInstance(){return new Minecraft();}
 Minecraft getBlockRenderer(){return this;} Minecraft getBlockColors(){return this;}
 int getColor(Object... x){return 0;} Minecraft getModelRenderer(){return this;}
 BlockState getBlockModel(BlockState s){return s;}
 void renderModel(int pose,BufferBuilder buf,BlockState s,Object... args){
   buf.ids.add(s.id());if(fail && args[args.length-1]==RenderType.translucent())throw new IllegalStateException();
 }
}
class BufferBuilder{
 static int outstanding;
 List<Integer> ids;
 BufferBuilder(int size){}
 void begin(int mode,int format){if(building())throw new AssertionError();ids=new ArrayList<>();}
 boolean building(){return ids!=null;}
 BufferBuilder endOrDiscardIfEmpty(){var b=new BufferBuilder(0);b.ids=ids;ids=null;if(b.ids.isEmpty())return null;outstanding++;return b;}
 List<Integer> vertexBuffer(){return ids;}void release(){outstanding--;}
}
class FrozenVertices{
 static int STRIDE=36;
 List<Integer> ids;
 FrozenVertices(List<Integer> a){ids=a;}int count(){return 4*ids.size();}
}
class FrozenBlockGpu{
 static boolean available(int n){return true;}
 static FrozenBlockGpu upload(FrozenVertices v,BufferBuilder b){b.release();return new FrozenBlockGpu();}
}
"""
with tempfile.TemporaryDirectory() as tmp:
    f=Path(tmp)/"FrozenBlockMesh.java"
    f.write_text(src,encoding="utf8")
    subprocess.run(["java",str(f)],check=True)
