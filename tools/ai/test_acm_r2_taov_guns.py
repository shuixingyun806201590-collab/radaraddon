"""Run real TAOV magazine adapter with bounded physical inventory/world fixtures.
Native TAOV poll/geometry signatures and bytecode are separately checked against installed 0.7.21.
"""
from pathlib import Path
import tempfile,subprocess
from test_acm_r2_mounted_guns import S as BASE, P, JAVA, SRC
S=dict(BASE)
S[P+'rcws/RcwsStationBlockEntity.java']=S[P+'rcws/RcwsStationBlockEntity.java'].replace('private void setChanged()', 'public void setChanged()')
S[P+'deadlystrike/DsLaunchContext.java']=S[P+'deadlystrike/DsLaunchContext.java'].replace('public class DsLaunchContext {','public class DsLaunchContext {public static final String NBT_HOST_SHIP="host";')
def stub(path,body):
 pkg,_=path.rsplit('/',1);S[path+'.java']='package '+pkg.replace('/','.')+'; '+body
S['net/minecraft/core/BlockPos.java']=S['net/minecraft/core/BlockPos.java'].replace('public long asLong()', 'public BlockPos offset(BlockPos p){return new BlockPos(x+p.x,y+p.y,z+p.z);}public long asLong()')
S['net/minecraft/world/level/block/entity/BlockEntity.java']=S['net/minecraft/world/level/block/entity/BlockEntity.java'].replace('public net.minecraft.core.BlockPos getBlockPos()', 'public net.minecraft.world.level.Level getLevel(){return null;}public void setChanged(){}public net.minecraft.core.BlockPos getBlockPos()')
S['net/minecraft/world/entity/Entity.java']=S['net/minecraft/world/entity/Entity.java'].replace('public void setPos(double', 'private net.minecraft.world.phys.Vec3 velocity=net.minecraft.world.phys.Vec3.ZERO;public net.minecraft.world.phys.Vec3 getDeltaMovement(){return velocity;}public void setDeltaMovement(net.minecraft.world.phys.Vec3 v){velocity=v;}public void setPos(net.minecraft.world.phys.Vec3 v){}public void setPos(double')
S['net/minecraft/server/level/ServerLevel.java']=S['net/minecraft/server/level/ServerLevel.java'].replace('public long tick=100;', 'public com.verr1.taov.blocks.gun.ammo.GunAmmoBlockEntity magazine;public net.minecraft.world.level.block.entity.BlockEntity extra,extra2;public int emitted;public boolean editOnReject;public long tick=100;').replace('return admit;}','if(!admit&&editOnReject)magazine.inv.setStackInSlot(0,new net.minecraft.world.item.ItemStack(new net.minecraft.world.item.Item(false),64));if(admit)emitted++;return admit;}').replace('public long getGameTime()', 'public net.minecraft.world.entity.Entity getEntity(java.util.UUID id){return null;}public boolean hasChunkAt(net.minecraft.core.BlockPos p){return true;}public long getGameTime()')
S['net/minecraft/world/entity/projectile/Projectile.java']=S['net/minecraft/world/entity/projectile/Projectile.java'].replace('public void shoot(double x,double y,double z,float speed,float spread){}','public void shoot(double x,double y,double z,float speed,float spread){setDeltaMovement(new net.minecraft.world.phys.Vec3(x,y,z).normalize().scale(speed));}')
stub('net/minecraft/nbt/CompoundTag',"""public class CompoundTag {
 private final java.util.Map<String,Object> m=new java.util.HashMap<>();public net.minecraft.world.item.Item refItem;public int refCount;
 public void putLong(String k,long v){m.put(k,v);}public long getLong(String k){return ((Number)m.getOrDefault(k,0L)).longValue();}
 public void putString(String k,String v){m.put(k,v);}public String getString(String k){return (String)m.getOrDefault(k,"");}
 public void putInt(String k,int v){m.put(k,v);}public int getInt(String k){return ((Number)m.getOrDefault(k,0)).intValue();}
 public void putDouble(String k,double v){m.put(k,v);}public double getDouble(String k){return ((Number)m.getOrDefault(k,0d)).doubleValue();}
 public boolean contains(String k){return m.containsKey(k);}public void remove(String k){m.remove(k);}public void put(String k,CompoundTag n){m.put(k,n);}public CompoundTag getCompound(String k){return (CompoundTag)m.get(k);}
}""")
stub('net/minecraft/world/item/Item','public class Item {public final boolean ammo;public Item(boolean a){ammo=a;}}')
stub('net/minecraft/world/item/ItemStack',"""public class ItemStack {
 public static final ItemStack EMPTY=new ItemStack(null,0);private final Item item;private int count;
 public ItemStack(Item i,int n){item=i;count=n;}public boolean isEmpty(){return count<=0||item==null;}public Item getItem(){return item;}
 public int getCount(){return count;}public ItemStack copy(){return new ItemStack(item,count);}public void shrink(int n){count=Math.max(0,count-n);}public void setCount(int n){count=n;}
 public static boolean isSameItemSameTags(ItemStack a,ItemStack b){return a.item==b.item;}
 public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag n){n.refItem=item;n.refCount=count;return n;}
 public static ItemStack of(net.minecraft.nbt.CompoundTag n){return new ItemStack(n.refItem,n.refCount);}
}""")
stub('net/minecraftforge/items/IItemHandler','public interface IItemHandler {int getSlots();net.minecraft.world.item.ItemStack getStackInSlot(int s);net.minecraft.world.item.ItemStack insertItem(int s,net.minecraft.world.item.ItemStack i,boolean simulate);}')
stub('net/minecraftforge/items/IItemHandlerModifiable',"""public interface IItemHandlerModifiable extends IItemHandler {
 int getSlots();net.minecraft.world.item.ItemStack getStackInSlot(int s);void setStackInSlot(int s,net.minecraft.world.item.ItemStack i);net.minecraft.world.item.ItemStack insertItem(int s,net.minecraft.world.item.ItemStack i,boolean simulate);
}""")
stub('net/minecraftforge/items/ItemHandlerHelper',"""public class ItemHandlerHelper {
 public static net.minecraft.world.item.ItemStack insertItemStacked(IItemHandlerModifiable inv,net.minecraft.world.item.ItemStack item,boolean simulate){for(int s=0;s<inv.getSlots();s++){item=inv.insertItem(s,item,simulate);if(item.isEmpty())break;}return item;}
}""")
stub(P+'world/ExistingBlockEntities',"""public class ExistingBlockEntities {
 public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return l.magazine;}
 public static void forEachBox(net.minecraft.server.level.ServerLevel l,int a,int b,int c,int d,int e,int f,java.util.function.Consumer<net.minecraft.world.level.block.entity.BlockEntity> cb){if(l.station!=null)cb.accept(l.station);if(l.extra!=null)cb.accept(l.extra);if(l.extra2!=null)cb.accept(l.extra2);}
}""")
stub(P+'vs2/VsPhysics',"""public class VsPhysics {
 public static net.minecraft.world.phys.Vec3 pointToWorld(Object s,net.minecraft.world.phys.Vec3 v,boolean r){return v;}
 public static net.minecraft.world.phys.Vec3 directionToWorld(Object s,net.minecraft.world.phys.Vec3 v,boolean r){return v;}
 public static net.minecraft.world.phys.Vec3 pointVelocity(Object s,net.minecraft.world.phys.Vec3 v){return net.minecraft.world.phys.Vec3.ZERO;}
}""")
stub(P+'deadlystrike/DsShotReceipts','public class DsShotReceipts {public static long admitted(net.minecraft.server.level.ServerLevel l,long h,long t,java.util.UUID body,String weapon){return 0;}}')
stub(P+'deadlystrike/DsLearnHits','public class DsLearnHits {public static void stamp(net.minecraft.world.entity.Entity e,long s){}}')
stub(P+'RadarAddonMod','public class RadarAddonMod {public static final Log LOGGER=new Log();public static class Log {public void warn(String s,Object...a){}}}')
stub('com/verr1/taov/blocks/gun/single/GunBlockEntity',"""public class GunBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 private final net.minecraft.server.level.ServerLevel level;public boolean nativeControl;private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();
 public GunBlockEntity(net.minecraft.server.level.ServerLevel l){level=l;}public net.minecraft.world.level.Level getLevel(){return level;}
 public net.minecraft.core.BlockPos trackedAmmoOffset(){return new net.minecraft.core.BlockPos(1,0,0);}public boolean shouldFire(){return nativeControl;}
 public net.minecraft.world.phys.Vec3 tossPosition(){return net.minecraft.world.phys.Vec3.ZERO;}public net.minecraft.world.phys.Vec3 tossVelocity(){return new net.minecraft.world.phys.Vec3(20,0,0);}
 public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}
}""")
stub('com/verr1/taov/blocks/gun/ammo/GunAmmoInventory',"""public class GunAmmoInventory implements net.minecraftforge.items.IItemHandlerModifiable {
 public net.minecraft.world.item.ItemStack item;public GunAmmoInventory(net.minecraft.world.item.ItemStack s){item=s;}
 public static boolean isAmmo(net.minecraft.world.item.Item i){return i!=null&&i.ammo;}public int getSlots(){return 1;}
 public net.minecraft.world.item.ItemStack getStackInSlot(int s){return item;}public void setStackInSlot(int s,net.minecraft.world.item.ItemStack i){item=i;}
 public net.minecraft.world.item.ItemStack insertItem(int s,net.minecraft.world.item.ItemStack i,boolean sim){if(item.isEmpty()){if(!sim)item=i;return net.minecraft.world.item.ItemStack.EMPTY;}return i;}
}""")
stub('com/verr1/taov/blocks/gun/ammo/GunAmmoBlockEntity',"""public class GunAmmoBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity {
 public final GunAmmoInventory inv;public final net.minecraft.server.level.ServerLevel level;public boolean factoryReject;
 private final net.minecraft.nbt.CompoundTag data=new net.minecraft.nbt.CompoundTag();public GunAmmoBlockEntity(net.minecraft.server.level.ServerLevel l,int n){level=l;inv=new GunAmmoInventory(new net.minecraft.world.item.ItemStack(new net.minecraft.world.item.Item(true),n));}
 public net.minecraftforge.items.IItemHandler inventory(){return inv;}public net.minecraft.nbt.CompoundTag getPersistentData(){return data;}
 public rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile poll(){if(inv.item.isEmpty())return null;inv.item.shrink(1);return factoryReject?null:new rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile();}
}""")
H="""
import com.yourname.radaraddon.deadlystrike.*;import com.verr1.taov.blocks.gun.single.*;import com.verr1.taov.blocks.gun.ammo.*;
import net.minecraft.server.level.ServerLevel;import net.minecraft.world.phys.Vec3;
public class TaovGunProbe {
 static int n;static void ck(boolean b,String m){n++;if(!b)throw new AssertionError(m);}
 public static void main(String[]a){
  var l=new ServerLevel();var gun=new GunBlockEntity(l);l.extra=gun;l.magazine=new GunAmmoBlockEntity(l,2);
  ck(DsMountedGuns.ammunition(l,l)==2,"native linked magazine observed");l.extra2=new GunBlockEntity(l);
  ck(DsMountedGuns.ammunition(l,l)==2,"shared magazine is counted once");l.extra2=null;
  l.admit=false;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.magazine.inv.item.getCount()==2,"rejected CBC body refunds actual extracted item");
  l.admit=true;l.magazine.factoryReject=true;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.magazine.inv.item.getCount()==2,"factory failure refunds native poll");l.magazine.factoryReject=false;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==1&&l.magazine.inv.item.getCount()==1&&l.emitted==1,"one magazine item emits one native CBC body");
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.magazine.inv.item.getCount()==1,"same tick cannot double-fire");
  l.tick++;gun.nativeControl=true;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0,"existing native control retains ownership");gun.nativeControl=false;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(0,100,0))==0,"fixed native gun cannot slew outside bore");
  l.admit=false;l.editOnReject=true;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0&&l.magazine.inv.item.getCount()==64&&l.magazine.getPersistentData().contains("radaraddon_ds_reserved_round"),"reentrant inventory edit preserved, real refund reserved");
  l.editOnReject=false;l.admit=true;l.magazine.inv.item=net.minecraft.world.item.ItemStack.EMPTY;
  ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==1&&!l.magazine.getPersistentData().contains("radaraddon_ds_reserved_round"),"retry settles the exact reserved item before firing");
  l.tick++;ck(DsMountedGuns.fire(l,l,7,new Vec3(100,0,0))==0,"native magazine cannot regenerate ammunition");
  System.out.println("PASS "+n+" real TAOV gun adapter assertions");
 }
}
"""
files=dict(S)
for rel in ['deadlystrike/DsMountedGuns.java','deadlystrike/DsPhysicalGunProvider.java','deadlystrike/DsTaovGuns.java','rcws/RcwsBallistics.java']:files[P+rel]=(SRC/rel).read_text(encoding='utf-8')
for p in (SRC/'deadlystrike/learn').glob('*.java'):files[P+'deadlystrike/learn/'+p.name]=p.read_text(encoding='utf-8')
files['TaovGunProbe.java']=H
with tempfile.TemporaryDirectory(prefix='taov-gun-') as d:
 paths=[]
 for name,body in files.items():
  p=Path(d)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(body,encoding='utf-8');paths.append(str(p))
 c=subprocess.run([str(JAVA/'javac.exe'),'-encoding','UTF-8','-d',d,*paths],capture_output=True,text=True)
 if c.returncode:raise RuntimeError(c.stderr)
 r=subprocess.run([str(JAVA/'java.exe'),'-ea','-cp',d,'TaovGunProbe'],capture_output=True,text=True);print(r.stdout+r.stderr,end='')
 if r.returncode:raise SystemExit(r.returncode)
