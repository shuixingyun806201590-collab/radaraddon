package com.yourname.radaraddon.client.thermal;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.function.IntSupplier;
import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraftforge.fml.ModList;

/**
 * Distant Horizons draws its LOD terrain into the main colour buffer but keeps its own depth, so the vanilla
 * depth there is the far plane and the thermal pass took it for cold sky. When DH exposes its depth texture the
 * FLIR pass also samples it ({@code DhDepth}); otherwise {@code DhDepth} is the scene depth and nothing changes.
 * Soft reflection only: no compile-time DH dependency, one warning and then off on any mismatch.
 */
public final class ThermalDhDepth {
    private static final String MOD="distanthorizons";
    private static boolean bound,disabled;
    private static Object proxy;
    private static Method depthId;
    private static Field success,payload;
    private ThermalDhDepth(){}

    /** DH's depth texture id, or -1 when DH is absent, not rendering, or its API differs. */
    public static int texture(){
        if(disabled||!ModList.get().isLoaded(MOD))return -1;
        try{
            if(!bound){bound=true;bind();}
            if(proxy==null||depthId==null)return -1;
            Object result=depthId.invoke(proxy);
            if(result instanceof Integer i)return i>0?i:-1;
            if(result==null)return -1;
            if(success==null){success=field(result.getClass(),"success");payload=field(result.getClass(),"payload");}
            if(success!=null&&!success.getBoolean(result))return -1;
            Object value=payload==null?null:payload.get(result);
            return value instanceof Integer i&&i>0?i:-1;
        }catch(Throwable t){
            disabled=true;RadarAddonMod.LOGGER.warn("[Thermal] Distant Horizons depth unavailable; LOD terrain stays sky-cold",t);
            return -1;
        }
    }
    private static void bind()throws ReflectiveOperationException{
        Class<?> delayed=Class.forName("com.seibel.distanthorizons.api.DhApi$Delayed");
        proxy=delayed.getField("renderProxy").get(null);
        if(proxy!=null)depthId=proxy.getClass().getMethod("getDhDepthTextureId");
    }
    private static Field field(Class<?> type,String name){
        try{Field f=type.getField(name);f.setAccessible(true);return f;}catch(NoSuchFieldException e){return null;}
    }

    /**
     * Feed {@code DhDepth} to the chain's first pass. PostChain keeps its passes private; find the list by element
     * type, not by (obfuscated) field name. Returns false when the chain could not be extended.
     */
    public static boolean attach(PostChain chain,IntSupplier fallback,int width,int height){
        try{
            for(Field f:PostChain.class.getDeclaredFields()){
                if(!List.class.isAssignableFrom(f.getType()))continue;
                f.setAccessible(true);
                if(!(f.get(chain) instanceof List<?> list)||list.isEmpty()||!(list.get(0) instanceof PostPass pass))continue;
                pass.addAuxAsset("DhDepth",()->{int id=texture();return id>0?id:fallback.getAsInt();},width,height);
                return true;
            }
        }catch(Throwable t){RadarAddonMod.LOGGER.warn("[Thermal] could not attach DhDepth",t);}
        return false;
    }
}
