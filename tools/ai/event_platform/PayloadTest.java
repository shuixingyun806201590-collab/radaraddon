package com.yourname.radaraddon.eventveh;
import net.minecraft.nbt.*;
import java.util.*;
public final class PayloadTest {
 static int count;
 static void ok(boolean b) {if(!b)throw new AssertionError("check "+count);count++;}
 static void bad(CompoundTag n) {boolean threw=false;try {EventLoadout.clean(n);}catch(IllegalArgumentException e){threw=true;}ok(threw);}
 public static void main(String[]args){
  var stack=new CompoundTag(); stack.putString("id","example:round");stack.putByte("Count",(byte)64);
  var list=new ListTag();list.add(stack);
  var nested=new CompoundTag();nested.put("Items",list);nested.putInt("Size",27);
  var source=new CompoundTag();source.putString("id","example:station");source.put("Inventory",nested);source.put("ForgeCaps",nested);source.put("loaded",list);source.put("Hidden",stack);source.putString("LootTable","any");source.putString("trim","gray");
  source.putInt("ammo",230);source.putByteArray("belt",new byte[16]);var orig=source.copy();
  var clean=EventLoadout.clean(source);
  ok(!clean.contains("Inventory")&&!clean.contains("ForgeCaps")&&!clean.contains("Hidden"));
  ok(!clean.contains("belt")&&clean.getInt("ammo")==0&&!clean.contains("LootTable"));
  ok(source.equals(orig)&&clean.getString("trim").equals("gray"));
  ok(EventLoadout.clean(clean).equals(clean));
  for(String key:new String[]{"Command","EntityTag","nestedAmmoBlob","slotData","mysteryPayload","warehouseStorage","CompressedItems"}) {
   var n=new CompoundTag();n.putByteArray(key,new byte[32]);bad(n);
  }
  for(int i=0;i<500;i++) {
   var n=orig.copy();var points=new ArrayList<String>();
   for(int j=0;j<i%12;j++){
    String k="part"+j;var o=new CompoundTag();o.put(k,n); n=o;points.add(k);
   }
   var before=n.copy();var out=EventLoadout.clean(n);ok(n.equals(before));
   for(int j=points.size()-1;j>=0;j--)out=out.getCompound(points.get(j));
   // The device root needs an explicit zero to override a full default belt. Nested inventory is removed.
   var expected=clean.copy();if(!points.isEmpty())expected.remove("ammo");
   ok(out.equals(expected));ok(out.getInt("ammo")==0);
  }
  var deep=new CompoundTag();for(int j=0;j<45;j++){var next=new CompoundTag();next.put("layer",deep);deep=next;}bad(deep);
  for(String key:new String[]{"HmgBelt","missileammo","missile1ammo","missile2ammo","GunAmmo","HeatAmmo","bombStock","fuel_count","plane_count","FleetMask","FleetRemaining","AlTrayUnits","ammo_count","Loaded","ShellIn"}) {
   var n=new CompoundTag();n.putInt(key,14);var cleaned=EventLoadout.clean(n);ok(cleaned.getInt(key)==0);ok(n.getInt(key)==14);ok(EventLoadout.clean(cleaned).equals(cleaned));
  }
  for(String key:new String[]{"FleetPending","FleetPendingCell","aa_ammo_kinds","GiantLoaded","Rounds","ContainedBlockInfo","Cartridge","Chamber","Spares","AlInv","squadrons","fleet"}) {
   var n=new CompoundTag();n.put(key,list);ok(!EventLoadout.clean(n).contains(key));ok(!n.isEmpty());
  }
  for(String key:new String[]{"shellNbt","entityNbt","shellId","unknownAmmo","gatedStock","hiddenBelt","warehouseLoaded","secretShells","mysteryItems"}) {
   var n=new CompoundTag();n.putString(key,"x");bad(n);
  }
  var bank=new CompoundTag();
  for(var kind:com.yourname.radaraddon.bread.cannon.FarRocketOps.Kind.values()){
   bank.putInt(kind.ascii,3);bank.putDouble(kind.cn,3);
  }
  var original=bank.copy();
  EventLoadout.clearBank(bank);
  ok(!original.isEmpty() && bank.isEmpty());
  EventLoadout.clearBank(bank);ok(bank.isEmpty());
  System.out.println("payload checks "+count);
 }
}
