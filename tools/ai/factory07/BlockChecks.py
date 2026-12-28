"""Use real SupplyModuleBlock and DispatchTerminalEntity with lightweight world, NBT and capability boundaries."""
import PaymentChecks as fixture
from PaymentChecks import m,f,r,c,STUB,SRC,Path,tempfile,subprocess
fixture.imports += """
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.item.context.*;
import net.minecraft.util.*;
import net.minecraftforge.common.util.*;
import net.minecraft.world.phys.shapes.*;
"""
for path in list(STUB):
    if not any(path.endswith('/'+n+'.java') for n in ['Direction','BlockPos','ItemStack','CompoundTag','ListTag','Tag','ResourceLocation','ResourceKey','MinecraftServer','BaseContainerBlockEntity','ExistingBlockEntities','IItemHandler']):
        del STUB[path]
for path in list(STUB):
    if path.endswith('/ItemStack.java'):
        STUB[path]=STUB[path].replace('public String getItem()', 'public ItemStack(net.minecraft.world.level.block.Block block){this("module",1);}public void save(CompoundTag tag){tag.putString("item",item);tag.putLong("count",n);}public String getItem()')
    if path.endswith('/CompoundTag.java'):
        STUB[path]=STUB[path].replace('public void putString','public CompoundTag getCompound(String key){return (CompoundTag)get(key);}public CompoundTag copy(){var c=new CompoundTag();c.putAll(this);return c;}public void putInt(String key,int n){put(key,n);}public void putString')
    if path.endswith('/IItemHandler.java'):
        STUB[path]=STUB[path].replace('ItemStack getStackInSlot','boolean isItemValid(int slot,ItemStack stack);int getSlotLimit(int i);ItemStack getStackInSlot')
c(m+'world.level.block.state.properties.IntegerProperty','record IntegerProperty(String k){public static IntegerProperty create(String name,int x,int y){return new IntegerProperty(name);}}')
c(m+'world.level.block.state.properties.BooleanProperty','record BooleanProperty(String k){public static BooleanProperty create(String name){return new BooleanProperty(name);}}')
c(m+'world.level.block.state.StateDefinition','class StateDefinition {public static class Builder<A,B>{public void add(Object... props){}}}')
c(m+'world.level.block.state.BlockState',"""record BlockState(Block getBlock,int index,boolean fuel,boolean in,boolean out) {
 static final Map<BlockState,BlockState> STATES=new HashMap<>();
 public boolean is(Block b){return b==getBlock;}
 public boolean isAir(){return getBlock==null;}
 public BlockState setValue(IntegerProperty p,int value){return inter(new BlockState(getBlock,value,fuel,in,out));}
 public BlockState setValue(BooleanProperty p,boolean value){return inter(new BlockState(getBlock,index,p.k().equals("fuel")?value:fuel,p.k().equals("input")?value:in,p.k().equals("output")?value:out));}
 public static BlockState inter(BlockState s){return STATES.computeIfAbsent(s,o->o);}
 public boolean getValue(BooleanProperty p){return fuel;} public int getValue(IntegerProperty p){return index;}
}""")
c(m+'world.level.material.PushReaction','enum PushReaction{BLOCK}')
c(m+'world.level.material.FluidState','class FluidState{}')
c(m+'world.level.block.SoundType','enum SoundType{METAL}')
c(m+'world.level.block.RenderShape','enum RenderShape{INVISIBLE}')
c(m+'world.level.BlockGetter','interface BlockGetter{}')
c(m+'util.RandomSource','class RandomSource{}')
c(m+'world.entity.player.Player',"""class Player{public boolean creative;public boolean isCreative(){return creative;}
 public boolean blockActionRestricted(Level level,BlockPos pos,Object mode){return false;}
 public boolean mayUseItemAt(BlockPos pos,Object face,ItemStack stack){return true;}}""")
c(m+'server.level.ServerPlayer','class ServerPlayer extends Player{public ServerPlayer gameMode=this;public Object getGameModeForPlayer(){return this;}}')
c(m+'world.phys.shapes.CollisionContext','class CollisionContext{public static CollisionContext empty(){return null;}public static CollisionContext of(Player p){return null;}}')
c(m+'world.level.block.Block',"""class Block{
 public static final int UPDATE_CLIENTS=2,UPDATE_KNOWN_SHAPE=16;
 public static class Properties{
 public static Properties of(){return new Properties();}public Properties strength(float a,float b){return this;}
 public Properties sound(SoundType t){return this;}public Properties noOcclusion(){return this;}public Properties pushReaction(PushReaction r){return this;}
 public Properties randomTicks(){return this;}public Properties noLootTable(){return this;}}
 public Block(Properties props){} public BlockState defaultBlockState(){return BlockState.inter(new BlockState(this,0,false,false,false));}
 public void onRemove(BlockState s,Level lv,BlockPos pos,BlockState next,boolean moving){}
 public void randomTick(BlockState s,ServerLevel lv,BlockPos pos,RandomSource rnd){}
 public void tick(BlockState s,ServerLevel lv,BlockPos pos,RandomSource rnd){}
 protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b){}
 public RenderShape getRenderShape(BlockState s){return null;}
 public ItemStack getCloneItemStack(BlockGetter lv,BlockPos pos,BlockState s){return null;}
 public boolean onDestroyedByPlayer(BlockState state,Level level,BlockPos pos,Player p,boolean harvest,FluidState fluid){return level.removeBlock(pos,false);}
}""")
c(m+'world.item.BlockItem',"""class BlockItem{public static class Properties{}
 public BlockItem(Block b,Properties p){} protected boolean placeBlock(BlockPlaceContext c,BlockState s){return c.getLevel().setBlock(c.getClickedPos(),s,3);}
}""")
c(m+'world.item.context.BlockPlaceContext','record BlockPlaceContext(Level getLevel,BlockPos getClickedPos,Player getPlayer){public Direction getClickedFace(){return Direction.UP;}public ItemStack getItemInHand(){return ItemStack.EMPTY;}}')
c(m+'world.level.Level',"""class Level implements BlockGetter{
 public boolean restoringBlockSnapshots;public Map<BlockPos,BlockState> cells=new HashMap<>();public Map<BlockPos,BlockEntity> map=new HashMap<>();
 public BlockPos forbidden,fail; public int drops,changes; public boolean loaded=true;
 public boolean isInWorldBounds(BlockPos pos){return true;} public Level getChunkSource(){return this;}
 public Level getChunkNow(int x,int z){return loaded?this:null;}public Level getWorldBorder(){return this;}
 public boolean isWithinBounds(BlockPos pos){return true;}public boolean isUnobstructed(BlockState s,BlockPos pos,CollisionContext ctx){return true;}
 public boolean mayInteract(Player p,BlockPos pos){return !pos.equals(forbidden);}
 public BlockState getBlockState(BlockPos p){return cells.getOrDefault(p,new BlockState(null,0,false,false,false));}
 public boolean setBlock(BlockPos p,BlockState s,int flags){if(p.equals(fail))return false;changes++;
 var before=getBlockState(p);cells.put(p,s);if(map.containsKey(p))map.get(p).state=s;
 if(!before.isAir())before.getBlock().onRemove(before,this,p,s,false);return true;}
 public boolean removeBlock(BlockPos p,boolean move){var old=cells.remove(p);if(old==null)return false;
 old.getBlock().onRemove(old,this,p,getBlockState(p),false);return true;}
 public boolean destroyBlock(BlockPos p,boolean drop,Player... who){if(!removeBlock(p,false))return false;if(drop)drops++;return true;}
}""")
c(m+'server.level.ServerLevel',"""class ServerLevel extends Level{
 public MinecraftServer getServer(){return new MinecraftServer();}public ResourceKey dimension(){return new ResourceKey(new ResourceLocation("main"));}
 public BlockPos scheduled;public void scheduleTick(BlockPos pos,Block b,int delay){scheduled=pos;}
}""")
c(f+'common.ForgeHooks','class ForgeHooks{public static boolean denied;public static int onBlockBreakEvent(Level lv,Object mode,Player p,BlockPos pos){return denied?-1:0;}}')
c(r+'vs2.VS2ReflectionHelper','class VS2ReflectionHelper{public static boolean isLiveMinecraftLevel(Level l){return true;}}')
c(r+'factory.FactoryBlocks',"""class FactoryBlocks{
 public static AtomicReference<Block> PART=new AtomicReference<>(new SupplyModuleBlock.Part()),FUEL=new AtomicReference<>(new SupplyModuleBlock()),
 MATERIALS=new AtomicReference<>(new SupplyModuleBlock()),TERMINAL=new AtomicReference<>(new Block(null));
 public static AtomicReference<Object> DISPATCH=new AtomicReference<>(new Object());}""")
c(f+'common.capabilities.Capability','class Capability<T>{}')
c(f+'common.capabilities.ForgeCapabilities','class ForgeCapabilities{public static Capability<IItemHandler> ITEM_HANDLER=new Capability<>();}')
c(f+'common.util.LazyOptional',"""class LazyOptional<T>{
 private java.util.function.Supplier<T> supplier;private T value;private boolean valid=true;
 public static <T> LazyOptional<T> of(java.util.function.Supplier<T> get){LazyOptional<T> l=new LazyOptional<>();l.supplier=get;return l;}
 public T get(){if(!valid)throw new RuntimeException();if(value==null)value=supplier.get();return value;}
 public boolean isPresent(){return valid;}public void invalidate(){valid=false;}public <R> LazyOptional<R> cast(){return (LazyOptional<R>)this;}}""")
c(m+'world.level.block.entity.BlockEntity',"""class BlockEntity{
 public Level level; public BlockPos worldPosition;public BlockState state;
 public BlockEntity(Object type,BlockPos p,BlockState s){worldPosition=p;state=s;}
 public BlockEntity(){}
 public boolean onlyOpCanSetNbt(){return false;}public void setChanged(){}public boolean isRemoved(){return false;}
 protected void saveAdditional(CompoundTag tag){}public void load(CompoundTag tag){}public void onLoad(){}
 public BlockState getBlockState(){return state;}
 public <T> LazyOptional<T> getCapability(Capability<T> cap,Direction side){return null;}
 public void invalidateCaps(){}public void reviveCaps(){}
}""")
c(m+'world.Containers','class Containers{public static int dropped;public static void dropItemStack(Level level,double x,double y,double z,ItemStack s){dropped+=s.n;}}')
c(f+'items.ItemStackHandler',"""class ItemStackHandler implements IItemHandler {
 protected List<ItemStack> stacks;public ItemStackHandler(int size){stacks=new ArrayList<>(Collections.nCopies(size,ItemStack.EMPTY));}
 public int getSlots(){return stacks.size();}public int getSlotLimit(int i){return 64;}
 public ItemStack getStackInSlot(int i){return stacks.get(i);}
 public boolean isItemValid(int slot,ItemStack s){return true;}
 public ItemStack insertItem(int i,ItemStack goods,boolean sim){if(!isItemValid(i,goods))return goods;
 int count=Math.min(64-stacks.get(i).n,goods.n);if(!sim&&count>0){stacks.set(i,new ItemStack(goods.getItem(),stacks.get(i).n+count));onContentsChanged(i);}
 return new ItemStack(goods.getItem(),goods.n-count);}
 public ItemStack extractItem(int i,int n,boolean sim){var s=stacks.get(i);int count=Math.min(n,s.n);
 if(!sim&&count>0){stacks.set(i,new ItemStack(s.getItem(),s.n-count));onContentsChanged(i);}
 return new ItemStack(s.getItem(),count);}
 protected void onContentsChanged(int i){}
 public CompoundTag serializeNBT(){var t=new CompoundTag();t.put("slots",new ArrayList<>(stacks));return t;}
 public void deserializeNBT(CompoundTag t){stacks=(List<ItemStack>)t.get("slots");}
}""")
c(f+'items.ItemHandlerHelper','class ItemHandlerHelper{public static ItemStack insertItemStacked(IItemHandler h,ItemStack s,boolean sim){for(int i=0;i<h.getSlots()&&!s.isEmpty();i++)s=h.insertItem(i,s,sim);return s;}}')
c(r+'factory.DispatchTerminalBlock','class DispatchTerminalBlock{public static BooleanProperty INPUT=new BooleanProperty("input"),OUTPUT=new BooleanProperty("output");}')
c(r+'factory.FactorySupply','class FactorySupply{public static boolean isMaterial(ItemStack s){return s.is("iron");}}')
c(r+'factory.Check',"""class Check {
 static int n;static void check(boolean b){if(!b)throw new AssertionError("check "+(n+1));n++;}
 public static void main(String[] args){
 var p=new ServerPlayer();var base=new BlockPos(15,80,15);
 for(var b:List.of(FactoryBlocks.MATERIALS.get(),FactoryBlocks.FUEL.get())){
 var item=new SupplyModuleBlock.ModuleItem(b);var anchor=b.defaultBlockState();
 for(int i=1;i<=7;i++){
 var cell=SupplyModuleBlock.offset(base,i,1);check(SupplyModuleBlock.offset(cell,i,-1).equals(base));
 var lv=new ServerLevel();var context=new BlockPlaceContext(lv,base,p);
 lv.forbidden=cell;check(!item.placeBlock(context,anchor)&&lv.cells.isEmpty());lv.forbidden=null;
 lv.fail=cell;check(!item.placeBlock(context,anchor)&&lv.cells.isEmpty()&&lv.drops==0);lv.fail=null;
 lv.cells.put(cell,FactoryBlocks.TERMINAL.get().defaultBlockState());check(!item.placeBlock(context,anchor)&&lv.cells.size()==1);
 lv.cells.clear();lv.loaded=false;check(!item.placeBlock(context,anchor)&&lv.cells.isEmpty());lv.loaded=true;
 check(item.placeBlock(context,anchor)&&lv.cells.size()==8&&lv.getBlockState(base)==anchor);
 var child=lv.getBlockState(cell);check(child.index()==i && child.fuel()==(b==FactoryBlocks.FUEL.get()));
 lv.forbidden=base;check(!child.getBlock().onDestroyedByPlayer(child,lv,cell,p,true,null)&&lv.cells.size()==8);
 lv.forbidden=null;net.minecraftforge.common.ForgeHooks.denied=true;
 check(!child.getBlock().onDestroyedByPlayer(child,lv,cell,p,true,null)&&lv.cells.size()==8);
 net.minecraftforge.common.ForgeHooks.denied=false;
 check(child.getBlock().onDestroyedByPlayer(child,lv,cell,p,true,null)&&lv.cells.isEmpty()&&lv.drops==1);
 p.creative=true;check(item.placeBlock(context,anchor));
 check(child.getBlock().onDestroyedByPlayer(child,lv,cell,p,true,null)&&lv.cells.isEmpty()&&lv.drops==1);p.creative=false;
 check(item.placeBlock(context,anchor));
 var replacement=FactoryBlocks.TERMINAL.get().defaultBlockState();lv.setBlock(cell,replacement,3);check(base.equals(lv.scheduled));
 b.tick(anchor,lv,base,null);check(lv.cells.size()==1&&lv.getBlockState(cell)==replacement&&lv.drops==2);
 lv.cells.clear();lv.cells.put(cell,child);lv.loaded=false;child.getBlock().randomTick(child,lv,cell,null);check(lv.cells.size()==1);
 lv.loaded=true;child.getBlock().randomTick(child,lv,cell,null);check(lv.cells.isEmpty()&&lv.drops==2);
 }}
 int parts=n;
 var level=new ServerLevel();var state=FactoryBlocks.TERMINAL.get().defaultBlockState();
 var terminal=new DispatchTerminalEntity(base,state);level.map.put(base,terminal);terminal.level=level;
 var owner=UUID.randomUUID();terminal.place(owner,"  工厂一号  ");check(terminal.name().equals("工厂一号"));
 var cap=terminal.getCapability(ForgeCapabilities.ITEM_HANDLER,Direction.WEST).get();check(cap.getSlots()==18);
 var iron=new ItemStack("iron",32);var invalid=new ItemStack("fake",8);
 check(cap.insertItem(0,invalid,false).n==8 && cap.insertItem(9,iron,false).n==32 && level.changes==0);
 check(cap.insertItem(0,iron,true).n==0&&cap.getStackInSlot(0).isEmpty()&&level.changes==0);
 check(cap.insertItem(0,iron,false).n==0&&cap.getStackInSlot(0).n==32&&level.changes==1);
 check(cap.insertItem(0,iron,false).n==0&&cap.getStackInSlot(0).n==64&&level.changes==1);
 check(cap.extractItem(0,64,false).isEmpty());cap.getStackInSlot(0).n=0;check(cap.getStackInSlot(0).n==64);
 check(terminal.ingredients().extractItem(0,64,false).n==64&&level.changes==2);
 check(terminal.receive(new ItemStack("weapon",580))==4&&level.changes==3);
 check(cap.extractItem(9,64,true).n==64&&cap.extractItem(9,64,false).n==64&&level.changes==3);
 CompoundTag nbt=new CompoundTag();terminal.saveAdditional(nbt);nbt.putString("id","radaraddon:logistics_dispatch_terminal");
 var fresh=new DispatchTerminalEntity(base,state);fresh.load(nbt);fresh.level=level;level.map.put(base,fresh);fresh.onLoad();
 check(fresh.id().equals(terminal.id())&&fresh.owner().equals(owner)&&fresh.name().equals("工厂一号"));
 check(cap.extractItem(10,10,false).isEmpty());
 var unsided=fresh.getCapability(ForgeCapabilities.ITEM_HANDLER,null).get();check(unsided.getStackInSlot(10).n==64);
 var view=new CompoundTag();fresh.preview(view);check(view.getList("input",10).size()==9&&view.getList("output",10).size()==9);
 fresh.invalidateCaps();fresh.reviveCaps();check(unsided.extractItem(10,64,false).isEmpty());
 var cap2=fresh.getCapability(ForgeCapabilities.ITEM_HANDLER,Direction.UP).get();check(cap2.insertItem(0,iron,false).isEmpty());
 fresh.spill(level);fresh.spill(level);check(net.minecraft.world.Containers.dropped==8*64+32&&cap2.extractItem(10,64,false).isEmpty());
 System.out.println(parts+" module and "+(n-parts)+" terminal assertions passed");
 }
}""")
with tempfile.TemporaryDirectory(dir=Path(__file__).parent) as tmp:
    root=Path(tmp)
    paths=[]
    for name,text in STUB.items():
        path=root/name
        path.parent.mkdir(parents=True,exist_ok=True)
        path.write_text(text,encoding='utf-8')
        paths.append(path)
    paths.extend(SRC/(name+'.java') for name in ['DispatchTerminalEntity','SupplyModuleBlock'])
    args=root/'javac.txt'
    args.write_text('\n'.join('"'+p.as_posix()+'"' for p in paths),encoding='utf-8')
    subprocess.run(['javac','-J-Xmx160m','-J-XX:+UseSerialGC','-proc:none','-encoding','UTF-8','-d',str(root),'@'+str(args)],check=True)
    subprocess.run(['java','-Xmx80m','-XX:+UseSerialGC','-cp',str(root),r+'factory.Check'],check=True)
