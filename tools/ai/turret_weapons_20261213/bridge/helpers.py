FACADES.update({
'com/yourname/radaraddon/contraption/weapon/SimBlock': '''
public class SimBlock extends net.minecraft.world.level.block.Block implements net.minecraft.world.level.block.EntityBlock {
 public int creations;public SimBlock(String name){super(name);}
 public net.minecraft.world.level.block.entity.BlockEntity newBlockEntity(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){
  if(s.front())return null;creations++;return new SimBe(p,s);}
}''',
'com/yourname/radaraddon/contraption/weapon/SimBe': '''
public class SimBe extends net.minecraft.world.level.block.entity.BlockEntity implements net.minecraft.world.Container {
 public final net.minecraft.world.item.ItemStack[] items={new net.minecraft.world.item.ItemStack(0),new net.minecraft.world.item.ItemStack(0)};public boolean fail,clamp;
 public SimBe(net.minecraft.core.BlockPos p,net.minecraft.world.level.block.state.BlockState s){super(p,s);}
 public int getContainerSize(){return items.length;}public net.minecraft.world.item.ItemStack getItem(int i){return items[i];}
 public void setItem(int i,net.minecraft.world.item.ItemStack s){if(fail&&i==1)throw new IllegalStateException("injected setter failure");items[i]=clamp?new net.minecraft.world.item.ItemStack(Math.min(1,s.count)):s;ContraptionWeapons.changed(this);}
 @Override public net.minecraft.nbt.CompoundTag saveWithFullMetadata(){var t=super.saveWithFullMetadata();for(int i=0;i<items.length;i++)t.putInt("item"+i,items[i].count);return t;}
 @Override public void load(net.minecraft.nbt.CompoundTag t){super.load(t);for(int i=0;i<items.length;i++)items[i]=new net.minecraft.world.item.ItemStack(t.getInt("item"+i));}
}''',
'com/yourname/radaraddon/contraption/weapon/SimInventory': '''
public class SimInventory implements net.minecraftforge.items.IItemHandlerModifiable {
 private final net.minecraft.world.item.ItemStack[] items;
 public SimInventory(int... counts){items=new net.minecraft.world.item.ItemStack[counts.length];for(int i=0;i<counts.length;i++)items[i]=new net.minecraft.world.item.ItemStack(counts[i]);}
 public int getSlots(){return items.length;}public net.minecraft.world.item.ItemStack getStackInSlot(int n){return items[n];}
 public void setStackInSlot(int n,net.minecraft.world.item.ItemStack s){items[n]=s;}
}''',
'com/yourname/radaraddon/contraption/weapon/SimDevice': '''
public class SimDevice implements WeaponDevice {
 public int ticks,clicks;public net.minecraft.core.BlockPos lastRoot;
 public boolean supports(net.minecraft.world.level.block.state.BlockState s){return s.getBlock().name.equals("gun")||s.getBlock().name.equals("legacy");}
 public boolean permitsMissingNbt(net.minecraft.world.level.block.state.BlockState s){return s.getBlock().name.equals("legacy");}
 public void tick(WeaponMount m){ticks++;m.blockEntity().ticks++;}
 public boolean interact(WeaponMount m,net.minecraft.world.entity.player.Player p,net.minecraft.world.InteractionHand h,net.minecraft.core.Direction s){
  clicks++;lastRoot=m.local();if(ContraptionWeapons.current(m.level())!=m)throw new AssertionError("interaction missing scope");return true;}
 public net.minecraft.core.BlockPos interactionRoot(net.minecraft.world.level.block.state.BlockState s,net.minecraft.core.BlockPos p){return s.front()?p.relative(net.minecraft.core.Direction.WEST):p;}
}''',
})

