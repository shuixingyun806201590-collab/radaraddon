"""Actual ECS inventory and packet code; launcher/world/item boundaries are fixtures."""
import test_ecs_radar as base

f=base.tree()
def add(name, body):
 pkg,_,cls=name.rpartition('.')
 f[name.replace('.','/')+'.java']='package '+pkg+';\n'+body
add('net.minecraft.world.item.Item','public record Item(String id,String getDescriptionId,boolean supported){}')
add('net.minecraft.world.item.ItemStack','public record ItemStack(Item getItem,int getCount){}')
add('net.minecraft.world.Container','public interface Container {int getContainerSize();net.minecraft.world.item.ItemStack getItem(int slot);}')
add('com.yourname.radaraddon.world.ExistingBlockEntities','''public class ExistingBlockEntities {
 public static final java.util.Map<net.minecraft.core.BlockPos,net.minecraft.world.level.block.entity.BlockEntity> entries=new java.util.HashMap<>();
 public static net.minecraft.world.level.block.entity.BlockEntity get(net.minecraft.world.level.Level l,net.minecraft.core.BlockPos p){return entries.get(p);}
}''')
add('net.minecraftforge.registries.ForgeRegistries','''public class ForgeRegistries {
 public static final ForgeRegistries ITEMS=new ForgeRegistries(),ENTITY_TYPES=ITEMS;
 public String getKey(Object o){return o instanceof net.minecraft.world.item.Item i?i.id():"test:agm";}
}''')
add('com.yourname.radaraddon.bread.block.entity.GroundmissilelauncherheadBlockEntity','''public class GroundmissilelauncherheadBlockEntity extends net.minecraft.world.level.block.entity.BlockEntity implements net.minecraft.world.Container {
 public int cooldown;public net.minecraft.world.item.ItemStack[] stacks;
 public GroundmissilelauncherheadBlockEntity(net.minecraft.world.item.ItemStack... s){super(null,net.minecraft.core.BlockPos.ZERO,null);stacks=s;}
 public int getCooldown(){return cooldown;}public int getContainerSize(){return stacks.length;}public net.minecraft.world.item.ItemStack getItem(int i){return stacks[i];}
}''')
add('com.yourname.radaraddon.aps.ApsFireControl','''public class ApsFireControl {
 public static java.util.List<ApsCellStatus> findReadyCells(net.minecraft.server.level.ServerLevel l,net.minecraft.core.BlockPos p){return java.util.List.of();}
 public static boolean isAntimissileStack(net.minecraft.world.item.ItemStack s){return s.getCount()>0&&s.getItem().supported();}
}''')
f[base.BASE+'vs2/VsPhysics.java']=f[base.BASE+'vs2/VsPhysics.java'].replace('return null;}public static long shipId(Object s){return 0;}', 'return p.getY()==99?Long.valueOf(2):null;}public static long shipId(Object s){return s==null?0:2;}')
for rel in ('aps/EcsWeaponInventory.java','aps/ApsCellStatus.java'):
 f[base.BASE+rel]=(base.ROOT/'src/main/java'/base.BASE/rel).read_text(encoding='utf-8')
f['EcsInventoryHarness.java']=r'''
import java.util.*;import com.yourname.radaraddon.aps.*;import com.yourname.radaraddon.network.*;import com.yourname.radaraddon.world.*;
import com.yourname.radaraddon.bread.block.entity.*;import net.minecraft.core.*;import net.minecraft.world.item.*;import net.minecraft.server.level.*;import net.minecraft.world.phys.*;import net.minecraft.network.*;
public class EcsInventoryHarness {
 static int n;static void check(boolean b,String s){n++;if(!b)throw new AssertionError(s);}
 static void bad(byte[] b){try{MissileWarningDataPacket.decode(new FriendlyByteBuf(b));throw new AssertionError("malformed accepted");}catch(IllegalArgumentException|java.nio.BufferUnderflowException expected){n++;}}
 public static void main(String[] args){
 var l=new ServerLevel();var a=new BlockPos(1,0,0);var b=new BlockPos(2,0,0);var other=new BlockPos(1,99,0);
 var item=new Item("test:interceptor","item.test.interceptor",true);var agm=new Item("test:agm","item.test.agm",false);
 var ca=new GroundmissilelauncherheadBlockEntity(new ItemStack(item,3),new ItemStack(item,2),new ItemStack(agm,64));
 var cb=new GroundmissilelauncherheadBlockEntity(new ItemStack(item,4));cb.cooldown=30;
 ExistingBlockEntities.entries.put(a,ca);ExistingBlockEntities.entries.put(b,cb);ExistingBlockEntities.entries.put(other,cb);
 var cells=List.of(new ApsCellStatus(a,999,99,true),new ApsCellStatus(b,999,0,true),new ApsCellStatus(a,999,0,true),new ApsCellStatus(other,999,0,true));
 var w=EcsWeaponInventory.read(l,BlockPos.ZERO,cells);check(w.size()==1,"exclude unsupported and duplicate cells");check(w.get(0).loaded()==9&&w.get(0).ready()==5&&w.get(0).cooling()==4,"live inventory and cooldown override stale cache; exclude foreign ship");
 cb.cooldown=0;check(EcsWeaponInventory.read(l,BlockPos.ZERO,cells).get(0).ready()==9,"cooldown expiry");
 ExistingBlockEntities.entries.remove(a);check(EcsWeaponInventory.read(l,BlockPos.ZERO,cells).get(0).loaded()==4,"unloaded launcher excluded");
 cb.stacks=new ItemStack[0];check(EcsWeaponInventory.read(l,BlockPos.ZERO,cells).isEmpty(),"removed ammunition never remains cached");
 cb.stacks=new ItemStack[]{new ItemStack(item,Integer.MAX_VALUE),new ItemStack(item,Integer.MAX_VALUE)};check(EcsWeaponInventory.read(l,BlockPos.ZERO,cells).get(0).loaded()==EcsWeaponStock.MAX_ROUNDS,"malformed huge stock bounded without overflow");
 cb.stacks=new ItemStack[]{new ItemStack(item,2),new ItemStack(new Item("test:other_interceptor","item.test.other",true),3)};check(EcsWeaponInventory.read(l,BlockPos.ZERO,cells).size()==2,"different supported IDs retain distinct rows");
 var packet=new MissileWarningDataPacket(BlockPos.ZERO,Vec3.ZERO,List.of(),1000,2,5,2,true,EcsSensorState.ACTIVE,a,"TEST",Vec3.ZERO,900,0,w);
 var out=new FriendlyByteBuf();MissileWarningDataPacket.encode(packet,out);byte[] bytes=out.bytes();var back=MissileWarningDataPacket.decode(new FriendlyByteBuf(bytes));check(back.weapons.equals(w),"stock codec roundtrip");
 for(int i=0;i<bytes.length;i++)bad(Arrays.copyOf(bytes,i));
 byte[] corrupt=bytes.clone();corrupt[corrupt.length-1]=100;bad(corrupt);
 var empty=new MissileWarningDataPacket(BlockPos.ZERO,Vec3.ZERO,List.of(),1000,2,0,0,true);var eout=new FriendlyByteBuf();MissileWarningDataPacket.encode(empty,eout);corrupt=eout.bytes();corrupt[corrupt.length-1]=17;bad(corrupt);
 System.out.println("PASS ECS inventory "+n+" assertions (actual inventory/codec with explicit game boundaries)");
 }
}'''
r=base.run(f,'EcsInventoryHarness');print(r.stdout,r.stderr);assert r.returncode==0
