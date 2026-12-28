"""Compile and execute real dispatch source with small, deterministic stand-ins at the Minecraft/Forge boundary."""
import subprocess, tempfile
from pathlib import Path
SRC = Path(__file__).resolve().parents[3] / 'src/main/java/com/yourname/radaraddon/factory'
STUB = {}
def c(path, body):
    pkg, name = path.rsplit('.', 1)
    STUB[path.replace('.', '/') + '.java'] = 'package ' + pkg + ';\n' + imports + '\npublic ' + body
imports = """
import java.util.*;
import java.util.concurrent.atomic.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.core.*;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.resources.*;
import net.minecraft.nbt.*;
import net.minecraftforge.items.*;
import net.minecraftforge.common.capabilities.*;
import com.yourname.radaraddon.factory.*;
"""
m='net.minecraft.'
f='net.minecraftforge.'
r='com.yourname.radaraddon.'
c(m+'resources.ResourceLocation','record ResourceLocation(String id){ public String toString(){return id;} public static ResourceLocation tryParse(String name){return new ResourceLocation(name);} }')
c(m+'resources.ResourceKey','record ResourceKey(ResourceLocation location){public static ResourceKey create(Object repo,ResourceLocation loc){return new ResourceKey(loc);}}')
c(m+'core.registries.Registries','class Registries{public static Object DIMENSION=new Object();}')
c(m+'core.Direction','enum Direction {DOWN,UP,NORTH,SOUTH,WEST,EAST; public Direction getOpposite(){return values()[ordinal()^1];} public enum Axis {X,Y,Z} }')
c(m+'core.BlockPos',"""record BlockPos(int x,int y,int z) implements Comparable<BlockPos>{
 public int getX(){return x;}public int getY(){return y;}public int getZ(){return z;}public int compareTo(BlockPos o){return Long.compare(asLong(),o.asLong());}
 public BlockPos offset(int a,int b,int c){return new BlockPos(x+a,y+b,z+c);}
 public long asLong(){return x+1000L*y+1000000L*z;}
 public static BlockPos of(long x){return new BlockPos((int)(x%1000),(int)(x/1000%1000),(int)(x/1000000));}
 public BlockPos relative(Direction side){return switch (side) {
 case DOWN -> offset(0,-1,0);case UP -> offset(0,1,0);case NORTH -> offset(0,0,-1);
 case SOUTH -> offset(0,0,1);case WEST -> offset(-1,0,0);case EAST -> offset(1,0,0);};}
 public static List<BlockPos> betweenClosed(BlockPos p,BlockPos q){List<BlockPos> result=new ArrayList<>();
 for(int x=p.x;x<=q.x;x++) for(int y=p.y;y<=q.y;y++) for(int z=p.z;z<=q.z;z++)result.add(new BlockPos(x,y,z));return result;}
}""")
c(m+'world.item.Items','class Items{public static final String IRON_INGOT="iron",COPPER_INGOT="copper",REDSTONE="redstone",COAL="coal",GUNPOWDER="gunpowder",STONE_BRICKS="stone";}')
c(m+'world.item.ItemStack',"""class ItemStack{
 public static final ItemStack EMPTY=new ItemStack("air",0);
 private final String item; public int n;
 public ItemStack(String s,int n){this.item=s;this.n=n;}
 public String getItem(){return item;}
 public boolean is(Object other){return item.equals(other);}
 public int getCount(){return n;}
 public ItemStack copy(){return new ItemStack(item,n);}
 public boolean isEmpty(){return n<=0;}
 public static boolean isSameItemSameTags(ItemStack a,ItemStack b){return a.item.equals(b.item);}
}""")
c(m+'world.level.block.state.properties.ChestType','enum ChestType{SINGLE,LEFT,RIGHT}')
c(m+'world.level.block.ChestBlock','class ChestBlock{public static final int TYPE=2;public static Direction getConnectedDirection(State state){return Direction.NORTH;}}')
c(m+'world.level.block.State','class State {public Object type="container"; public Object getBlock(){return type;} public ChestType getValue(int prop){return ChestType.SINGLE;} public boolean is(Object other){return type.equals(other);} }')
c(f+'registries.ForgeRegistries','class ForgeRegistries{ public static final ForgeRegistries ITEMS=new ForgeRegistries(),BLOCKS=ITEMS;public Object getKey(Object item){return item;} }')
c(f+'items.IItemHandler','interface IItemHandler{ItemStack getStackInSlot(int i);int getSlots();ItemStack extractItem(int i,int amount,boolean simulate);ItemStack insertItem(int i,ItemStack stack,boolean simulate);}')
c(f+'items.Buffer',"""class Buffer implements IItemHandler{
 public ItemStack stack;public boolean fail,refuse;public int calls;
 public Buffer(String id,int n){stack=new ItemStack(id,n);}
 public int getSlots(){return 1;}public ItemStack getStackInSlot(int i){return stack;}
 public ItemStack extractItem(int i,int amount,boolean sim){
 int count=Math.min(amount,stack.n);
 if(!sim){calls++;if(fail && count>0)count--; stack.n-=count;}
 return new ItemStack(stack.getItem(),count);}
 public ItemStack insertItem(int i,ItemStack goods,boolean sim){if(refuse)return goods;
 int n=Math.min(64-stack.n,goods.n);if(!sim)stack.n+=n;return new ItemStack(goods.getItem(),goods.n-n);}
 public int refund;
 public void placeItemBackInInventory(ItemStack left){refund+=left.n;}
}""")
c(f+'items.wrapper.PlayerMainInvWrapper',"""class PlayerMainInvWrapper implements IItemHandler{private final Buffer buf;
 public PlayerMainInvWrapper(Buffer b){buf=b;}public int getSlots(){return 1;}public ItemStack getStackInSlot(int i){return buf.stack;}
 public ItemStack extractItem(int i,int amount,boolean sim){return buf.extractItem(i,amount,sim);}
 public ItemStack insertItem(int i,ItemStack s,boolean sim){return buf.insertItem(i,s,sim);}}""")
c(f+'common.capabilities.ForgeCapabilities','class ForgeCapabilities{public static String ITEM_HANDLER="items";}')
c(m+'world.level.block.entity.BlockEntity',"""class BlockEntity{
 public BlockPos pos;public State state=new State();public IItemHandler handler;public int requests;
 public BlockPos getBlockPos(){return pos;} public boolean isRemoved(){return false;}
 public State getBlockState(){return state;}
 public Optional<IItemHandler> getCapability(Object cap,Direction side){requests++;return Optional.ofNullable(handler);}
}""")
c(m+'world.level.block.entity.BaseContainerBlockEntity','class BaseContainerBlockEntity extends BlockEntity{public boolean locked; public boolean canOpen(ServerPlayer p){return !locked;}}')
c('com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity',"""class ItemVaultBlockEntity extends BlockEntity{
 public BlockPos controller; public boolean isController(){return controller.equals(pos);} public BlockPos getController(){return controller;}
 public int getWidth(){return 1;}public int getHeight(){return 2;}public Direction.Axis getMainConnectionAxis(){return Direction.Axis.X;}
}""")
c(m+'nbt.Tag','class Tag {public static int TAG_LONG=4,TAG_COMPOUND=10;}')
c(m+'nbt.ListTag','class ListTag extends ArrayList<CompoundTag>{public CompoundTag getCompound(int i){return get(i);}}')
c(m+'nbt.CompoundTag',"""class CompoundTag extends HashMap<String,Object>{
 public void putString(String k,String v){put(k,v);}public String getString(String k){return (String)getOrDefault(k,"");}
 public void putLong(String k,long v){put(k,v);}public long getLong(String k){return (Long)get(k);}
 public void putUUID(String k,UUID v){put(k,v);}public UUID getUUID(String k){return (UUID)get(k);}
 public boolean hasUUID(String k){return get(k) instanceof UUID;}public boolean contains(String k,int t){return get(k) instanceof Long;}
 public void putBoolean(String k,boolean v){put(k,v);}public ListTag getList(String k,int t){return (ListTag)get(k);}
}""")
c(m+'world.level.saveddata.SavedData','abstract class SavedData{public void setDirty(){} public abstract CompoundTag save(CompoundTag t);}')
c(m+'server.MinecraftServer','class MinecraftServer{public ServerLevel origin;public ServerLevel overworld(){return origin;}public boolean isSameThread(){return true;} public ServerLevel getLevel(ResourceKey key){return origin.dimension().equals(key)?origin:null;}}')
c(m+'server.level.ServerLevel',"""class ServerLevel{
 public final Map<BlockPos, BlockEntity> map=new HashMap<>();
 public String dimension="main";public MinecraftServer server; public MinecraftServer getServer(){return server;}
 public BlockPos denied;public boolean mayInteract(ServerPlayer p,BlockPos pos){return !pos.equals(denied);}
 public ResourceKey dimension(){return new ResourceKey(new ResourceLocation(dimension));}
 public ServerLevel getDataStorage(){return this;}public Object saved; public CompoundTag serialized;
 public <T> T computeIfAbsent(java.util.function.Function<CompoundTag,T> read,java.util.function.Supplier<T> build,String name){
 if(saved==null)saved=serialized!=null?read.apply(serialized):build.get();return (T)saved;}
}""")
c(m+'server.level.ServerPlayer',"""class ServerPlayer{
 public UUID id=UUID.randomUUID();public ServerLevel level;public Buffer bag=new Buffer("iron",5);
 public Buffer getInventory(){return bag;}public boolean spectator;public boolean isSpectator(){return spectator;}
 public UUID getUUID(){return id;}public ServerLevel serverLevel(){return level;}public boolean isAlive(){return true;}
}""")
c(f+'common.util.FakePlayer','class FakePlayer extends ServerPlayer{}')
c(r+'network.NetworkGuards','class NetworkGuards{public static boolean near=true;public static boolean requireNearBlock(ServerPlayer p,BlockPos pos,int distance){return near;}}')
c(r+'world.ExistingBlockEntities','class ExistingBlockEntities{public static BlockEntity get(ServerLevel level,BlockPos pos){return level.map.get(pos);}}')
c(r+'company.tech.TechCatalog','class TechCatalog{public record Cost(String itemId,int count){}public record Recipe(List<Cost> inputs){}}')
c(r+'factory.FactoryBlocks','class FactoryBlocks{public static AtomicReference<String> TERMINAL=new AtomicReference<>("terminal"),MATERIALS_ITEM=new AtomicReference<>("materials"),FUEL_ITEM=new AtomicReference<>("fuel");}')
c(r+'factory.DispatchTerminalEntity',"""class DispatchTerminalEntity extends BlockEntity{
 public UUID id=UUID.randomUUID(),owner; public String label="dispatch";
 public Buffer input=new Buffer("iron",2),output=new Buffer("item",60);
 public DispatchTerminalEntity(){state.type="terminal";}
 public UUID owner(){return owner;}public UUID id(){return id;}public String name(){return label;}
 public boolean present(){return true;}public void rename(String v){label=v;}public void preview(CompoundTag tag){}
 public IItemHandler ingredients(){return input;}public int receive(ItemStack stack){return output.insertItem(0,stack,false).n;}
}""")
c(r+'factory.Check',"""class Check {
 static int n; static void check(boolean b){if(!b)throw new AssertionError("check "+(n+1));n++;}
 static com.yourname.radaraddon.company.tech.TechCatalog.Recipe cost(String item,int count){
 return new com.yourname.radaraddon.company.tech.TechCatalog.Recipe(List.of(new com.yourname.radaraddon.company.tech.TechCatalog.Cost(item,count)));}
 public static void main(String[] args){
 var s = new MinecraftServer();var lv = new ServerLevel();lv.server=s;s.origin=lv;
 var p=new ServerPlayer(); p.level=lv;
 var a=new DispatchTerminalEntity();a.owner=p.id;a.pos=new BlockPos(5,5,5);lv.map.put(a.pos,a);FactorySupply.select(lv,a);
 var b=new BaseContainerBlockEntity();var store=new Buffer("iron",6);b.handler=store;b.pos=a.pos.relative(Direction.WEST);lv.map.put(b.pos,b);
 var twin=new BlockEntity();twin.handler=store;twin.pos=a.pos.relative(Direction.EAST);lv.map.put(twin.pos,twin);
 check(FactorySupply.available(p,List.of("iron","iron")).get("iron")==13);
 check(!FactorySupply.take(p,cost("iron",14),1) && store.calls==0 && p.bag.calls==0 && a.input.calls==0);
 check(!FactorySupply.take(p,cost("iron",Integer.MAX_VALUE),16));check(!FactorySupply.take(p,cost("iron",1),17));
 check(FactorySupply.take(p,cost("iron",2),2) && store.stack.n==4 && a.input.stack.n==0 && p.bag.stack.n==5);
 lv.map.remove(twin.pos);b.locked=true;
 check(FactorySupply.available(p,List.of("iron")).get("iron")==5); b.locked=false;
 lv.denied=b.pos;check(FactorySupply.available(p,List.of("iron")).get("iron")==5);lv.denied=null;
 var wanted=new com.yourname.radaraddon.company.tech.TechCatalog.Recipe(List.of(
 new com.yourname.radaraddon.company.tech.TechCatalog.Cost("iron",3),new com.yourname.radaraddon.company.tech.TechCatalog.Cost("iron",4)));
 p.bag.fail=true;
 check(!FactorySupply.take(p,wanted,1) && store.stack.n==4 && p.bag.stack.n==5);
 store.refuse=true;check(!FactorySupply.take(p,wanted,1) && store.stack.n==0 && p.bag.refund==4 && p.bag.stack.n==5);
 p.bag.fail=false;store.refuse=false;store.stack.n=4;
 check(FactorySupply.take(p,wanted,1) && store.stack.n==0 && p.bag.stack.n==2);
 check(FactorySupply.configure(p,a.pos,"factory",true));
 lv.serialized=FactoryBindings.get(s).save(new CompoundTag());lv.saved=null;
 var order=FactorySupply.binding(p);check(order.getUUID("id").equals(a.id) && order.getString("name").equals("factory"));
 var goods=new ItemStack("item",9);
 check(FactorySupply.deliver(s,UUID.randomUUID(),order,goods)==9 && a.output.stack.n==60);
 var other=new ServerPlayer();other.level=lv;
 check(FactorySupply.terminal(other,a.pos).isEmpty() && !FactorySupply.configure(other,a.pos,"hack",true));
 com.yourname.radaraddon.network.NetworkGuards.near=false;check(FactorySupply.terminal(p,a.pos).isEmpty());
 com.yourname.radaraddon.network.NetworkGuards.near=true;
 check(FactorySupply.deliver(s,p.id,order,goods)==5 && a.output.stack.n==64 && goods.n==9);
 check(FactorySupply.deliver(s,p.id,order,goods)==9);
 lv.map.remove(a.pos);check(FactorySupply.deliver(s,p.id,order,goods)==9 && Boolean.FALSE.equals(FactorySupply.binding(p).get("loaded")));
 check(FactorySupply.take(p,cost("iron",1),1) && p.bag.stack.n==1);
 var a2=new DispatchTerminalEntity();a2.owner=p.id;a2.pos=a.pos;lv.map.put(a.pos,a2);
 check(FactorySupply.deliver(s,p.id,order,goods)==9 && a2.output.stack.n==60);
 lv.map.put(a.pos,a);lv.dimension="other";
 check(FactorySupply.deliver(s,p.id,order,goods)==9 && FactorySupply.binding(p).isEmpty());lv.dimension="main";
 var a3=new DispatchTerminalEntity();a3.owner=p.id;a3.pos=new BlockPos(9,9,9);lv.map.put(a3.pos,a3);FactorySupply.select(lv,a3);
 a.output.stack.n=12;check(FactorySupply.deliver(s,p.id,order,goods)==0 && a.output.stack.n==21 && a3.output.stack.n==60);
 FactorySupply.forget(lv,a);check(FactorySupply.binding(p).getUUID("id").equals(a3.id));
 FactorySupply.forget(lv,a3);check(FactorySupply.binding(p).isEmpty());FactorySupply.select(lv,a);
 lv.map.remove(b.pos);
 var v=new com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity();v.pos=a.pos.relative(Direction.EAST);v.controller=v.pos;
 v.state.type="create:item_vault";v.handler=new Buffer("iron",10);lv.map.put(v.pos,v);
 check(FactorySupply.available(p,List.of("iron")).get("iron")==1 && v.requests==0);
 var v2=new com.simibubi.create.content.logistics.vault.ItemVaultBlockEntity();v2.pos=v.pos.relative(Direction.EAST);v2.controller=v.pos;lv.map.put(v2.pos,v2);
 check(FactorySupply.available(p,List.of("iron")).get("iron")==11 && v.requests==1);
 check(FactorySupply.take(p,cost("iron",10),1) && p.bag.stack.n==1);
 p.spectator=true;check(!FactorySupply.take(p,cost("iron",1),1));
 System.out.println(n+" transaction, binding, rollback and vault assertions passed");
 }
}""")
if __name__ == '__main__':
    with tempfile.TemporaryDirectory(dir=Path(__file__).parent) as tmp:
        root=Path(tmp)
        paths=[]
        for name,text in STUB.items():
            path=root/name
            path.parent.mkdir(parents=True,exist_ok=True)
            path.write_text(text,encoding='utf-8')
            paths.append(path)
        paths.extend(SRC/(name+'.java') for name in ['FactoryInventory','FactoryBindings','FactorySupply'])
        subprocess.run(['javac','-J-Xmx160m','-J-XX:+UseSerialGC','-proc:none','-encoding','UTF-8','-d',str(root),*map(str,paths)],check=True)
        subprocess.run(['java','-Xmx80m','-XX:+UseSerialGC','-cp',str(root),r+'factory.Check'],check=True)
