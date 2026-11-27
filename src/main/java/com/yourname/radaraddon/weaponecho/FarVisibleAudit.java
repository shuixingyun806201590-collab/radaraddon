package com.yourname.radaraddon.weaponecho;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import java.lang.reflect.*;
import java.util.*;

/**
 * Registry classification without constructing entities in a live world.
 * A future registry outside the reviewed set is never silently ignored: its unclassified
 * IDs are reported separately instead of being incorrectly assumed non-projectiles.
 */
@Mod.EventBusSubscriber(modid="radaraddon")
public final class FarVisibleAudit {
    private static final String ROOT="com.yourname.radaraddon.";
    private static final String[] HOLDERS={
        "RadarAddonMod","bread.init.MianbaosModernwarfareModEntities","fleet.FleetRegistry",
        "antimissile.AmRegistry","munitions.heavy.HeavyBombRegistry","munitions.kg.KgBombRegistry",
        "pbk.PbkContent","campaign.soldier.SoldierContent","para.ParaContent","console.ConsoleSeatContent",
        "crew.CrewContent","limb.LimbRegistry","parachute.ParachuteRegistry","vehicle.ladder.BoardingLadderRegistry",
        "vehicle.tree.TreeFallRegistry"
    };
    private FarVisibleAudit(){}
    private static Class<?> entityClass(Type t){
        if(!(t instanceof ParameterizedType p))return null;
        Type raw=p.getRawType();Type[] args=p.getActualTypeArguments();
        if(raw==EntityType.class&&args.length==1&&args[0] instanceof Class<?> c&&Entity.class.isAssignableFrom(c))return c;
        if(raw==RegistryObject.class&&args.length==1)return entityClass(args[0]);
        if(raw instanceof Class<?> c&&Map.class.isAssignableFrom(c)&&args.length==2)return entityClass(args[1]);
        return null;
    }
    private static void collect(Object value,Class<?> type,Map<EntityType<?>,Class<?>> out){
        if(value instanceof RegistryObject<?> r){if(r.isPresent())collect(r.get(),type,out);}
        else if(value instanceof EntityType<?> e)out.put(e,type);
        else if(value instanceof Map<?,?> map)for(Object v:map.values())collect(v,type,out);
    }
    @SubscribeEvent public static void startup(ServerStartedEvent event){
        Map<EntityType<?>,Class<?>> typed=new IdentityHashMap<>();
        for(String holder:HOLDERS){
            try{
                Class<?> cls=Class.forName(ROOT+holder,false,FarVisibleAudit.class.getClassLoader());
                for(Field f:cls.getDeclaredFields()){
                    if(!Modifier.isStatic(f.getModifiers()))continue;
                    try{
                        Class<?> type=entityClass(f.getGenericType());
                        if(type!=null&&f.trySetAccessible())collect(f.get(null),type,typed);
                    }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
                        RadarAddonMod.LOGGER.warn("[HSE-VIS-2] cannot inspect registry field {}.{}",holder,f.getName(),ex);
                    }
                }
            }catch(ReflectiveOperationException|RuntimeException|LinkageError ex){
                RadarAddonMod.LOGGER.warn("[HSE-VIS-2] registry holder unavailable {}",holder,ex);
            }
        }
        List<String> missing=new ArrayList<>(),unknown=new ArrayList<>();int projectiles=0;
        for(EntityType<?> type:ForgeRegistries.ENTITY_TYPES.getValues()){
            ResourceLocation id=ForgeRegistries.ENTITY_TYPES.getKey(type);
            if(id==null||!id.getNamespace().equals("radaraddon"))continue;
            Class<?> cls=typed.get(type);
            if(cls==null){if(!WeaponEchoTags.covered(type))unknown.add(id.toString());continue;}
            if(Projectile.class.isAssignableFrom(cls)){
                projectiles++;if(!WeaponEchoTags.covered(type))missing.add(id.toString());
            }
        }
        Collections.sort(missing);Collections.sort(unknown);
        if(!missing.isEmpty())RadarAddonMod.LOGGER.warn("[HSE-VIS-2] missing projectile tags: {}",String.join(", ",missing));
        if(!unknown.isEmpty())RadarAddonMod.LOGGER.warn("[HSE-VIS-2] unclassified registered types (verify factory class): {}",String.join(", ",unknown));
        RadarAddonMod.LOGGER.info("[HSE-VIS-2] registry audit: projectile={}, missing={}, unknown={}",projectiles,missing.size(),unknown.size());
    }
}
