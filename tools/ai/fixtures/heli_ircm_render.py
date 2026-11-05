"""Minimal render sink for executing the real SamNode and HELI-IRCM BER offline.

No production source is rewritten. JSON is independently decoded in Python and
sent as a compact tree; the Gson stubs are containers, not another renderer.
"""
import json
from pathlib import Path
import struct
import subprocess


STUBS = {
'com/google/gson/JsonElement.java': '''package com.google.gson;
public class JsonElement { public Object value; public JsonElement(Object v){value=v;}
public JsonArray getAsJsonArray(){return (JsonArray)this;} public JsonObject getAsJsonObject(){return (JsonObject)this;}
public String getAsString(){return (String)value;} public int getAsInt(){return ((Number)value).intValue();}
public float getAsFloat(){return ((Number)value).floatValue();} }''',
'com/google/gson/JsonArray.java': '''package com.google.gson;
public class JsonArray extends JsonElement implements Iterable<JsonElement>{
private final java.util.List<JsonElement> a=new java.util.ArrayList<>(); public JsonArray(){super(null);}
public void add(JsonElement e){a.add(e);} public void add(float v){a.add(new JsonElement(v));}
public int size(){return a.size();} public JsonElement get(int i){return a.get(i);}
public java.util.Iterator<JsonElement> iterator(){return a.iterator();} }''',
'com/google/gson/JsonObject.java': '''package com.google.gson;
public class JsonObject extends JsonElement { private final java.util.Map<String,JsonElement> m=new java.util.HashMap<>();
public JsonObject(){super(null);} public void add(String k,JsonElement v){m.put(k,v);}
public JsonElement get(String k){return m.get(k);} public JsonArray getAsJsonArray(String k){return (JsonArray)m.get(k);}
public JsonObject getAsJsonObject(String k){return (JsonObject)m.get(k);} }''',
'com/mojang/blaze3d/vertex/PoseStack.java': '''package com.mojang.blaze3d.vertex;
public class PoseStack {
 public static class Matrix {
  public double[][] m=new double[4][4]; public Matrix(){for(int i=0;i<4;i++)m[i][i]=1;}
  public Matrix copy(){Matrix r=new Matrix();for(int i=0;i<4;i++)r.m[i]=m[i].clone();return r;}
  public void mul(Matrix b){double[][] r=new double[4][4];for(int i=0;i<4;i++)for(int j=0;j<4;j++)for(int k=0;k<4;k++)r[i][j]+=m[i][k]*b.m[k][j];m=r;}
  public double[] apply(double x,double y,double z,boolean vector){double[] v={x,y,z,vector?0:1},r=new double[3];for(int i=0;i<3;i++)for(int j=0;j<4;j++)r[i]+=m[i][j]*v[j];return r;}
 }
 public static class Pose {private final Matrix m;Pose(Matrix v){m=v;} public Matrix pose(){return m;}public Matrix normal(){return m;}}
 private final java.util.Deque<Matrix> stack=new java.util.ArrayDeque<>();private Matrix current=new Matrix();
 public void pushPose(){stack.push(current.copy());}public void popPose(){current=stack.pop();}
 public void translate(double x,double y,double z){Matrix v=new Matrix();v.m[0][3]=x;v.m[1][3]=y;v.m[2][3]=z;current.mul(v);}
 public void scale(float x,float y,float z){Matrix v=new Matrix();v.m[0][0]=x;v.m[1][1]=y;v.m[2][2]=z;current.mul(v);}
 public void mulPose(Matrix rotation){current.mul(rotation);}public Pose last(){return new Pose(current);}public int depth(){return stack.size();}
}''',
'com/mojang/math/Axis.java': '''package com.mojang.math;
import com.mojang.blaze3d.vertex.PoseStack.Matrix;
public class Axis {public static final Axis XP=new Axis(0),YP=new Axis(1),ZP=new Axis(2);private final int a;private Axis(int axis){a=axis;}
public Matrix rotationDegrees(float degrees){Matrix r=new Matrix();double c=Math.cos(Math.toRadians(degrees)),s=Math.sin(Math.toRadians(degrees));
int i=(a+1)%3,j=(a+2)%3;r.m[i][i]=c;r.m[j][j]=c;r.m[i][j]=-s;r.m[j][i]=s;return r;} }''',
'com/mojang/blaze3d/vertex/VertexConsumer.java': '''package com.mojang.blaze3d.vertex;
public class VertexConsumer {private double[] p,n;private float u,v;
public VertexConsumer vertex(PoseStack.Matrix m,float x,float y,float z){p=m.apply(x,y,z,false);return this;}
public VertexConsumer color(float a,float b,float c,float d){return this;}public VertexConsumer uv(float x,float y){u=x;v=y;return this;}
public VertexConsumer overlayCoords(int a){return this;}public VertexConsumer uv2(int a){return this;}
public VertexConsumer normal(PoseStack.Matrix m,float x,float y,float z){n=m.apply(x,y,z,true);return this;}
public void endVertex(){System.out.println(p[0]+" "+p[1]+" "+p[2]+" "+u+" "+v+" "+n[0]+" "+n[1]+" "+n[2]);}
}''',
'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction { NORTH(180),EAST(270),SOUTH(0),WEST(90);private final float y;Direction(float v){y=v;}public float toYRot(){return y;}public Direction getOpposite(){return values()[(ordinal()+2)%4];} }''',
'net/minecraft/core/BlockPos.java': 'package net.minecraft.core;public record BlockPos(int x,int y,int z){}',
'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState {public final net.minecraft.core.Direction facing;private final net.minecraft.world.level.block.Block block;
public BlockState(net.minecraft.core.Direction d){this(null,d);}public BlockState(net.minecraft.world.level.block.Block b,net.minecraft.core.Direction d){block=b;facing=d;}
public net.minecraft.core.Direction getValue(Object key){return facing;}public BlockState setValue(Object key,net.minecraft.core.Direction d){return new BlockState(block,d);}public net.minecraft.world.level.block.Block getBlock(){return block;} }''',
'net/minecraft/world/level/block/state/StateDefinition.java': '''package net.minecraft.world.level.block.state;
public class StateDefinition<B,S> {private final net.minecraft.world.level.block.Block block;public StateDefinition(net.minecraft.world.level.block.Block b){block=b;}
public BlockState any(){return new BlockState(block,net.minecraft.core.Direction.NORTH);}public static class Builder<B,S> {public void add(Object property){}} }''',
'net/minecraft/world/level/block/HorizontalDirectionalBlock.java': '''package net.minecraft.world.level.block;
public class HorizontalDirectionalBlock extends Block {public static final Object FACING=new Object();public HorizontalDirectionalBlock(Properties p){super(p);} }''',
'net/minecraft/world/level/block/Rotation.java': '''package net.minecraft.world.level.block;
public enum Rotation {NONE(0),CLOCKWISE_90(1),CLOCKWISE_180(2),COUNTERCLOCKWISE_90(3);private final int turns;Rotation(int t){turns=t;}
public net.minecraft.core.Direction rotate(net.minecraft.core.Direction d){return net.minecraft.core.Direction.values()[(d.ordinal()+turns)%4];}}''',
'net/minecraft/world/level/block/Mirror.java': '''package net.minecraft.world.level.block;
public enum Mirror {NONE,LEFT_RIGHT,FRONT_BACK;public Rotation getRotation(net.minecraft.core.Direction d){boolean z=d==net.minecraft.core.Direction.NORTH||d==net.minecraft.core.Direction.SOUTH;
return (this==LEFT_RIGHT&&z)||(this==FRONT_BACK&&!z)?Rotation.CLOCKWISE_180:Rotation.NONE;}}''',
'net/minecraft/world/item/context/BlockPlaceContext.java': '''package net.minecraft.world.item.context;
public class BlockPlaceContext {private final net.minecraft.core.Direction d;public BlockPlaceContext(net.minecraft.core.Direction v){d=v;}public net.minecraft.core.Direction getHorizontalDirection(){return d;}}''',
'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
public class Level { public final boolean live;public boolean isClientSide;public Level(boolean value){live=value;} }''',
'net/minecraft/client/renderer/MultiBufferSource.java': '''package net.minecraft.client.renderer;public interface MultiBufferSource {}''',
'net/minecraft/client/Minecraft.java': '''package net.minecraft.client;
public class Minecraft {public static Minecraft getInstance(){return new Minecraft();}public Object getBlockEntityRenderDispatcher(){return null;}public Object getEntityModels(){return null;} }''',
'net/minecraft/client/renderer/BlockEntityWithoutLevelRenderer.java': '''package net.minecraft.client.renderer;
public class BlockEntityWithoutLevelRenderer {public BlockEntityWithoutLevelRenderer(Object dispatcher,Object models){}
public void renderByItem(net.minecraft.world.item.ItemStack stack,net.minecraft.world.item.ItemDisplayContext context,com.mojang.blaze3d.vertex.PoseStack pose,MultiBufferSource buffers,int light,int overlay){} }''',
'net/minecraftforge/client/extensions/common/IClientItemExtensions.java': '''package net.minecraftforge.client.extensions.common;
public interface IClientItemExtensions {default net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer getCustomRenderer(){return null;}}''',
'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;
import net.minecraft.world.level.block.state.*;
public class Block {public static class Properties {}public static int placed,removed;protected final StateDefinition<Block,BlockState> stateDefinition;private BlockState state;
public Block(){this(new Properties());}public Block(Properties p){stateDefinition=new StateDefinition<>(this);state=stateDefinition.any();createBlockStateDefinition(new StateDefinition.Builder<Block,BlockState>());}
protected void registerDefaultState(BlockState s){state=s;}public BlockState defaultBlockState(){return state;}protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){}
public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){return state;}public BlockState rotate(BlockState s,Rotation r){return s;}public BlockState mirror(BlockState s,Mirror m){return s;}
public void onPlace(BlockState s,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,BlockState old,boolean moving){placed++;}
public void onRemove(BlockState s,net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p,BlockState next,boolean moving){removed++;} }''',
'net/minecraft/world/item/Item.java': '''package net.minecraft.world.item;
public class Item {public static class Properties {}public net.minecraftforge.client.extensions.common.IClientItemExtensions extension;
public Item(Properties p){initializeClient(value->extension=value);}public void initializeClient(java.util.function.Consumer<net.minecraftforge.client.extensions.common.IClientItemExtensions> consumer){} }''',
'net/minecraft/world/item/BlockItem.java': '''package net.minecraft.world.item;
public class BlockItem extends Item {public BlockItem(net.minecraft.world.level.block.Block b,Properties p){super(p);}
public void appendHoverText(ItemStack s,net.minecraft.world.level.Level l,java.util.List<net.minecraft.network.chat.Component> t,TooltipFlag f){} }''',
'net/minecraft/world/item/ItemStack.java': '''package net.minecraft.world.item;public class ItemStack {}''',
'net/minecraft/world/item/ItemDisplayContext.java': '''package net.minecraft.world.item;public enum ItemDisplayContext {GUI}''',
'net/minecraft/world/item/TooltipFlag.java': '''package net.minecraft.world.item;public class TooltipFlag {}''',
'net/minecraft/ChatFormatting.java': '''package net.minecraft;public enum ChatFormatting {GRAY}''',
'net/minecraft/network/chat/Component.java': '''package net.minecraft.network.chat;
public class Component {public static Component translatable(String key){return new Component();}public Component withStyle(net.minecraft.ChatFormatting f){return this;}}''',
'net/minecraft/client/renderer/blockentity/BlockEntityRendererProvider.java': '''package net.minecraft.client.renderer.blockentity;
public interface BlockEntityRendererProvider {class Context {}}''',
'net/minecraft/client/renderer/blockentity/BlockEntityRenderer.java': '''package net.minecraft.client.renderer.blockentity;
public interface BlockEntityRenderer<T> {void render(T be,float tick,com.mojang.blaze3d.vertex.PoseStack p,net.minecraft.client.renderer.MultiBufferSource b,int light,int overlay);
default boolean shouldRenderOffScreen(T be){return false;} }''',
'com/yourname/radaraddon/heliircm/HeliIrcmRegistry.java': '''package com.yourname.radaraddon.heliircm;
public class HeliIrcmRegistry {public static class Entry {private final HeliIrcmMountBlock b=new HeliIrcmMountBlock(new net.minecraft.world.level.block.Block.Properties());public HeliIrcmMountBlock get(){return b;}}
public static final Entry POD=new Entry(),WINGTIP_LEFT=new Entry(),WINGTIP_RIGHT=new Entry();}''',
'com/yourname/radaraddon/heliircm/HeliIrcmPodBlockEntity.java': '''package com.yourname.radaraddon.heliircm;
public class HeliIrcmPodBlockEntity {public net.minecraft.world.level.Level level;public boolean removed;public net.minecraft.core.Direction facing;
public net.minecraft.world.level.Level getLevel(){return level;} public boolean isRemoved(){return removed;}
public net.minecraft.world.level.block.state.BlockState getBlockState(){return new net.minecraft.world.level.block.state.BlockState(facing);} }''',
'com/yourname/radaraddon/vs2/VS2ReflectionHelper.java': '''package com.yourname.radaraddon.vs2;
public class VS2ReflectionHelper {public static boolean isLiveMinecraftLevel(net.minecraft.world.level.Level level){return level!=null&&level.live;} }''',
'com/yourname/radaraddon/vs2/VsPhysics.java': '''package com.yourname.radaraddon.vs2;
public class VsPhysics {public static boolean isLiveLevel(net.minecraft.world.level.Level level){return VS2ReflectionHelper.isLiveMinecraftLevel(level);}}''',
'com/yourname/radaraddon/heliircm/HeliIrcmService.java': '''package com.yourname.radaraddon.heliircm;
public class HeliIrcmService {public static int calls;public static void clearAll(){calls++;}}''',
'com/yourname/radaraddon/fleet/client/SamModels.java': '''package com.yourname.radaraddon.fleet.client;
import com.google.gson.*;import java.io.*;import com.mojang.blaze3d.vertex.*;
public class SamModels {public static File root;public static float yaw,pitch;
static JsonArray floats(DataInputStream in,int n)throws IOException {JsonArray a=new JsonArray();for(int i=0;i<n;i++)a.add(in.readFloat());return a;}
static JsonObject node(DataInputStream in)throws IOException {JsonObject j=new JsonObject();String name=in.readUTF();j.add("name",new JsonElement(name));j.add("cell",new JsonElement(in.readInt()));
j.add("p",floats(in,3));j.add("r",floats(in,3));
for(String phase:new String[]{"ready","launch"}){JsonObject tracks=new JsonObject();for(String key:new String[]{"p","r","s"}){JsonArray a=new JsonArray();for(int count=in.readInt();count>0;count--)a.add(floats(in,4));
if(phase.equals("ready")&&key.equals("r")&&(name.equals("head_yaw")||name.equals("head_pitch"))){JsonArray row=new JsonArray();row.add(0);row.add(name.equals("head_pitch")?pitch:0);row.add(name.equals("head_yaw")?yaw:0);row.add(0);a.add(row);}tracks.add(key,a);}j.add(phase,tracks);}
JsonArray q=new JsonArray();for(int count=in.readInt();count>0;count--)q.add(floats(in,32));j.add("q",q);
JsonArray children=new JsonArray();for(int count=in.readInt();count>0;count--)children.add(node(in));j.add("children",children);return j;}
public static void raw(String id,int mask,float[] ages,PoseStack p,net.minecraft.client.renderer.MultiBufferSource b,int light,int overlay){
try(DataInputStream in=new DataInputStream(new FileInputStream(new File(root,id+".mesh")))){for(int n=in.readInt();n>0;n--)new SamNode(node(in)).draw(p,new VertexConsumer(),light,overlay,mask,ages);}
catch(IOException ex){throw new RuntimeException(ex);}} }
''',
'HeliIrcmRenderHarness.java': '''import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.fleet.client.SamModels;import com.yourname.radaraddon.heliircm.*;
import com.yourname.radaraddon.heliircm.client.HeliIrcmPodRenderer;
public class HeliIrcmRenderHarness {
static String id(net.minecraft.world.level.block.Block b){return b==HeliIrcmRegistry.POD.get()?"heli_ircm_pod":b==HeliIrcmRegistry.WINGTIP_LEFT.get()?"heli_ircm_wingtip_left":b==HeliIrcmRegistry.WINGTIP_RIGHT.get()?"heli_ircm_wingtip_right":"unknown";}
public static void main(String[] a){SamModels.root=new java.io.File(a[0]);PoseStack p=new PoseStack();
if(a[1].equals("lifecycle")){for(HeliIrcmMountBlock block:new HeliIrcmMountBlock[]{HeliIrcmRegistry.POD.get(),HeliIrcmRegistry.WINGTIP_LEFT.get(),HeliIrcmRegistry.WINGTIP_RIGHT.get()}){
var state=block.defaultBlockState();var pos=new net.minecraft.core.BlockPos(0,0,0);
for(int mode=0;mode<3;mode++){var level=new net.minecraft.world.level.Level(mode!=1);level.isClientSide=mode==2;
int before=HeliIrcmService.calls;block.onPlace(state,level,pos,state,false);System.out.println("place "+id(block)+" "+mode+" "+(HeliIrcmService.calls-before));
before=HeliIrcmService.calls;block.onRemove(state,level,pos,state,false);System.out.println("remove "+id(block)+" "+mode+" "+(HeliIrcmService.calls-before));}}
System.out.println("super "+net.minecraft.world.level.block.Block.placed+" "+net.minecraft.world.level.block.Block.removed);return;}
if(a[1].equals("blocks")){for(HeliIrcmMountBlock block:new HeliIrcmMountBlock[]{HeliIrcmRegistry.POD.get(),HeliIrcmRegistry.WINGTIP_LEFT.get(),HeliIrcmRegistry.WINGTIP_RIGHT.get()})for(var direction:net.minecraft.core.Direction.values()){
var state=block.defaultBlockState().setValue(HeliIrcmMountBlock.FACING,direction);
for(var mirror:net.minecraft.world.level.block.Mirror.values()){var result=block.mirror(state,mirror);System.out.println("mirror "+id(block)+" "+direction+" "+mirror+" "+id(result.getBlock())+" "+result.getValue(HeliIrcmMountBlock.FACING));}
for(var rotation:net.minecraft.world.level.block.Rotation.values()){var result=block.rotate(state,rotation);System.out.println("rotate "+id(block)+" "+direction+" "+rotation+" "+id(result.getBlock())+" "+result.getValue(HeliIrcmMountBlock.FACING));}
var placed=block.getStateForPlacement(new net.minecraft.world.item.context.BlockPlaceContext(direction));System.out.println("place "+id(block)+" "+direction+" - "+id(placed.getBlock())+" "+placed.getValue(HeliIrcmMountBlock.FACING));}return;}
if(a[1].equals("nodes")){SamModels.yaw=Float.parseFloat(a[2]);SamModels.pitch=Float.parseFloat(a[3]);SamModels.raw("heli_ircm_pod",-1,null,p,null,0,0);}
else if(a[1].equals("item")){var item=new HeliIrcmPodItem(new net.minecraft.world.level.block.Block(),new net.minecraft.world.item.Item.Properties());
if(item.extension==null)throw new AssertionError("pod extension missing during superclass constructor");
if(new HeliIrcmItem(new net.minecraft.world.level.block.Block(),new net.minecraft.world.item.Item.Properties()).extension!=null)throw new AssertionError("static item gained custom renderer");
item.extension.getCustomRenderer().renderByItem(new net.minecraft.world.item.ItemStack(),net.minecraft.world.item.ItemDisplayContext.GUI,p,null,0,0);}
else {HeliIrcmPodBlockEntity be=new HeliIrcmPodBlockEntity();be.facing=net.minecraft.core.Direction.valueOf(a[2]);be.level=a[3].equals("null")?null:new net.minecraft.world.level.Level(a[3].equals("live"));be.removed=a[4].equals("removed");new HeliIrcmPodRenderer(null).render(be,.37f,p,null,15728880,0);}
if(p.depth()!=0)throw new AssertionError("unbalanced pose stack");double[] origin=p.last().pose().apply(0,0,0,false);for(double v:origin)if(Math.abs(v)>1e-9)throw new AssertionError("leaked pose transform");} }'''
}


def write_model(path, doc):
    data = bytearray()

    def integer(n):
        data.extend(struct.pack('>i', n))

    def floats(values):
        data.extend(struct.pack('>' + 'f' * len(values), *values))

    def node(n):
        name = n['name'].encode('utf-8')
        data.extend(struct.pack('>H', len(name)) + name)
        integer(n['cell'])
        floats(n['p'])
        floats(n['r'])
        for phase in ('ready', 'launch'):
            for key in ('p', 'r', 's'):
                integer(len(n[phase][key]))
                for row in n[phase][key]:
                    floats(row)
        integer(len(n['q']))
        for q in n['q']:
            floats(q)
        integer(len(n['children']))
        for child in n['children']:
            node(child)
    integer(len(doc['nodes']))
    for n in doc['nodes']:
        node(n)
    path.write_bytes(data)


class RenderHarness:
    def __init__(self, temp, files, java, javac):
        self.root, self.java = Path(temp), java
        self.out = self.root / 'classes'
        self.out.mkdir()
        for relative, source in STUBS.items():
            p = self.root / relative
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_text(source, encoding='utf-8')
        prefix = 'com/yourname/radaraddon/'
        for relative in ('fleet/client/SamNode.java', 'fleet/client/SamTrack.java', 'heliircm/HeliIrcmGeometry.java', 'heliircm/client/HeliIrcmPodRenderer.java',
                         'heliircm/HeliIrcmItem.java', 'heliircm/HeliIrcmPodItem.java', 'heliircm/HeliIrcmMountBlock.java',
                         'heliircm/client/HeliIrcmItemExtension.java', 'heliircm/client/HeliIrcmItemRenderer.java'):
            p = self.root / prefix / relative
            p.parent.mkdir(parents=True, exist_ok=True)
            p.write_bytes(files.raw('src/main/java/' + prefix + relative))
        sources = sorted(str(p) for p in self.root.rglob('*.java'))
        result = subprocess.run([javac, '-encoding', 'UTF-8', '-d', str(self.out), *sources], capture_output=True, text=True)
        if result.returncode:
            raise RuntimeError('production render harness compilation failed:\n' + result.stderr)
        self.models = self.root / 'models'
        self.models.mkdir()
        self.update(files)

    def update(self, files):
        for suffix in ('', '_body', '_head_yaw', '_head_pitch'):
            name = 'heli_ircm_pod' + suffix
            write_model(self.models / (name + '.mesh'), files.json('src/main/resources/assets/radaraddon/sam_models/' + name + '.json'))

    def draw(self, *args):
        output = self.execute(*args)
        vertices = [tuple(map(float, line.split())) for line in output.splitlines()]
        if len(vertices) % 4:
            raise RuntimeError('SamNode emitted incomplete quads')
        return vertices

    def execute(self, *args):
        r = subprocess.run([self.java, '-cp', str(self.out), 'HeliIrcmRenderHarness', str(self.models), *map(str, args)], capture_output=True, text=True)
        if r.returncode:
            raise RuntimeError('production render execution failed:\n' + r.stderr)
        return r.stdout
