"""Production material capture -> Copycat ModelData -> offline render entry, with Minecraft/GL boundary fakes.

Installed Copycats 2.2.1 / Copyfoxies 1.4.6 public API was inspected with javap; no third-party code is copied here.
This does not validate the actual mod's triangles, GL output, or visual fidelity in Minecraft.
"""
from pathlib import Path
import subprocess
import tempfile
from test_munition_terrain import java_tools

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java'
STUBS = {
 'net/minecraft/resources/ResourceLocation.java': '''package net.minecraft.resources;public record ResourceLocation(String value){public String getNamespace(){return value.split(":")[0];}public String getPath(){return value.split(":")[1];}}''',
 'net/minecraft/world/level/block/RenderShape.java': '''package net.minecraft.world.level.block;public enum RenderShape {MODEL,INVISIBLE,ENTITYBLOCK_ANIMATED}''',
 'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;import net.minecraft.world.level.block.state.BlockState;public class Block{public final String id;public Block(String i){id=i;}public BlockState defaultBlockState(){return new BlockState(this);}}''',
 'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;public class Blocks{public static final Block STONE=new Block("minecraft:stone");}''',
 'net/minecraft/world/level/block/state/properties/Property.java': '''package net.minecraft.world.level.block.state.properties;public class Property<T>{String name;public Property(String n){name=n;}public String getName(){return name;}}''',
 'net/minecraft/world/level/block/state/properties/BooleanProperty.java': '''package net.minecraft.world.level.block.state.properties;public class BooleanProperty extends Property<Boolean>{public BooleanProperty(String n){super(n);}}''',
 'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;import java.util.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.properties.*;public class BlockState{
 public Block block;public String encoded;public RenderShape shape=RenderShape.MODEL;public BlockState(Block b){block=b;encoded=b.id;}public Block getBlock(){return block;}public boolean isAir(){return block.id.equals("minecraft:air");}public RenderShape getRenderShape(){return shape;}public Collection<Property<?>> getProperties(){return List.of();}public <T>T getValue(Property<T> p){return null;}}''',
 'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;public class BlockEntity{}''',
 'net/minecraft/core/registries/BuiltInRegistries.java': '''package net.minecraft.core.registries;import net.minecraft.resources.ResourceLocation;import net.minecraft.world.level.block.Block;public class BuiltInRegistries{public static final Registry BLOCK=new Registry();public static class Registry{public Object asLookup(){return this;}public ResourceLocation getKey(Block b){return new ResourceLocation(b.id);}}}''',
 'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.BlockState;public class NbtUtils{public static String writeBlockState(BlockState s){return s.encoded;}public static BlockState readBlockState(Object lookup,String s){BlockState b=new BlockState(new Block(s.split("\\\\[")[0]));b.encoded=s;return b;}}''',
 'net/minecraft/nbt/TagParser.java': '''package net.minecraft.nbt;public class TagParser{public static String parseTag(String s){if(s.equals("BAD"))throw new IllegalArgumentException("broken state");return s;}}''',
 'net/minecraftforge/client/model/data/ModelProperty.java': '''package net.minecraftforge.client.model.data;public class ModelProperty<T>{}''',
 'net/minecraftforge/client/model/data/ModelData.java': '''package net.minecraftforge.client.model.data;import java.util.*;public class ModelData{public final Map<ModelProperty<?>,Object> values=new HashMap<>();public static final ModelData EMPTY=new ModelData();public static Builder builder(){return new Builder();}@SuppressWarnings("unchecked")public <T>T get(ModelProperty<T> p){return (T)values.get(p);}public static class Builder{ModelData d=new ModelData();public <T>Builder with(ModelProperty<T> p,T value){d.values.put(p,value);return this;}public ModelData build(){return d;}}}''',
 'com/simibubi/create/content/decoration/copycat/CopycatModel.java': '''package com.simibubi.create.content.decoration.copycat;import net.minecraftforge.client.model.data.*;import net.minecraft.world.level.block.state.BlockState;public class CopycatModel{public static final ModelProperty<BlockState> MATERIAL_PROPERTY=new ModelProperty<>();}''',
 'com/copycatsplus/copycats/foundation/copycat/model/forge/CopycatModelForge.java': '''package com.copycatsplus.copycats.foundation.copycat.model.forge;import java.util.*;import net.minecraftforge.client.model.data.*;import net.minecraft.world.level.block.state.BlockState;public class CopycatModelForge{public static final ModelProperty<BlockState> MATERIAL_PROPERTY=new ModelProperty<>();public static final ModelProperty<Map<String,BlockState>> MATERIALS_PROPERTY=new ModelProperty<>();}''',
 'com/copycatsplus/copycats/foundation/copycat/model/CopycatModelCore.java': '''package com.copycatsplus.copycats.foundation.copycat.model;public class CopycatModelCore{public static final String MATERIAL_KEY="material";}''',
 'com/copycatsplus/copycats/foundation/copycat/multistate/IMultiStateCopycatBlock.java': '''package com.copycatsplus.copycats.foundation.copycat.multistate;import java.util.*;import net.minecraft.world.level.block.state.BlockState;public interface IMultiStateCopycatBlock{Set<String> storageProperties();boolean partExists(BlockState state,String part);}''',
 'com/jozufozu/flywheel/core/model/ModelUtil.java': '''package com.jozufozu.flywheel.core.model;import net.minecraftforge.client.model.data.*;public class ModelUtil{public static final ModelProperty<Boolean> VIRTUAL_PROPERTY=new ModelProperty<>();public static final ModelData VIRTUAL_DATA=ModelData.builder().with(VIRTUAL_PROPERTY,true).build();}''',
 'com/mojang/blaze3d/vertex/PoseStack.java': '''package com.mojang.blaze3d.vertex;public class PoseStack{public Object last(){return this;}}''',
 'net/minecraft/client/renderer/RenderType.java': '''package net.minecraft.client.renderer;public class RenderType{}''',
 'net/minecraft/client/renderer/ItemBlockRenderTypes.java': '''package net.minecraft.client.renderer;import net.minecraft.world.level.block.state.BlockState;public class ItemBlockRenderTypes{public static RenderType getChunkRenderType(BlockState s){return new RenderType();}}''',
 'net/minecraft/client/renderer/MultiBufferSource.java': '''package net.minecraft.client.renderer;public interface MultiBufferSource{Object getBuffer(RenderType t);}''',
 'net/minecraft/client/renderer/texture/OverlayTexture.java': '''package net.minecraft.client.renderer.texture;public class OverlayTexture{public static final int NO_OVERLAY=0;}''',
 'net/minecraft/util/RandomSource.java': '''package net.minecraft.util;public class RandomSource{public static RandomSource create(long seed){return new RandomSource();}}''',
 'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;import java.util.*;import net.minecraftforge.client.model.data.*;import net.minecraft.client.renderer.*;import net.minecraft.world.level.block.state.BlockState;import net.minecraft.util.RandomSource;import com.mojang.blaze3d.vertex.PoseStack;
 public class Minecraft{static final Minecraft MC=new Minecraft();public static Minecraft getInstance(){return MC;}public final Dispatcher dispatcher=new Dispatcher();public Dispatcher getBlockRenderer(){return dispatcher;}
 public static class Dispatcher{public int single,baked;public BlockState lastState;public ModelData lastData;public void renderSingleBlock(BlockState s,PoseStack p,MultiBufferSource b,int l,int o,ModelData d,RenderType t){single++;lastState=s;lastData=d;}public Model getBlockModel(BlockState s){return new Model();}public Dispatcher getModelRenderer(){return this;}public void renderModel(Object p,Object b,BlockState s,Model m,float r,float g,float blue,int light,int overlay,ModelData d,RenderType t){baked++;lastState=s;lastData=d;}}
 public static class Model{public List<RenderType> getRenderTypes(BlockState s,RandomSource r,ModelData d){return List.of(new RenderType());}}}''',
 'com/yourname/radaraddon/RadarAddonMod.java': '''package com.yourname.radaraddon;public class RadarAddonMod{public static final Log LOGGER=new Log();public static class Log{public void warn(String s,Throwable t){}}}''',
}
PROBE = r'''
package com.yourname.radaraddon.client.observer;
import java.util.*;import net.minecraft.world.level.block.*;import net.minecraft.world.level.block.state.*;import net.minecraft.world.level.block.entity.*;
import com.yourname.radaraddon.client.observer.replay.*;import com.yourname.radaraddon.client.*;import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;import com.copycatsplus.copycats.foundation.copycat.model.forge.CopycatModelForge;
public class AppearanceProbe {
 static int checks;static void ok(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 static BlockState state(String id){return new BlockState(new Block(id));}
 public static class Multi extends Block implements com.copycatsplus.copycats.foundation.copycat.multistate.IMultiStateCopycatBlock {
  public Multi(String id){super(id);}public Set<String> storageProperties(){return Set.of("upper","lower","absent");}public boolean partExists(BlockState s,String part){return !part.equals("absent");}}
 public static class Storage {final Map<String,BlockState> map;Storage(Map<String,BlockState> m){map=m;}public Map<String,BlockState> getMaterialMap(){return map;}}
 public static class Painted extends BlockEntity {final Storage storage;Painted(Map<String,BlockState> m){storage=new Storage(m);}public Storage getMaterialItemStorage(){return storage;}public Object saveWithFullMetadata(){throw new AssertionError("inventory must not be read");}public void tick(){throw new AssertionError("BE must not tick");}}
 public static class Single extends BlockEntity {public BlockState getMaterial(){return state("minecraft:glass");}}
 public static class Throws extends BlockEntity {public Storage getMaterialItemStorage(){throw new IllegalStateException("unsupported");}}
 public static void main(String[] args)throws Exception {
  var red=state("minecraft:red_concrete");var log=state("minecraft:oak_log");log.encoded="minecraft:oak_log[axis=x]";
  var fox=new BlockState(new Multi("copyfoxies:copycat_three_band_panel"));var cats=new BlockState(new Multi("copycats:copycat_byte"));
  Map<String,String> paint=ReplayAppearanceCapture.capture(fox,new Painted(Map.of("upper",log,"lower",red)));
  ok(paint.size()==2&&paint.get("upper").contains("axis=x"),"capture exact material state including properties and part names");
  ok(ReplayAppearanceCapture.isCopycat(fox)&&ReplayAppearanceCapture.isCopycat(cats),"both mod namespaces recognized");
  ok(ReplayAppearanceCapture.capture(state("minecraft:stone"),new Throws()).isEmpty(),"unrelated BE getters not invoked");
  ok(ReplayAppearanceCapture.capture(fox,null).isEmpty(),"missing BE is honest unavailable paint");
  ok(ReplayAppearanceCapture.capture(fox,new Throws()).isEmpty(),"compatibility failure stays unavailable");
  ok(ReplayAppearanceCapture.capture(state("create:copycat_panel"),new Single()).get("material").equals("minecraft:glass"),"Create single material supported");
  Map<String,BlockState> tooMany=new LinkedHashMap<>();for(int i=0;i<100;i++)tooMany.put("part"+i,red);
  ok(ReplayAppearanceCapture.capture(fox,new Painted(tooMany)).size()==32,"capture bounded at 32 parts");
  ok(ReplayAppearanceCapture.capture(fox,new Painted(Map.of("bad key",red,"x".repeat(65),red,"air",state("minecraft:air")))).isEmpty(),"bad keys and air not captured");
  var longState=state("minecraft:stone");longState.encoded="x".repeat(1025);ok(ReplayAppearanceCapture.capture(fox,new Painted(Map.of("part",longState))).isEmpty(),"oversized state not captured");
  ok(ReplayAppearanceCapture.retainedBytes(paint)>paint.toString().length()*4,"retained heap estimate includes map overhead");
  var cell=new ReplayBlock(0,0,0,"fox",paint);var d=Minecraft.getInstance().dispatcher;var pose=new PoseStack();Map<String,BlockState> palette=new HashMap<>();
  ReplayAppearanceRenderer.render(fox,cell,pose,t->new Object(),palette);
  ok(d.single==1&&d.lastState==fox,"renderer preserves Copyfox shape and uses static dispatcher");
  var data=d.lastData.get(CopycatModelForge.MATERIALS_PROPERTY);
  ok(data!=null,"material ModelData reaches renderer instead of the old empty data");
  ok(data.get("upper").encoded.equals("minecraft:oak_log[axis=x]")&&data.get("lower").encoded.equals("minecraft:red_concrete"),"material map reaches baked model with individual colors/properties");
  ok(!data.containsKey("absent"),"absent subpart is not synthesized");
  ok(!ReplayAppearanceRenderer.approximate(fox,cell),"recorded paint does not claim fallback");
  ReplayAppearanceRenderer.render(cats,new ReplayBlock(0,0,0,"cats"),pose,t->new Object(),palette);
  data=d.lastData.get(CopycatModelForge.MATERIALS_PROPERTY);
  ok(data.containsKey("upper")&&data.containsKey("lower"),"legacy empty map restores all present shell parts");
  ok(ReplayAppearanceRenderer.approximate(cats,new ReplayBlock(0,0,0,"cats")),"legacy missing paint is explicitly approximate");
  ok(ReplayAppearanceRenderer.render(fox,new ReplayBlock(0,0,0,"fox",Map.of("upper","minecraft:air")),pose,t->new Object(),palette),"unresolved material that decodes as air is marked approximate");
  var create=state("create:shaft");ReplayAppearanceRenderer.render(create,new ReplayBlock(0,0,0,"shaft"),pose,t->new Object(),palette);
  ok(Boolean.TRUE.equals(d.lastData.get(com.jozufozu.flywheel.core.model.ModelUtil.VIRTUAL_PROPERTY)),"Create shafts receive virtual ModelData instead of empty geometry");
  var gantry=state("create:gantry_shaft");gantry.shape=RenderShape.ENTITYBLOCK_ANIMATED;
  ok(ReplayAppearanceRenderer.renderable(gantry),"Create animated-shape baked fallback allowed");
  ReplayAppearanceRenderer.render(gantry,new ReplayBlock(0,0,0,"gantry"),pose,t->new Object(),palette);ok(d.baked==1,"gantry uses baked renderer, never live BER");
  var unsupported=state("other:dynamic");unsupported.shape=RenderShape.ENTITYBLOCK_ANIMATED;ok(!ReplayAppearanceRenderer.renderable(unsupported),"unsupported live BER remains explicit missing, no fabricated model");
  try{ReplayAppearanceRenderer.render(fox,new ReplayBlock(0,0,0,"fox",Map.of("upper","BAD")),pose,t->new Object(),palette);throw new AssertionError("bad state accepted");}catch(IllegalArgumentException expected){checks++;}
  System.out.println("PASS: "+checks+" production appearance capture/ModelData/render-entry checks (MC/GL boundary fakes; real mod triangles NOT_RUN)");
 }
}
'''

def main():
    javac, java = java_tools()
    with tempfile.TemporaryDirectory(prefix='replay-appearance-') as temp:
        work = Path(temp)
        files = []
        for name, code in STUBS.items():
            target = work / name
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(code, encoding='utf-8')
            files.append(target)
        probe = work / 'AppearanceProbe.java'
        probe.write_text(PROBE, encoding='utf-8')
        base = SRC / 'com/yourname/radaraddon/client'
        production = [base/'CopycatPreviewModelData.java',base/'CreatePreviewModelData.java',base/'observer/ReplayAppearanceRenderer.java']
        production += [base/'observer/replay'/f'{name}.java' for name in ['ReplayAppearanceCapture','ReplayLimits','ReplayBlock']]
        production.append(SRC / 'com/yourname/radaraddon/observer/ReplayMaterialCapture.java')
        subprocess.run([javac,'-encoding','UTF-8','-d',str(work/'classes'),*map(str,files+production+[probe])],check=True)
        subprocess.run([java,'-Xmx128m','-cp',str(work/'classes'),'com.yourname.radaraddon.client.observer.AppearanceProbe'],check=True)

if __name__ == '__main__':
    main()
