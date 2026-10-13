package com.yourname.radaraddon.client.thermal;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Optional;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.resources.ResourceLocation;
import com.yourname.radaraddon.RadarAddonMod;

/** Read material alpha textures without replacing normal render types or modifying mod renderers. */
public final class ThermalTextureLookup {
    private static final LinkedHashMap<RenderType,Optional<ResourceLocation>> CACHE=new LinkedHashMap<>();
    private static Field state,texture;
    private static Method cutout;
    private static boolean initialized,failed;
    private ThermalTextureLookup(){}
    public static ResourceLocation texture(RenderType type){
        var found=CACHE.get(type);if(found!=null)return found.orElse(null);
        if(!initialized){
            initialized=true;
            try{
                state=field(Class.forName(RenderType.class.getName()+"$CompositeRenderType"),"state","f_110511_");
                texture=field(RenderType.CompositeState.class,"textureState","f_110576_");
                for(String name:new String[]{"cutoutTexture","m_142706_"}){
                    try{cutout=RenderStateShard.EmptyTextureStateShard.class.getDeclaredMethod(name);break;}catch(NoSuchMethodException ignored){}
                }
                if(cutout==null)throw new NoSuchMethodException("render material cutout texture");
                cutout.setAccessible(true);
            }catch(ReflectiveOperationException e){failed=true;RadarAddonMod.LOGGER.warn("[Thermal] material bridge unavailable",e);}
        }
        ResourceLocation result=null;
        if(!failed&&state.getDeclaringClass().isInstance(type))try{
            Object value=cutout.invoke(texture.get(state.get(type)));
            if(value instanceof Optional<?> option&&option.orElse(null) instanceof ResourceLocation id)result=id;
        }catch(ReflectiveOperationException e){failed=true;RadarAddonMod.LOGGER.warn("[Thermal] material lookup failed",e);}
        if(CACHE.size()>=512)CACHE.remove(CACHE.keySet().iterator().next());
        CACHE.put(type,Optional.ofNullable(result));return result;
    }
    private static Field field(Class<?> type,String... names)throws NoSuchFieldException{
        for(String name:names)try{Field field=type.getDeclaredField(name);field.setAccessible(true);return field;}catch(NoSuchFieldException ignored){}
        throw new NoSuchFieldException(type.getName());
    }
    public static void reset(){CACHE.clear();initialized=false;failed=false;}
}
