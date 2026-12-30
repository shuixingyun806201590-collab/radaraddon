package com.yourname.radaraddon.eventveh;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.blueprint.BlueprintInventoryStrip;
import com.yourname.radaraddon.bread.block.CombinedRackBlock;
import com.yourname.radaraddon.bread.cannon.MountableWeaponRack;
import com.yourname.radaraddon.bread.cannon.FarRocketOps;
import com.yourname.radaraddon.cannon.AircraftCannonBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

import java.util.*;

/** Only detached block tags and palette entries pass through here. */
final class EventLoadout {
    private static final Set<String> ZERO = Set.of("ammo","ammocount","smokeammo","gunammo","heatammo","mag",
            "hmgbelt","shellin","shellinbore","eventmask","bombstock","fuelcount","planecount","assemblepending","fleetmask","fleetremaining",
            "alammolocked","alphase","alticks","altrayunits","alcellunits","gianttrigger","giantfiring",
            "missileammo","missile1ammo","missile2ammo","rounds","roundcount","apssealedremaining","queuedvolley","loaded","cartridges","ammunition",
            "shellcount","munitions","roundsremaining","bullets","shotsleft","remainingammo","rocketcount",
            "bombcount","missilecount","fuel","fuelamount","energy","charged","loadedammo","hasbook","hasrecord");
    private static final Set<String> DELETE = Set.of("inventory","inventories","items","item","equipment","handitems",
            "armoritems","helditem","itemhandler","itemstacks","itemstack","forgecaps","capabilities","loottable",
            "loottableseed","recorditem","book","incomingitems","outputbuffer","overflow","hoisted","contents",
            "storeditems","storeditem","carried","pickup","giantloaded","shells","shell","belt","beltversion",
            "fleet","squadrons","squadronid","fleetpending","fleetpendingcell","fleetlaunchtimes","alinv","alfly","aleject",
            "containedblockinfo","blockinventory","storedinventory","roundsloaded","chamber","chambered","spares",
            "cartridge","loaded","containedblock","containedblocks","projectiles","projectile","chargedprojectiles","loadedround","loadedprojectile","magazineitems",
            "magazine","magazines","storage","stacks","cargo","payload","passengers","tankcontent","fluid",
            "consumeditem","munitions","remainingstacks","attacheditems","rocket","rockets","bombs","missiles",
            "explosive","round","ammo","rounds","ammunition","aaammokinds","ammostacks","gunammo","munition","slots");
    private static final Set<String> FORBIDDEN = Set.of("command","commandstats","lastoutput","spawndata","spawnpotentials",
            "entitytag","blockentitytag","structuretemplate","schematic","savedentities","entitydata","entities",
            "shellnbt","shellid","entitynbt","itemnbt","program","computerid","originaldata","originalblockdata");
    private static final Set<String> COUNTERS=Set.of("ammo","rounds","loaded","bullets","charged","ammunition",
            "has_record","has_book","has_bottle_0","has_bottle_1","has_bottle_2","has_eye","has_item","has_ammo");
    private EventLoadout() {}

    static String path(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }
    static boolean mount(BlockState state) {
        return LaserPodRackScan.kindOf(state)>=0 || LaserPodRackScan.internalCannon(state.getBlock().getClass())
                || FarRocketOps.isHead(state);
    }
    static boolean weapon(BlockState state) {
        String p=path(state);
        return mount(state) || p.contains("breech") || p.contains("launcher") || p.endsWith("gun_mount")
                || p.endsWith("turret") || p.endsWith("cannon") || p.endsWith("missile_rack");
    }
    static boolean engine(BlockState state) {
        String p=path(state);
        return p.contains("engine") || p.contains("thruster") || p.contains("propeller") || p.contains("turbine")
                || p.contains("turbofan") || p.endsWith("booster") || p.endsWith("motor");
    }
    static BlockState empty(BlockState state) {
        String id=path(state);
        if (id.contains("command_block") || id.contains("structure_block") || id.equals("jigsaw")
                || id.contains("spawner") || id.equals("bedrock") || id.equals("barrier") || id.startsWith("creative_")
                || id.contains("warhead") || id.endsWith("_shell") || id.endsWith("_projectile")
                || id.endsWith("_cartridge") || id.endsWith("powder_charge") || id.equals("tnt"))
            throw bad("存在不可导入的特殊方块或独立弹体");
        for (var prop:state.getProperties()) {
            String k=prop.getName();
            if (!COUNTERS.contains(k)) {
                if (k.contains("ammo") || k.contains("munition") || k.contains("loaded") || k.contains("cartridge")
                        || k.contains("projectile") || k.contains("payload") || k.endsWith("_rounds"))
                    throw bad("存在无法识别的装填状态");
                continue;
            }
            if (prop instanceof IntegerProperty i && i.getPossibleValues().contains(0)) state=state.setValue(i,0);
            else if (prop instanceof BooleanProperty b) state=state.setValue(b,false);
            else throw bad("无法清空方块弹量");
        }
        if (state.getBlock() instanceof CombinedRackBlock b)
            for (int rail=1;rail<=b.capacity();rail++) state=b.remove(state,rail);
        // The mixed bank uses block-entity counters only. Its stateless HUD sample defaults to loaded.
        if (LaserPodRackScan.kindOf(state)==9) return state;
        for (int remaining=32;LaserPodRackScan.slotLoaded(state);remaining--) {
            if (remaining==0 || !MountableWeaponRack.isFamily(state)) throw bad("无法清空该挂点");
            BlockState next=MountableWeaponRack.nextAfterFire(state);
            if (next==null || next==state || next.isAir()) throw bad("未知挂点载荷");
            state=next;
        }
        if (LaserPodRackScan.kindOf(state)<0 && (id.contains("loaded_rack") || id.endsWith("_loaded")
                || id.contains("armed_launcher") || id.contains("loaded_pylon") || id.contains("loaded_missile")))
            throw bad("未识别的预装武器");
        return state;
    }
    static IllegalArgumentException bad(String reason) { return new IllegalArgumentException(reason); }

    static CompoundTag cleanBlock(CompoundTag source,BlockState state) {
        CompoundTag t=clean(source);
        if(LaserPodRackScan.internalCannon(state.getBlock().getClass())) t.putInt("ammo",0);
        if(FarRocketOps.isHead(state)) clearBank(t);
        return t;
    }
    static void clearBank(CompoundTag t) {
        for(var kind:FarRocketOps.Kind.values()) {
            t.remove(kind.ascii);
            t.remove(kind.cn);
        }
    }

    // Check the newly pasted instance as well. A block can synthesize inventory during load.
    static void verify(net.minecraft.world.level.Level level,BlockPos pos,BlockState expected) {
        var state=level.getBlockState(pos);
        if(!state.is(expected.getBlock())) throw bad("放置后的方块与蓝图不一致");
        if(mount(state) && empty(state)!=state) throw bad("放置后的挂点未清空");
        if(!state.hasBlockEntity()) return;
        var be=level.getBlockEntity(pos);
        if(be==null || be.isRemoved() || !be.getType().isValid(state)) throw bad("放置后的设备尚未就绪");
        if(FarRocketOps.isHead(state)) {
            if(!(be instanceof com.yourname.radaraddon.bread.block.entity.FarrocketslauncherheadBlockEntity head)
                    || head.total()>0) throw bad("发射装置未清空");
        }
        if(be instanceof AircraftCannonBlockEntity gun && gun.rounds()!=0) throw bad("机炮弹仓未清空");
        if(be instanceof net.minecraft.world.Container container && !container.isEmpty()) throw bad("检测到未清空的容器");
        var handler=be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER).resolve().orElse(null);
        if(handler!=null) {
            int count=handler.getSlots();
            if(count<0 || count>4096) throw bad("无法复核容器容量");
            for(int i=0;i<count;i++) if(!handler.getStackInSlot(i).isEmpty()) throw bad("检测到未清空的物品槽");
        }
        if(mount(state)) {
            var slot=LaserPodRackScan.classify(state,pos,be);
            if(slot!=null && slot.loaded()) throw bad("放置后的挂点未清空");
        }
    }

    static CompoundTag clean(CompoundTag source) {
        checkDepth(source,0);
        CompoundTag copy=BlueprintInventoryStrip.strippedCopy(source.copy());
        visit(copy,0);
        // A missing count may mean a factory-filled magazine on load.
        if(source.contains("ammo")) copy.putInt("ammo",0);
        if(source.contains("Ammo")) copy.putInt("Ammo",0);
        return copy;
    }
    private static void checkDepth(Tag tag,int depth) {
        if(depth>32) throw bad("附属数据层级过深");
        if(tag instanceof CompoundTag c) {
            for(String k:c.getAllKeys()) checkDepth(c.get(k),depth+1);
        } else if(tag instanceof ListTag list) for (Tag n:list) checkDepth(n,depth+1);
    }
    private static boolean stack(CompoundTag t) {
        return (t.contains("id",Tag.TAG_STRING) || t.contains("Id",Tag.TAG_STRING))
                && (t.contains("Count") || t.contains("count") || t.contains("Amount") || t.contains("Slot"));
    }
    static void visit(Tag tag,int depth) {
        if(depth>32) throw bad("载荷层级过深");
        if (tag instanceof ListTag list) {
            for(int i=list.size()-1;i>=0;i--) {
                Tag t=list.get(i);
                if(t instanceof CompoundTag c && stack(c)) list.remove(i);
                else visit(t,depth+1);
            }
        } else if (tag instanceof CompoundTag c) {
            if(c.contains("Pos",Tag.TAG_LONG) && c.contains("State",Tag.TAG_COMPOUND)
                    && (c.contains("Connections") || c.contains("Welds"))) {
                c.remove("Pos");
                c.remove("State");
                c.remove("Data");
            }
            if(stack(c)) throw bad("方块数据被物品栈替代");
            for (String key:List.copyOf(c.getAllKeys())) {
                String k=key.toLowerCase(Locale.ROOT).replace("_","").replace("-","");
                Tag value=c.get(key);
                if(FORBIDDEN.contains(k)) throw bad("包含不可导入的指令或实体");
                if(ZERO.contains(k) && value instanceof NumericTag) {
                    c.putInt(key,0);
                } else if(DELETE.contains(k) || value instanceof CompoundTag child && stack(child)) {
                    c.remove(key);
                } else if(k.contains("ammo") || k.contains("payload") || k.contains("inventory")
                        || k.contains("itemstack") || k.contains("projectile") || k.contains("cartridge")
                        || k.contains("magazine") || k.contains("munition") || k.endsWith("rounds")
                        || k.contains("containerdata") || k.contains("slotdata") || k.contains("storeditem")
                        || k.endsWith("loaded") || k.endsWith("storage") || k.contains("loot") || k.endsWith("stock")
                        || k.endsWith("items") || k.endsWith("stacks") || k.endsWith("bullets") || k.endsWith("shells")
                        || k.startsWith("loaded") || k.endsWith("belt") || k.contains("explosives")
                        || value instanceof ByteArrayTag && !k.equals("uuid")) {
                    throw bad("存在无法安全清空的载荷字段");
                } else visit(value,depth+1);
            }
        }
    }
}
