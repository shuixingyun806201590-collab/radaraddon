"""python -B tools/ai/factory07/NeighborAmmoChecks.py <scratch-directory>

Exercise real Warehouse, SupplyPost and FactorySupply against a two-zone hopper view.
BlockChecks.py separately exercises the real terminal capability and its invalidation.
"""
from pathlib import Path
import subprocess
import sys
import tempfile

from PaymentChecks import c, f, m, r, SRC, STUB


def extend(name, additions):
    key = name.replace('.', '/') + '.java'
    STUB[key] = STUB[key].rstrip()[:-1] + additions + '}'


extend(m+'core.BlockPos', '''
 public double distSqr(BlockPos p){return (x-p.x)*(x-p.x)+(y-p.y)*(y-p.y)+(z-p.z)*(z-p.z);}
 public BlockPos above(){return offset(0,1,0);}
''')
extend(m+'world.item.ItemStack', '''
 public boolean named; public CompoundTag tag;
 public boolean isDamaged(){return false;}public boolean isEnchanted(){return false;}
 public boolean hasCustomHoverName(){return named;}
 public boolean hasTag(){return tag!=null;}public CompoundTag getTag(){return tag;}
 public int getMaxStackSize(){return 64;}public void grow(int amount){n+=amount;}
''')
extend(m+'world.level.block.entity.BlockEntity', '''
 public CompoundTag tag=new CompoundTag();public CompoundTag saveWithoutMetadata(){return tag;}
''')
extend(m+'server.MinecraftServer', '''
 public ServerPlayer owner;
 public MinecraftServer getPlayerList(){return this;}
 public ServerPlayer getPlayer(UUID id){return owner!=null&&owner.id.equals(id)?owner:null;}
''')
extend(m+'server.level.ServerPlayer', '''
 public double x; public net.minecraft.world.phys.Vec3 position(){return new net.minecraft.world.phys.Vec3(x,64,5);}
''')
extend(m+'server.level.ServerLevel', '''
 public Map<BlockPos,Long> ships=new HashMap<>();
 public boolean loaded=true;
 public boolean hasChunkAt(BlockPos pos){return loaded;}
 public ServerLevel getChunkSource(){return this;}
 public ServerLevel getChunkNow(int x,int z){if(!loaded)throw new AssertionError("touched cold chunk");return this;}
 public Map<BlockPos, BlockEntity> getBlockEntities(){return map;}
''')
extend(m+'nbt.CompoundTag', '''
 public boolean contains(String k){return containsKey(k);}
 public boolean getBoolean(String k){return Boolean.TRUE.equals(get(k));}
 public void putInt(String k,int n){put(k,n);}public int getInt(String k){return (int)getOrDefault(k,0);}
 public void putLongArray(String k,long[] v){put(k,v);}public long[] getLongArray(String k){return (long[])get(k);}
 public Set<String> getAllKeys(){return keySet();}public CompoundTag getCompound(String k){return (CompoundTag)get(k);}
''')
c(m+'nbt.Tag', 'interface Tag{int TAG_LONG=4,TAG_COMPOUND=10;}')
key='net/minecraft/nbt/CompoundTag.java'
STUB[key]=STUB[key].replace('extends HashMap<String,Object>', 'extends HashMap<String,Object> implements Tag')
c(f+'registries.ForgeRegistries', '''class ForgeRegistries{
 public static ForgeRegistries ITEMS=new ForgeRegistries(),BLOCKS=ITEMS;
 public ResourceLocation getKey(Object item){return new ResourceLocation(String.valueOf(item));}
 public boolean containsKey(ResourceLocation id){return true;}
}''')
c(m+'world.phys.Vec3', '''record Vec3(double x,double y,double z){
 public static Vec3 atCenterOf(BlockPos p){return new Vec3(p.x()+.5,p.y()+.5,p.z()+.5);}
 public static Vec3 atBottomCenterOf(BlockPos p){return atCenterOf(p);}
 public double distanceToSqr(Vec3 v){return (x-v.x)*(x-v.x)+(y-v.y)*(y-v.y)+(z-v.z)*(z-v.z);}
}''')
c(r+'vs2.VsPhysics', '''class VsPhysics{
 public static boolean isShipyardBlock(ServerLevel l,BlockPos p){return l.ships.containsKey(p);}
 public static Object shipAt(ServerLevel l,BlockPos p){return l.ships.get(p);}
 public static long shipId(Object o){return o==null?0:(long)o;}
 public static Object shipById(ServerLevel l,long id){return id;}
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object id,net.minecraft.world.phys.Vec3 p,boolean render){
   return new net.minecraft.world.phys.Vec3(p.x()-100,p.y(),p.z());
 }
}''')
c(m+'world.Container', '''interface Container {
 int getContainerSize();ItemStack getItem(int i);ItemStack removeItem(int i,int n);void setItem(int i,ItemStack s);
 default int getMaxStackSize(){return 64;}boolean canPlaceItem(int i,ItemStack stack);void setChanged();
}''')
c(m+'world.level.block.entity.ChestBlockEntity', '''class ChestBlockEntity extends BlockEntity implements net.minecraft.world.Container {
 public ItemStack cell=ItemStack.EMPTY;public boolean accept=true;
 public int getContainerSize(){return 1;} public ItemStack getItem(int i){return cell;}
 public boolean canPlaceItem(int i,ItemStack s){return accept;}public void setItem(int i,ItemStack s){cell=s;}
 public ItemStack removeItem(int i,int n){int take=Math.min(cell.n,n);cell.n-=take;return new ItemStack(cell.getItem(),take);}
 public void setChanged(){}
}''')
c(m+'world.level.block.entity.BarrelBlockEntity','class BarrelBlockEntity extends ChestBlockEntity{}')
c(r+'logistics.CheckNeighbor', '''class CheckNeighbor {
 static final String AMMO="radaraddon:rockets";
 static int checks;
 static void check(boolean ok,String what){if(!ok)throw new AssertionError(what);checks++;}
 static class Port extends Buffer {
   final ItemStack input=new ItemStack(AMMO,9);
   Port(){super(AMMO,32);}
   public int getSlots(){return 2;}
   public ItemStack getStackInSlot(int i){return i==0?input:stack;}
   public ItemStack extractItem(int i,int n,boolean sim){return i==0?ItemStack.EMPTY:super.extractItem(i,n,sim);}
 }
 public static void main(String[] args){
  for(boolean sea:new boolean[]{false,true}){
   SupplyBook.db.posts.clear();
   var player=new ServerPlayer();var level=player.level=new ServerLevel();var server=level.server=new MinecraftServer();
   server.owner=player;
   int x=sea?104:4;player.x=12;
   var core=new BlockPos(x,64,5);var at=core.offset(8,0,0);var out=at.relative(Direction.UP);
   var p=new SupplyPost(UUID.randomUUID(),player.id,false);SupplyBook.db.posts.put(p.id,p);
   var a=new SupplyAnchor();a.owner=p.owner;a.base=p.id;level.map.put(core,a);
   if(sea){
     p.airport=core;p.ship=5;p.zone[4]=SupplyZone.of(core.above(),core.offset(20,10,20));
     for(var pos:List.of(core,at,out))level.ships.put(pos,5L);
   }else{p.barracks=core;p.airport=core.offset(50,0,0);}
   var box=sea?new BarrelBlockEntity():new ChestBlockEntity();level.map.put(at,box);
   var terminal=new DispatchTerminalEntity();terminal.owner=player.id;terminal.pos=out;level.map.put(out,terminal);
   var port=new Port();terminal.handler=port;
   Runnable blocked=()->check(!Warehouse.pull(level,p)&&port.calls==0,"unauthorized or unavailable");
   blocked.run();
   level.denied=at;check(!Warehouse.mark(player,at),"deny registration");level.denied=null;
   check(Warehouse.mark(player,at)&&!Warehouse.mark(player,at),"single registration 8 blocks");
   for(var denied:List.of(core,at,out)){level.denied=denied;blocked.run();}level.denied=null;
   server.owner=null;blocked.run();server.owner=player;player.spectator=true;blocked.run();player.spectator=false;
   terminal.owner=UUID.randomUUID();blocked.run();terminal.owner=player.id;
   a.base=UUID.randomUUID();blocked.run();a.base=p.id;
   level.ships.put(out,8L);blocked.run();if(sea)level.ships.put(out,5L);else level.ships.remove(out);
   level.ships.put(at,8L);blocked.run();if(sea)level.ships.put(at,5L);else level.ships.remove(at);
   level.map.remove(out);level.map.put(out.above(),terminal);blocked.run();level.map.put(out,terminal);
   level.loaded=false;blocked.run();level.loaded=true;
   for(var key:List.of("Lock","LootTable")){box.tag.putString(key,"x");blocked.run();box.tag.clear();}
   p.hp=0;blocked.run();p.hp=100;
   box.accept=false;blocked.run();box.accept=true;
   box.cell=new ItemStack("stone",64);blocked.run();box.cell=ItemStack.EMPTY;
   for(var id:List.of("iron",SupplyRules.MATERIALS,SupplyRules.FUEL,"createbigcannons:big_cartridge")){
     port.stack=new ItemStack(id,10);blocked.run();
   }
   port.stack=new ItemStack(AMMO,32);p.stock.put(AMMO,SupplyRules.STOCK);blocked.run();
   p.stock.put(AMMO,SupplyRules.STOCK-2);
   check(Warehouse.pull(level,p)&&p.get(AMMO)==SupplyRules.STOCK&&port.stack.n==30&&box.cell.isEmpty(),"partial stock");
   p.stock.clear();box.cell=new ItemStack(AMMO,63);
   check(Warehouse.pull(level,p)&&p.get(AMMO)==64&&port.stack.n==29&&box.cell.isEmpty(),"single cell remaining");
   var hopper=port.extractItem(1,3,false);
   check(Warehouse.pull(level,p)&&!Warehouse.pull(level,p)&&p.get(AMMO)==90&&hopper.n==3&&port.stack.n==0,"no duplication");
   check(port.input.n==9&&player.bag.stack.n==5,"no ingredient or backpack pull");
   var far=at.offset(1,0,0);level.map.put(far,new ChestBlockEntity());if(sea)level.ships.put(far,5L);
   check(!Warehouse.mark(player,far),"reject 9 blocks");
   box.cell=new ItemStack(AMMO,5);port.stack=new ItemStack(AMMO,6);
   level.loaded=false;
   check(!Warehouse.pull(level,p)&&p.containers.contains(at.asLong()),"cold valid box retained");
   level.loaded=true;
   level.ships.put(at,8L);
   check(!Warehouse.pull(level,p)&&p.containers.contains(at.asLong())&&box.cell.n==5,"foreign hull cannot drain box");
   check(!Warehouse.mark(player,at),"transient mismatch cannot release registration");
   if(sea){
     level.ships.put(at,5L);level.ships.remove(core);
     check(!Warehouse.pull(level,p)&&p.containers.contains(at.asLong())&&box.cell.n==5,"ship anchor temporarily missing");
     level.ships.put(core,5L);
   }else level.ships.remove(at);
   if(sea)p.airport=core.offset(-1,0,0);else p.barracks=null;
   check(Warehouse.pull(level,p)&&p.containers.isEmpty(),"removed core retires registration");
   check(box.cell.n==5&&port.stack.n==6&&p.get(AMMO)==90,"no extraction after relocation");
   p.containers.add(at.asLong());level.loaded=false;
   check(Warehouse.pull(level,p)&&p.containers.isEmpty(),"cold stale registration cleared by coordinates");
   level.loaded=true;
   var next=new SupplyPost(UUID.randomUUID(),player.id,false);SupplyBook.db.posts.put(next.id,next);
   if(sea){next.airport=core;next.ship=5;}else next.barracks=core;
   p.containers.add(at.asLong());
   check(Warehouse.mark(player,at)&&p.containers.isEmpty()&&next.containers.contains(at.asLong()),"reassign before next poll");
   check(Warehouse.pull(level,next)&&next.get(AMMO)==5&&port.stack.n==6,"reconnected ordinary box");
   if(!sea){
    SupplyBook.db.posts.clear();
    var fob=new SupplyPost(UUID.randomUUID(),player.id,true);SupplyBook.db.posts.put(fob.id,fob);
    fob.core=at.offset(30,0,0);fob.zone[1]=SupplyZone.of(at,at.offset(10,8,10));
    box.cell=new ItemStack(AMMO,4);
    check(Warehouse.mark(player,at)&&Warehouse.pull(level,fob)&&fob.get(AMMO)==4&&port.stack.n==6,"FOB uses zone only");
   }
  }
  System.out.println("NeighborAmmoChecks PASS "+checks);
 }
}
class SupplyBook{
 static SupplyBook db=new SupplyBook();Map<UUID,SupplyPost> posts=new HashMap<>();
 static SupplyBook get(ServerLevel l){return db;}boolean locked(){return false;}void setDirty(){}
}
class SupplyAnchor extends BlockEntity{UUID base,owner;}
class PostSites{static boolean live(ServerLevel level){return true;}}
class SupplyUnit{
 UUID id;SupplyUnit(CompoundTag t){throw new AssertionError();}int type(){return 0;}CompoundTag save(){throw new AssertionError();}
}''')


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    scratch = Path(sys.argv[1]).resolve()
    scratch.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=scratch) as temp:
        root = Path(temp)
        paths = []
        for name, code in STUB.items():
            path = root / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(code, encoding='utf-8')
            paths.append(path)
        paths.extend(SRC / (n+'.java') for n in ('FactorySupply','FactoryInventory','FactoryBindings'))
        paths.extend(SRC.parent / 'logistics' / (n+'.java') for n in ('Warehouse','SupplyRules','SupplyZone','SupplyPost'))
        args=root/'javac.txt'
        args.write_text('\n'.join('"'+p.as_posix()+'"' for p in paths),encoding='utf-8')
        subprocess.run(['javac','-J-Xmx128m','-J-XX:ActiveProcessorCount=1','-proc:none','-encoding','UTF-8',
                        '-d',temp,'@'+str(args)],cwd=root,check=True)
        for probe in ('factory.Check','logistics.CheckNeighbor'):
            subprocess.run(['java','-Xmx64m','-XX:ActiveProcessorCount=1','-cp',temp,r+probe],cwd=root,check=True)


if __name__ == '__main__':
    main()
