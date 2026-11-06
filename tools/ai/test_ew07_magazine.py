"""EW-07 D2：弹药库合区清空、ItemView 转发、BigCount 存 200。

用法：python tools/ai/test_ew07_magazine.py
      python tools/ai/test_ew07_magazine.py --no-demo
JDK 从 RADAR_JAVAC / JAVA_HOME / PATH 找。
审卡放宽：MagazineBlockEntity 用桩；真实编译 MagazineZones / MagazineItemView / MagazineStackNbt。
load + 迁移走游戏项 31a。
"""
import argparse
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / 'src/main/java/com/yourname/radaraddon'
MAG = SRC / 'magazine'
BE = SRC / 'block/entity'


def tool(name):
    env = os.environ.get('RADAR_JAVAC')
    suffix = '.exe' if os.name == 'nt' else ''
    if env:
        p = Path(env)
        return str(p if name == 'javac' else p.with_name('java' + suffix))
    home = os.environ.get('JAVA_HOME')
    if home and (Path(home) / 'bin' / (name + suffix)).is_file():
        return str(Path(home) / 'bin' / (name + suffix))
    found = shutil.which(name)
    if not found:
        raise SystemExit('no ' + name + ' on PATH; set JAVA_HOME or RADAR_JAVAC')
    return found


STUBS = {
    'org/jetbrains/annotations/NotNull.java': '''package org.jetbrains.annotations;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.PARAMETER, ElementType.FIELD, ElementType.TYPE_USE})
public @interface NotNull {}
''',
    'org/jetbrains/annotations/Nullable.java': '''package org.jetbrains.annotations;
import java.lang.annotation.*;
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.PARAMETER, ElementType.FIELD, ElementType.TYPE_USE})
public @interface Nullable {}
''',
    'net/minecraft/nbt/Tag.java': '''package net.minecraft.nbt;
public interface Tag { int TAG_BYTE=1; int TAG_INT=3; int TAG_STRING=8; int TAG_LIST=9; int TAG_COMPOUND=10; int TAG_ANY_NUMERIC=99; }
''',
    'net/minecraft/nbt/ListTag.java': '''package net.minecraft.nbt;
import java.util.*;
public class ListTag extends ArrayList<Tag> implements Tag {
  public CompoundTag getCompound(int i){ Object v=get(i); return v instanceof CompoundTag c ? c : new CompoundTag(); }
}
''',
    'net/minecraft/nbt/CompoundTag.java': '''package net.minecraft.nbt;
import java.util.*;
public class CompoundTag implements Tag {
  final Map<String,Object> m = new HashMap<>();
  public void putString(String k,String v){ m.put(k,v); }
  public String getString(String k){ Object v=m.get(k); return v instanceof String s?s:""; }
  public void putInt(String k,int v){ m.put(k,v); }
  public int getInt(String k){ Object v=m.get(k); return v instanceof Integer i?i:0; }
  public void putByte(String k,byte v){ m.put(k,v); }
  public byte getByte(String k){ Object v=m.get(k); return v instanceof Byte b?b:0; }
  public void putLong(String k,long v){ m.put(k,v); }
  public long getLong(String k){ Object v=m.get(k); return v instanceof Long l?l:0L; }
  public void putBoolean(String k,boolean v){ m.put(k,v); }
  public boolean getBoolean(String k){ Object v=m.get(k); return v instanceof Boolean b&&b; }
  public void putUUID(String k,UUID v){ m.put(k,v); }
  public UUID getUUID(String k){ return (UUID)m.get(k); }
  public boolean hasUUID(String k){ return m.get(k) instanceof UUID; }
  public void put(String k,Tag v){ m.put(k,v); }
  public CompoundTag getCompound(String k){ Object v=m.get(k); return v instanceof CompoundTag c?c:new CompoundTag(); }
  public ListTag getList(String k,int type){ Object v=m.get(k); return v instanceof ListTag l?l:new ListTag(); }
  public boolean contains(String k){ return m.containsKey(k); }
  public boolean contains(String k,int type){
    Object v=m.get(k);
    if(type==TAG_LIST) return v instanceof ListTag;
    if(type==TAG_COMPOUND) return v instanceof CompoundTag;
    if(type==TAG_INT) return v instanceof Integer;
    if(type==TAG_STRING) return v instanceof String;
    if(type==TAG_ANY_NUMERIC) return v instanceof Number;
    return v!=null;
  }
  public void remove(String k){ m.remove(k); }
  public boolean isEmpty(){ return m.isEmpty(); }
  public CompoundTag copy(){ CompoundTag t=new CompoundTag(); t.m.putAll(m); return t; }
  public java.util.Set<String> getAllKeys(){ return new HashSet<>(m.keySet()); }
  public byte getTagType(String k){
    Object v=m.get(k);
    if(v instanceof CompoundTag) return TAG_COMPOUND;
    if(v instanceof ListTag) return TAG_LIST;
    if(v instanceof String) return TAG_STRING;
    if(v instanceof Integer) return TAG_INT;
    if(v instanceof Byte) return TAG_BYTE;
    return 0;
  }
}
''',
    'net/minecraft/nbt/NbtUtils.java': '''package net.minecraft.nbt;
import net.minecraft.core.BlockPos;
public class NbtUtils {
  public static CompoundTag writeBlockPos(BlockPos p){ CompoundTag t=new CompoundTag(); t.putInt("X",p.getX()); t.putInt("Y",p.getY()); t.putInt("Z",p.getZ()); return t; }
  public static BlockPos readBlockPos(CompoundTag t){ return new BlockPos(t.getInt("X"),t.getInt("Y"),t.getInt("Z")); }
}
''',
    'net/minecraft/core/BlockPos.java': '''package net.minecraft.core;
public class BlockPos {
  final int x,y,z;
  public BlockPos(int x,int y,int z){ this.x=x; this.y=y; this.z=z; }
  public int getX(){ return x; } public int getY(){ return y; } public int getZ(){ return z; }
  public BlockPos immutable(){ return this; }
  public BlockPos relative(Direction d){ return new BlockPos(x+d.dx,y+d.dy,z+d.dz); }
  public BlockPos above(){ return new BlockPos(x,y+1,z); }
  @Override public boolean equals(Object o){ return o instanceof BlockPos p && p.x==x&&p.y==y&&p.z==z; }
  @Override public int hashCode(){ return (x*31+y)*31+z; }
}
''',
    'net/minecraft/core/Direction.java': '''package net.minecraft.core;
public enum Direction {
  DOWN(0,-1,0), UP(0,1,0), NORTH(0,0,-1), SOUTH(0,0,1), WEST(-1,0,0), EAST(1,0,0);
  public final int dx,dy,dz;
  Direction(int x,int y,int z){ dx=x; dy=y; dz=z; }
}
''',
    'net/minecraft/world/item/ItemStack.java': '''package net.minecraft.world.item;
import net.minecraft.nbt.CompoundTag;
public class ItemStack {
  public static final ItemStack EMPTY = new ItemStack("", 0);
  String id; int count; CompoundTag tag;
  public ItemStack(String id, int count){ this.id=id==null?"":id; this.count=count; }
  public static ItemStack of(CompoundTag t){
    if(t==null) return EMPTY;
    String id=t.getString("id");
    int c=t.getByte("Count");
    if(id==null || id.isEmpty() || c<=0) return EMPTY;
    ItemStack s=new ItemStack(id,c);
    if(t.contains("tag")) s.tag=t.getCompound("tag");
    return s;
  }
  public boolean isEmpty(){ return this==EMPTY || count<=0 || id==null || id.isEmpty(); }
  public int getCount(){ return isEmpty()?0:count; }
  public void setCount(int n){ count=n; if(count<=0){ id=""; count=0; } }
  public void shrink(int n){ setCount(count-n); }
  public ItemStack copy(){ if(isEmpty()) return EMPTY; ItemStack s=new ItemStack(id,count); s.tag=tag; return s; }
  public CompoundTag save(CompoundTag t){
    t.putString("id", id==null?"":id);
    t.putByte("Count", (byte)count);
    if(tag!=null) t.put("tag", tag);
    return t;
  }
  public boolean hasTag(){ return tag!=null; }
  public CompoundTag getTag(){ return tag; }
  public Item getItem(){ return new Item(id); }
  public static boolean isSame(ItemStack a, ItemStack b){
    if(a==null||b==null) return false;
    if(a.isEmpty()||b.isEmpty()) return a.isEmpty()&&b.isEmpty();
    return java.util.Objects.equals(a.id,b.id);
  }
}
''',
    'net/minecraft/world/item/Item.java': '''package net.minecraft.world.item;
public class Item { public final String id; public Item(String id){ this.id=id; } }
''',
    'net/minecraftforge/items/IItemHandler.java': '''package net.minecraftforge.items;
import net.minecraft.world.item.ItemStack;
public interface IItemHandler {
  int getSlots();
  ItemStack getStackInSlot(int slot);
  ItemStack insertItem(int slot, ItemStack stack, boolean simulate);
  ItemStack extractItem(int slot, int amount, boolean simulate);
  int getSlotLimit(int slot);
  boolean isItemValid(int slot, ItemStack stack);
}
''',
    'net/minecraftforge/items/IItemHandlerModifiable.java': '''package net.minecraftforge.items;
import net.minecraft.world.item.ItemStack;
public interface IItemHandlerModifiable extends IItemHandler {
  void setStackInSlot(int slot, ItemStack stack);
}
''',
    'net/minecraftforge/items/ItemStackHandler.java': '''package net.minecraftforge.items;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
public class ItemStackHandler implements IItemHandlerModifiable {
  protected final ItemStack[] stacks;
  public ItemStackHandler(int n){ stacks=new ItemStack[n]; java.util.Arrays.fill(stacks, ItemStack.EMPTY); }
  public int getSlots(){ return stacks.length; }
  public ItemStack getStackInSlot(int slot){ return slot>=0&&slot<stacks.length?stacks[slot]:ItemStack.EMPTY; }
  public void setStackInSlot(int slot, ItemStack stack){
    if(slot<0||slot>=stacks.length) return;
    stacks[slot]=stack==null||stack.isEmpty()?ItemStack.EMPTY:stack;
    onContentsChanged(slot);
  }
  public int getSlotLimit(int slot){ return 64; }
  protected int getStackLimit(int slot, ItemStack stack){ return getSlotLimit(slot); }
  public boolean isItemValid(int slot, ItemStack stack){ return true; }
  protected void onContentsChanged(int slot){}
  public ItemStack insertItem(int slot, ItemStack stack, boolean simulate){
    if(stack==null||stack.isEmpty()) return ItemStack.EMPTY;
    if(slot<0||slot>=stacks.length||!isItemValid(slot, stack)) return stack;
    ItemStack existing=stacks[slot];
    int limit=Math.min(getSlotLimit(slot), getStackLimit(slot, stack));
    if(existing.isEmpty()){
      int n=Math.min(stack.getCount(), limit);
      if(!simulate){ ItemStack c=stack.copy(); c.setCount(n); stacks[slot]=c; onContentsChanged(slot); }
      int left=stack.getCount()-n;
      if(left<=0) return ItemStack.EMPTY;
      ItemStack r=stack.copy(); r.setCount(left); return r;
    }
    if(!ItemStack.isSame(existing, stack)) return stack;
    int can=Math.min(limit-existing.getCount(), stack.getCount());
    if(can<=0) return stack;
    if(!simulate){ existing.setCount(existing.getCount()+can); onContentsChanged(slot); }
    int left=stack.getCount()-can;
    if(left<=0) return ItemStack.EMPTY;
    ItemStack r=stack.copy(); r.setCount(left); return r;
  }
  public ItemStack extractItem(int slot, int amount, boolean simulate){
    ItemStack existing=getStackInSlot(slot);
    if(existing.isEmpty()||amount<=0) return ItemStack.EMPTY;
    int n=Math.min(amount, existing.getCount());
    ItemStack out=existing.copy(); out.setCount(n);
    if(!simulate){
      if(existing.getCount()<=n) stacks[slot]=ItemStack.EMPTY;
      else existing.setCount(existing.getCount()-n);
      onContentsChanged(slot);
    }
    return out;
  }
  public CompoundTag serializeNBT(){
    CompoundTag nbt=new CompoundTag();
    ListTag list=new ListTag();
    for(int i=0;i<stacks.length;i++){
      if(stacks[i].isEmpty()) continue;
      CompoundTag item=new CompoundTag();
      item.putInt("Slot", i);
      stacks[i].save(item);
      list.add(item);
    }
    nbt.put("Items", list);
    nbt.putInt("Size", stacks.length);
    return nbt;
  }
  public void deserializeNBT(CompoundTag nbt){
    java.util.Arrays.fill(stacks, ItemStack.EMPTY);
    ListTag list=nbt.getList("Items", Tag.TAG_COMPOUND);
    for(int i=0;i<list.size();i++){
      CompoundTag item=list.getCompound(i);
      int slot=item.getInt("Slot");
      if(slot>=0&&slot<stacks.length) stacks[slot]=ItemStack.of(item);
    }
  }
}
''',
    'net/minecraft/world/level/Level.java': '''package net.minecraft.world.level;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
public class Level {
  public boolean isClientSide;
  public BlockState getBlockState(BlockPos p){ return new BlockState(); }
}
''',
    'net/minecraft/server/level/ServerLevel.java': '''package net.minecraft.server.level;
import net.minecraft.world.level.Level;
public class ServerLevel extends Level { public long getGameTime(){ return 0; } }
''',
    'net/minecraft/world/level/block/entity/BlockEntity.java': '''package net.minecraft.world.level.block.entity;
public class BlockEntity {}
''',
    'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
import net.minecraft.world.level.block.Block;
public class BlockState { public boolean is(Block b){ return false; } }
''',
    'net/minecraft/world/level/block/Block.java': '''package net.minecraft.world.level.block;
public class Block {}
''',
    'net/minecraft/world/level/block/Blocks.java': '''package net.minecraft.world.level.block;
public class Blocks { public static final Block WATER=new Block(); public static final Block FIRE=new Block(); }
''',
    'net/minecraft/world/Containers.java': '''package net.minecraft.world;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
public class Containers {
  public static void dropItemStack(Level l,double x,double y,double z,ItemStack s){}
}
''',
    'com/yourname/radaraddon/world/ExistingBlockEntities.java': '''package com.yourname.radaraddon.world;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
public class ExistingBlockEntities {
  public static BlockEntity get(Level l, BlockPos p){ return null; }
}
''',
    'com/yourname/radaraddon/block/MagazineBlock.java': '''package com.yourname.radaraddon.block;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
public class MagazineBlock {
  public static void syncLargeProperty(ServerLevel l, BlockPos p, int v){}
}
''',
    'com/yourname/radaraddon/magazine/MagazineAmmoFilter.java': '''package com.yourname.radaraddon.magazine;
import net.minecraft.world.item.ItemStack;
public final class MagazineAmmoFilter {
  public static boolean isAllowed(ItemStack s){ return s!=null && !s.isEmpty(); }
  public static boolean sameAmmo(ItemStack a, ItemStack b){ return ItemStack.isSame(a,b); }
}
''',
    'com/yourname/radaraddon/magazine/MagazineAmmoSize.java': '''package com.yourname.radaraddon.magazine;
import net.minecraft.world.item.ItemStack;
public final class MagazineAmmoSize {
  public static boolean isPowder(ItemStack s){ return false; }
  public static int stackLimit(int volume, ItemStack stack){ return 1024; }
  public static int energy(ItemStack s){ return s==null||s.isEmpty()?0:s.getCount(); }
  public static int of(ItemStack s){ return 1; }
}
''',
    'com/yourname/radaraddon/magazine/MagazineShipSide.java': '''package com.yourname.radaraddon.magazine;
import net.minecraft.nbt.CompoundTag;
public final class MagazineShipSide {
  public int mountCount; public int[] mountBind; public byte[] mountBound;
  public int[] mountX, mountY, mountZ; public long shipId;
  public void write(CompoundTag tag){}
  public static MagazineShipSide read(CompoundTag tag){ return null; }
}
''',
    'com/yourname/radaraddon/block/entity/MagazineBlockEntity.java': '''package com.yourname.radaraddon.block.entity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.ItemStackHandler;
import java.util.UUID;
public class MagazineBlockEntity extends BlockEntity {
  public ItemStackHandler items = new ItemStackHandler(12);
  public ItemStackHandler zoneItems;
  public UUID zoneId;
  public ItemStackHandler getItems(){ return zoneItems!=null?zoneItems:items; }
  public void attachZone(UUID id){ this.zoneId=id; }
  public UUID zoneId(){ return zoneId; }
  public void applyZoneSnap(UUID id, CompoundTag snap){ attachZone(id); }
}
''',
    'com/yourname/radaraddon/magazine/MagazineReadyRack.java': '''package com.yourname.radaraddon.magazine;
import net.minecraftforge.items.ItemStackHandler;
public final class MagazineReadyRack {
  public static final int COUNT=10;
  public final ItemStackHandler shells=new ItemStackHandler(COUNT);
  public void clear(){ for(int i=0;i<COUNT;i++) shells.setStackInSlot(i, net.minecraft.world.item.ItemStack.EMPTY); }
  public void write(net.minecraft.nbt.CompoundTag tag){}
  public void read(net.minecraft.nbt.CompoundTag tag){}
}
''',
    'com/yourname/radaraddon/magazine/MagazineMountBind.java': '''package com.yourname.radaraddon.magazine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
public final class MagazineMountBind {
  public BlockPos pos; public long shipId;
  public MagazineMountBind(BlockPos pos, long shipId){ this.pos=pos; this.shipId=shipId; }
  public CompoundTag save(){ return new CompoundTag(); }
  public static MagazineMountBind load(CompoundTag t){ return new MagazineMountBind(new BlockPos(0,0,0),0); }
}
''',
    'net/minecraft/world/level/block/state/BlockState.java': '''package net.minecraft.world.level.block.state;
public class BlockState {}
''',
    'com/yourname/radaraddon/blueprint/AircraftBlueprint.java': '''package com.yourname.radaraddon.blueprint;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
public final class AircraftBlueprint {
  public record BlockEntry(int x,int y,int z,BlockState state,CompoundTag beTag){}
  public final List<BlockEntry> blocks=new ArrayList<>();
  public List<BlueprintControlCraft.CompanionPart> companions;
  public List<BlueprintShipEntities.EntityEntry> entities;
  public static AircraftBlueprint load(CompoundTag t){ return new AircraftBlueprint(); }
  public CompoundTag save(){ return new CompoundTag(); }
}
''',
    'com/yourname/radaraddon/blueprint/BlueprintControlCraft.java': '''package com.yourname.radaraddon.blueprint;
import java.util.List;
public final class BlueprintControlCraft {
  public static final class CompanionPart { public List<AircraftBlueprint.BlockEntry> blocks; }
}
''',
    'com/yourname/radaraddon/blueprint/BlueprintShipEntities.java': '''package com.yourname.radaraddon.blueprint;
import net.minecraft.nbt.CompoundTag;
public final class BlueprintShipEntities {
  public record EntityEntry(double relX,double relY,double relZ,CompoundTag nbt){}
}
''',
    'com/yourname/radaraddon/magazine/MagazineZone.java': '''package com.yourname.radaraddon.magazine;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import java.util.*;
public final class MagazineZone {
  public final UUID id;
  public final List<BlockPos> members=new ArrayList<>();
  public final ItemStackHandler items=new ItemStackHandler(12){
    @Override public CompoundTag serializeNBT(){ return MagazineStackNbt.writeCounts(this, super.serializeNBT()); }
    @Override public void deserializeNBT(CompoundTag n){ super.deserializeNBT(n); MagazineStackNbt.readCounts(this,n); }
  };
  public final MagazineReadyRack rack=new MagazineReadyRack();
  public List<ItemStack> pendingDrop=new ArrayList<>();
  public List<MagazineMountBind> mounts=new ArrayList<>();
  public int hp=40, maxHp=40;
  public boolean detonated;
  public boolean dirty;
  public String note="";
  public MagazineZone(UUID id){ this.id=id; }
  public int volume(){ return Math.max(1, members.size()); }
  public void rescale(int n){}
  public CompoundTag save(){ CompoundTag t=new CompoundTag(); t.put("Items", items.serializeNBT()); return t; }
  public void loadBody(CompoundTag tag){ if(tag.contains("Items")) items.deserializeNBT(tag.getCompound("Items")); }
}
''',
}

CHECKS = r'''
package com.yourname.radaraddon.block.entity;
import com.yourname.radaraddon.blueprint.BlueprintInventoryStrip;
import com.yourname.radaraddon.magazine.MagazineStackNbt;
import com.yourname.radaraddon.magazine.MagazineZone;
import com.yourname.radaraddon.magazine.MagazineZones;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import java.lang.reflect.Method;
import java.util.UUID;

public final class Ew07MagazineChecks {
    static int n;
    static void req(boolean c, String m){ if(!c) throw new AssertionError(m); n++; }

    static int count(net.minecraftforge.items.ItemStackHandler h){
        int t=0; for(int i=0;i<h.getSlots();i++) t+=h.getStackInSlot(i).getCount(); return t;
    }

    static MagazineZone zoneWith(String id, int n){
        MagazineZone z=new MagazineZone(UUID.randomUUID());
        z.members.add(new net.minecraft.core.BlockPos(0,64,0));
        if(n>0){
            ItemStack s=new ItemStack(id, n);
            z.items.setStackInSlot(0, s);
        }
        return z;
    }

    static void absorb(MagazineZone keep, MagazineZone other) throws Exception {
        Method m=MagazineZones.class.getDeclaredMethod("absorb", MagazineZone.class, MagazineZone.class);
        m.setAccessible(true);
        m.invoke(null, keep, other);
    }

    static void viewForwards(){
        MagazineZone z=zoneWith("cbc:shell", 0);
        MagazineBlockEntity be=new MagazineBlockEntity();
        be.zoneItems=z.items;
        MagazineItemView view=new MagazineItemView(be);
        ItemStack in=new ItemStack("cbc:shell", 64);
        ItemStack left=view.insertItem(0, in, false);
        req(left.isEmpty(), "view insert leftover");
        req(z.items.getStackInSlot(0).getCount()==64, "zone +64 via view");
        req(be.items.getStackInSlot(0).isEmpty(), "local empty");
        ItemStack got=view.extractItem(0, 16, false);
        req(got.getCount()==16, "extract 16");
        req(z.items.getStackInSlot(0).getCount()==48, "zone after extract");
    }

    static void absorbEmpties() throws Exception {
        MagazineZone keep=zoneWith("cbc:shell", 40);
        MagazineZone other=zoneWith("cbc:shell", 32);
        int before=count(keep.items)+count(other.items);
        absorb(keep, other);
        req(count(other.items)==0, "absorbed items empty");
        req(count(keep.items)==before, "totals equal "+count(keep.items)+" vs "+before);
        for(int i=0;i<other.items.getSlots();i++) req(other.items.getStackInSlot(i).isEmpty(), "slot "+i+" empty");
    }

    static void bigCount200(){
        MagazineZone z=zoneWith("cbc:shell", 200);
        req(z.items.getStackInSlot(0).getCount()==200, "pre-save 200");
        CompoundTag saved=z.save();
        CompoundTag items=saved.getCompound("Items");
        boolean sawBig=false;
        net.minecraft.nbt.ListTag list=items.getList("Items", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for(int i=0;i<list.size();i++){
            CompoundTag e=list.getCompound(i);
            if(e.contains("BigCount", net.minecraft.nbt.Tag.TAG_INT) && e.getInt("BigCount")==200) sawBig=true;
        }
        req(sawBig, "BigCount 200 written");
        MagazineZone z2=new MagazineZone(UUID.randomUUID());
        z2.loadBody(saved);
        req(z2.items.getStackInSlot(0).getCount()==200, "loadBody 200 got "+z2.items.getStackInSlot(0).getCount());
    }

    static void stackNbtDirect(){
        net.minecraftforge.items.ItemStackHandler h=new net.minecraftforge.items.ItemStackHandler(1);
        h.setStackInSlot(0, new ItemStack("cbc:shell", 200));
        CompoundTag ser=MagazineStackNbt.writeCounts(h, h.serializeNBT());
        net.minecraftforge.items.ItemStackHandler h2=new net.minecraftforge.items.ItemStackHandler(1);
        h2.deserializeNBT(ser);
        MagazineStackNbt.readCounts(h2, ser);
        req(h2.getStackInSlot(0).getCount()==200, "MagazineStackNbt 200");
    }

    static void stripDropsZoneKeys(){
        CompoundTag tag=new CompoundTag();
        tag.putUUID("ZoneId", UUID.randomUUID());
        tag.put("Zone", new CompoundTag());
        tag.putString("keep", "yes");
        CompoundTag out=BlueprintInventoryStrip.strippedCopy(tag);
        req(!out.hasUUID("ZoneId"), "stripped no ZoneId");
        req(!out.contains("Zone"), "stripped no Zone");
        req("yes".equals(out.getString("keep")), "other keys kept");
        // CIWS / missile fueler keep their ItemStackHandler under "inv" (Fable EW-07 econ review)
        CompoundTag ciws=new CompoundTag();
        ciws.put("inv", handler(2));
        ciws.putInt("Mag", 400);
        CompoundTag ciwsOut=BlueprintInventoryStrip.strippedCopy(ciws);
        req(!ciwsOut.contains("inv"), "CIWS inv stripped");
        req(ciwsOut.getInt("Mag")==400, "CIWS non-item state kept");
        CompoundTag fueler=new CompoundTag();
        fueler.put("inv", handler(1));
        req(!BlueprintInventoryStrip.strippedCopy(fueler).contains("inv"), "fueler inv stripped");
        // shape rule, not the key name: any {Items:list, Size:int} compound is a handler
        CompoundTag odd=new CompoundTag();
        odd.put("Rack2", handler(4));
        CompoundTag cfg=new CompoundTag();
        cfg.putInt("Size", 3);
        odd.put("Config", cfg);
        CompoundTag oddOut=BlueprintInventoryStrip.strippedCopy(odd);
        req(!oddOut.contains("Rack2"), "unnamed handler stripped by shape");
        req(oddOut.contains("Config") && oddOut.getCompound("Config").getInt("Size")==3, "Size without Items kept");
        // MS-1 (player report 10-27): a stored mechanical arm's HeldItem came back in every paid copy
        CompoundTag arm=new CompoundTag();
        arm.put("HeldItem", stack("minecraft:diamond_block", 64));
        arm.put("InteractionPoints", new net.minecraft.nbt.ListTag());
        arm.putString("Phase", "SEARCH_INPUTS");
        CompoundTag armOut=BlueprintInventoryStrip.strippedCopy(arm);
        req(!armOut.contains("HeldItem") && "SEARCH_INPUTS".equals(armOut.getString("Phase")) && armOut.contains("InteractionPoints"), "arm HeldItem stripped, arm setup kept");
        // any stack shape under any key, any depth, and in lists: chute Item, lectern Book (in a sub-tag), unknown mods
        CompoundTag misc=new CompoundTag();
        misc.put("Item", stack("minecraft:netherite_block", 1));
        CompoundTag inner=new CompoundTag();
        inner.put("Mystery", stack("othermod:gold", 9));
        inner.putInt("Speed", 7);
        misc.put("Machine", inner);
        net.minecraft.nbt.ListTag buffer=new net.minecraft.nbt.ListTag();
        buffer.add(stack("minecraft:emerald", 64));
        CompoundTag notStack=new CompoundTag();
        notStack.putString("id", "create:point");
        notStack.putInt("Mode", 2);
        buffer.add(notStack);
        misc.put("Queue", buffer);
        CompoundTag miscOut=BlueprintInventoryStrip.strippedCopy(misc);
        req(!miscOut.contains("Item"), "top-level stack (chute, copycat consumed block) stripped");
        req(!miscOut.getCompound("Machine").contains("Mystery") && miscOut.getCompound("Machine").getInt("Speed")==7, "nested stack stripped, sibling config kept");
        req(miscOut.getList("Queue",10).size()==1 && miscOut.getList("Queue",10).getCompound(0).getInt("Mode")==2, "stacks dropped from lists, non-stack entries kept");
        // depot: HeldItem is a transported stack wrapping the item; deployer overflow; lectern; jukebox; a flag of the same name stays
        CompoundTag depot=new CompoundTag();
        CompoundTag held=new CompoundTag();
        held.put("Item", stack("minecraft:diamond", 3));
        held.putInt("BeltPosition", 1);
        depot.put("HeldItem", held);
        depot.put("OutputBuffer", buffer);
        depot.put("Book", stack("minecraft:written_book", 1));
        depot.put("RecordItem", stack("minecraft:music_disc_cat", 1));
        depot.putBoolean("Overflow", true);
        CompoundTag depotOut=BlueprintInventoryStrip.strippedCopy(depot);
        req(!depotOut.contains("HeldItem") && !depotOut.contains("OutputBuffer") && !depotOut.contains("Book") && !depotOut.contains("RecordItem"), "holder wrappers dropped whole");
        req(depotOut.getBoolean("Overflow"), "a plain flag named like a holder is kept");
        // ghost config: Create filter (not a real filter item) and redstone-link frequencies stay
        CompoundTag funnel=new CompoundTag();
        funnel.put("Filter", stack("minecraft:iron_ingot", 1));
        funnel.put("FrequencyFirst", stack("minecraft:red_dye", 1));
        funnel.put("FrequencyLast", stack("minecraft:blue_dye", 1));
        CompoundTag funnelOut=BlueprintInventoryStrip.strippedCopy(funnel);
        req(funnelOut.contains("Filter") && funnelOut.contains("FrequencyFirst") && funnelOut.contains("FrequencyLast"), "ghost filter and link frequencies kept");
        CompoundTag real=new CompoundTag();
        real.put("Filter", stack("create:attribute_filter", 1));
        req(!BlueprintInventoryStrip.strippedCopy(real).contains("Filter"), "a real (consumed) filter item in the slot is stripped");
        // 11-06 player report: paid copies of copycats came out bare - Create's CopycatBlockEntity.read checks Material against the
        // consumed Item and resets the look when Item is gone. The consumed block stays when it is the Material's own block: one, no NBT.
        CompoundTag cc=new CompoundTag();
        CompoundTag mat=new CompoundTag();
        mat.putString("Name", "minecraft:oak_planks");
        cc.put("Material", mat);
        CompoundTag face=stack("minecraft:oak_planks", 64);
        face.put("tag", new CompoundTag());
        cc.put("Item", face);
        CompoundTag ccOut=BlueprintInventoryStrip.strippedCopy(cc);
        req(ccOut.contains("Item") && "minecraft:oak_planks".equals(ccOut.getCompound("Item").getString("id")), "copycat consumed block kept (its look survives the copy)");
        req(ccOut.getCompound("Item").getByte("Count")==1 && !ccOut.getCompound("Item").contains("tag"), "copycat consumed block cut to one, no item NBT");
        req("minecraft:oak_planks".equals(ccOut.getCompound("Material").getString("Name")), "copycat material kept");
        req(BlueprintInventoryStrip.copycatFaces(ccOut).size()==1 && "minecraft:oak_planks".equals(BlueprintInventoryStrip.copycatFaces(ccOut).get(0)), "copycat face reported for the bill");
        CompoundTag lie=new CompoundTag();
        lie.put("Material", mat);
        lie.put("Item", stack("minecraft:diamond_block", 64));
        req(!BlueprintInventoryStrip.strippedCopy(lie).contains("Item"), "a stack that is not the material's block is stripped");
        CompoundTag multi=new CompoundTag();
        CompoundTag parts=new CompoundTag();
        CompoundTag top=new CompoundTag();
        top.put("material", mat);
        top.put("consumedItem", stack("minecraft:oak_planks", 1));
        top.put("Extra", stack("minecraft:emerald", 3));
        parts.put("top", top);
        multi.put("material_data", parts);
        CompoundTag topOut=BlueprintInventoryStrip.strippedCopy(multi).getCompound("material_data").getCompound("top");
        req(topOut.contains("consumedItem") && !topOut.contains("Extra"), "multi-part copycat: each part's consumed block kept, other stacks stripped");
    }

    static CompoundTag stack(String id, int count){
        CompoundTag c=new CompoundTag();
        c.putString("id", id);
        c.putByte("Count", (byte) count);
        return c;
    }

    static CompoundTag handler(int size){
        CompoundTag h=new CompoundTag();
        net.minecraft.nbt.ListTag items=new net.minecraft.nbt.ListTag();
        CompoundTag stack=new CompoundTag();
        stack.putInt("Slot", 0);
        stack.putString("id", "minecraft:iron_block");
        items.add(stack);
        h.put("Items", items);
        h.putInt("Size", size);
        return h;
    }

    static void resolveLoadForksForeign(){
        MagazineZone seller=MagazineZones.createFresh();
        BlockPos sellerPos=new BlockPos(0,64,0);
        seller.members.add(sellerPos);
        BlockPos buyerPos=new BlockPos(100,64,0);
        MagazineZone forked=MagazineZones.resolveLoad(seller.id, buyerPos);
        req(forked!=null, "fork nonnull");
        req(!forked.id.equals(seller.id), "fork new id");
        req(MagazineZones.get(seller.id)==seller, "seller stays");
        req(forked.members.contains(buyerPos), "buyer member");
        req(!seller.members.contains(buyerPos), "seller members unchanged");
        MagazineZone same=MagazineZones.resolveLoad(seller.id, sellerPos);
        req(same==seller, "member attaches");
        req(MagazineZones.resolveLoad(UUID.randomUUID(), buyerPos)==null, "unknown id null");
    }

    public static void main(String[] args) throws Exception {
        viewForwards();
        absorbEmpties();
        bigCount200();
        stackNbtDirect();
        stripDropsZoneKeys();
        resolveLoadForksForeign();
        System.out.println("PASS "+n);
    }
}
'''


def write_tree(d: Path, mapping: dict):
    for rel, text in mapping.items():
        p = d / rel
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(text, encoding='utf-8')


def compile_and_run(out: Path, extra_sources: list[Path], extra_java: dict, main: str):
    src_root = out / 'src'
    classes = out / 'classes'
    src_root.mkdir(parents=True, exist_ok=True)
    classes.mkdir(parents=True, exist_ok=True)
    write_tree(src_root, STUBS)
    write_tree(src_root, extra_java)
    files = []
    for p in extra_sources:
        dest = src_root / Path(p).relative_to(ROOT / 'src/main/java')
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(p, dest)
        files.append(dest)
    for rel in extra_java:
        files.append(src_root / rel)
    # compile stubs first then real
    stub_files = [src_root / rel for rel in STUBS]
    cmd = [tool('javac'), '-encoding', 'UTF-8', '-d', str(classes)]
    all_java = stub_files + files
    r = subprocess.run(cmd + [str(p) for p in all_java], capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write(r.stderr or r.stdout)
        raise SystemExit('javac failed')
    r = subprocess.run([tool('java'), '-cp', str(classes), main], capture_output=True, text=True)
    if r.returncode != 0:
        sys.stderr.write(r.stdout + r.stderr)
        raise SystemExit('java failed')
    line = (r.stdout or '').strip().splitlines()[-1]
    print(line)
    return line


def demo_absorb_without_clear():
    orig = (MAG / 'MagazineZones.java').read_text(encoding='utf-8')
    broken = orig.replace(
        '''        for (int i = 0; i < other.items.getSlots(); i++) {
            other.items.setStackInSlot(i, ItemStack.EMPTY);
        }
''',
        '        // DEMO omit empty\n',
        1,
    )
    if broken == orig:
        raise SystemExit('demo: empty-loop not found')
    with tempfile.TemporaryDirectory(prefix='ew07magdemo_') as td:
        out = Path(td)
        demo_src = out / 'MagazineZones.java'
        demo_src.write_text(broken, encoding='utf-8')
        try:
            compile_and_run(
                out / 'run',
                [
                    MAG / 'MagazineConfig.java',
                    MAG / 'MagazineStackNbt.java',
                    BE / 'MagazineItemView.java',
                    ROOT / 'src/main/java/com/yourname/radaraddon/blueprint/BlueprintInventoryStrip.java',
                ],
                {
                    'com/yourname/radaraddon/magazine/MagazineZones.java': broken,
                    'com/yourname/radaraddon/block/entity/Ew07MagazineChecks.java': CHECKS,
                },
                'com.yourname.radaraddon.block.entity.Ew07MagazineChecks',
            )
            raise SystemExit('demo expected fail')
        except SystemExit as e:
            if str(e) == 'demo expected fail':
                raise
            print('DEMO absorb-without-clear: FAIL as expected')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--no-demo', action='store_true')
    args = ap.parse_args()
    real = [
        MAG / 'MagazineZones.java',
        MAG / 'MagazineConfig.java',
        MAG / 'MagazineStackNbt.java',
        BE / 'MagazineItemView.java',
        ROOT / 'src/main/java/com/yourname/radaraddon/blueprint/BlueprintInventoryStrip.java',
    ]
    for p in real:
        if not p.is_file():
            raise SystemExit('missing ' + str(p))
    with tempfile.TemporaryDirectory(prefix='ew07mag_') as td:
        line = compile_and_run(
            Path(td),
            real,
            {'com/yourname/radaraddon/block/entity/Ew07MagazineChecks.java': CHECKS},
            'com.yourname.radaraddon.block.entity.Ew07MagazineChecks',
        )
        if not line.startswith('PASS '):
            raise SystemExit('unexpected ' + line)
    if not args.no_demo:
        demo_absorb_without_clear()
    print('ALL PASS (relaxed: MagazineBlockEntity stub; load/migrate = game 31a)')


if __name__ == '__main__':
    main()
