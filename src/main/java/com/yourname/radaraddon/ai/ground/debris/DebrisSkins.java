package com.yourname.radaraddon.ai.ground.debris;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.observer.ReplayMaterialCapture;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.state.BlockState;

/** Keep actual material slots separate from the unpainted Copycat placeholder. */
public final class DebrisSkins {
    private DebrisSkins(){}
    private static boolean real(CompoundTag material){
        String name=material.getString("Name");
        return !name.isBlank()&&!name.equals("minecraft:air")&&!name.equals("create:copycat_base");
    }
    public static void merge(CompoundTag current,CompoundTag saved){
        if(saved==null)return;
        if(!real(current.getCompound("Material")) && real(saved.getCompound("Material")))
            current.put("Material",saved.getCompound("Material").copy());
        CompoundTag parts=current.getCompound("material_data"), old=saved.getCompound("material_data");
        for(String key:old.getAllKeys()){
            if(!real(parts.getCompound(key).getCompound("material")) && real(old.getCompound(key).getCompound("material")))
                parts.put(key,old.getCompound(key).copy());
        }
        if(!parts.isEmpty())current.put("material_data",parts);
        if(!current.contains("EnableCT")&&saved.contains("EnableCT"))current.putBoolean("EnableCT",saved.getBoolean("EnableCT"));
    }
    public static Map<String,BlockState> read(CompoundTag tag){
        Map<String,BlockState> map=new LinkedHashMap<>();
        put(map,"material",tag.getCompound("Material"));
        CompoundTag slots=tag.getCompound("material_data");
        for(String key:slots.getAllKeys())put(map,key,slots.getCompound(key).getCompound("material"));
        return map;
    }
    private static void put(Map<String,BlockState> map,String key,CompoundTag tag){
        if(!real(tag))return;
        BlockState state=NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(),tag);
        if(!state.isAir())map.put(key,state);
    }
    public static void report(long ship,String part,List<TurretDebrisCell> cells){
        int skins=0,blank=0,single=0,multi=0;
        Map<String,Integer> names=new LinkedHashMap<>();
        for(var cell:cells){
            if(!ReplayMaterialCapture.isCopycat(cell.state()))continue;
            skins++;
            var tag=cell.visual();
            if(tag.contains("Material"))single++;
            if(tag.contains("material_data"))multi++;
            CompoundTag mat=tag.getCompound("Material"), layers=tag.getCompound("material_data");
            boolean painted=real(mat);
            if(painted)names.merge(mat.getString("Name"),1,Integer::sum);
            for(String key:layers.getAllKeys()){
                var layer=layers.getCompound(key).getCompound("material");
                if(real(layer)){painted=true;names.merge(layer.getString("Name"),1,Integer::sum);}
            }
            if(!painted)blank++;
        }
        LogUtils.getLogger().info("[debris-skin] server ship={} part={} cells={} skins={} single={} multi={} blank={} materials={}",
            ship,part,cells.size(),skins,single,multi,blank,names);
    }
}
