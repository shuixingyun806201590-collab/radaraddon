package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Only resolve model handles on the client. One background raster job, at most 24 small textures. */
public final class TankWeaponBlueprintCache {
    private static final LinkedHashMap<Long,TankWeaponBlueprintCache> CACHE=new LinkedHashMap<>(32,.75f,true);
    private static Map<String,long[]> layout=Map.of();
    private static TankWeaponBlueprintCache pending;
    private static BakedModel generation;
    private final long[] cells;
    private CompletableFuture<NativeImage> job;
    private ResourceLocation id;
    private int width,height;

    public static void layout(Map<String,long[]> entries){layout=entries;}
    public static void clear(){
        var textures=Minecraft.getInstance().getTextureManager();
        for(var row:CACHE.values())if(row.id!=null)textures.release(row.id);
        if(pending!=null)pending.job.thenAccept(img->{if(img!=null)img.close();});
        pending=null;
        CACHE.clear();
        layout=Map.of();
        generation=null;
    }

    private TankWeaponBlueprintCache(Minecraft mc,long[] entries){
        cells=entries;
        Map<Integer,BakedModel> models=new HashMap<>(),items=new HashMap<>();
        for(long cell:cells){
            int state=(int)(cell>>>32);
            if(models.containsKey(state))continue;
            var block=Block.stateById(state);
            var model=mc.getBlockRenderer().getBlockModel(block);
            if(model!=generation)models.put(state,model);
            var item=block.getBlock().asItem();
            if(item!=net.minecraft.world.item.Items.AIR){
                var inventory=mc.getModelManager().getModel(new net.minecraft.client.resources.model.ModelResourceLocation(net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item),"inventory"));
                if(inventory!=null && inventory!=generation && inventory.isGui3d())items.put(state,inventory);
            }
        }
        job=CompletableFuture.supplyAsync(()->render(models,items),net.minecraft.Util.backgroundExecutor())
            .exceptionally(error->{
                com.yourname.radaraddon.RadarAddonMod.LOGGER.warn("Cannot project turret group",error);
                return null;
            });
    }

    private NativeImage render(Map<Integer,BakedModel> models, Map<Integer,BakedModel> items){
        var projection=new TechProjection();
        Map<Integer,TechProjection> parts=new HashMap<>();
        models.forEach((key,model)->parts.put(key,TechBlueprintAtlas.collect(model,Block.stateById(key))));
        items.forEach((key,model)->{
            var body=parts.get(key);
            if(body==null || body.faces()<=6 || Block.stateById(key).getBlock() instanceof com.yourname.radaraddon.rcws.DualTurretBlock){
                var profile=TechBlueprintAtlas.collect(model,null);
                if(profile!=null && (body==null || profile.faces()>body.faces()))parts.put(key,profile);
            }
        });
        for(long cell:cells){
            int p=(int)cell;
            projection.addAt(parts.get((int)(cell>>>32)),p<<2>>22,p<<12>>22,p<<22>>22);
        }
        if(projection.faces()==0)return null;
        projection.profile(Direction.from2DDataValue((int)(cells[0]>>>30)&3));
        width=projection.w[0];height=projection.h[0];
        NativeImage out=new NativeImage(width,height,false);
        for(int y=0;y<height;y++)for(int x=0;x<width;x++){
            int i=y*TechProjection.WIDTH+x;
            int pixel=switch(projection.pixels[i]){
                case 0xff63ffc0 -> 0xfffff8ee;
                case 0xff2abb86,0xff167754 -> 0xffa68c77;
                case 0 -> 0;
                default -> 0xfff0e4d2;
            };
            if(pixel==0 && x>0 && x<width-1 && y>0 && y<height-1 &&
                (projection.pixels[i-1]|projection.pixels[i+1]|projection.pixels[i+TechProjection.WIDTH]|projection.pixels[i-TechProjection.WIDTH])!=0)
                pixel=0x50fff5d2;
            out.setPixelRGBA(x,y,pixel);
        }
        return out;
    }

    public static void draw(GuiGraphics gui,String key,int x,int y,int w,int h){
        var mc=Minecraft.getInstance();
        if(generation!=mc.getModelManager().getMissingModel()){
            var keep=layout;
            clear();layout=keep;generation=mc.getModelManager().getMissingModel();
        }
        if(pending!=null && pending.job.isDone()){
            var row=pending;
            pending=null;
            var image=row.job.join();
            row.job=null;
            if(image!=null)ShaderPipelineCompat.aroundTextureUpload(()->{
                var tex=new DynamicTexture(image);
                tex.setFilter(true,false);
                row.id=mc.getTextureManager().register("tank_profile",tex);
            });
        }
        long[] entries=layout.getOrDefault(key,layout.get("*"));
        if(entries==null || entries.length==0)return;
        long hash=1;
        for(long cell:entries)hash=31*hash+cell;
        var row=CACHE.get(hash);
        if(row==null || !Arrays.equals(entries,row.cells)){
            if(pending!=null)return;
            if(row!=null && row.id!=null)mc.getTextureManager().release(row.id);
            pending=new TankWeaponBlueprintCache(mc,entries);
            CACHE.put(hash,pending);
            if(CACHE.size()>24){
                var victim=CACHE.remove(CACHE.keySet().iterator().next());
                if(victim.id!=null)mc.getTextureManager().release(victim.id);
            }
        }else if(row.id!=null){
            float scale=Math.min((float)w/row.width,(float)h/row.height);
            int dw=Math.max(1,Math.round(row.width*scale)),dh=Math.max(1,Math.round(row.height*scale));
            gui.blit(row.id,x+(w-dw)/2,y+(h-dh)/2,dw,dh,0,0,row.width,row.height,row.width,row.height);
        }
    }
}
