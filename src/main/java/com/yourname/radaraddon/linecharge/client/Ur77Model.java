package com.yourname.radaraddon.linecharge.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

/** UR-77 bay model (assets/radaraddon/ur77/ur77.json), loaded once on the render thread, dropped on resource reload. */
public final class Ur77Model {
    public static final ResourceLocation TEXTURE=new ResourceLocation("radaraddon","textures/ur77/palette.png");
    private static final ResourceLocation MODEL=new ResourceLocation("radaraddon","ur77/ur77.json");
    /** raise_launcher length in seconds; the bay stays raised (empty) after firing. */
    public static final float RAISE_SECONDS=2.2f;
    private static List<Ur77Node> roots;
    private static Ur77Node rocket;
    private static boolean failed;
    private Ur77Model(){}
    public static void reset(){roots=null;rocket=null;failed=false;}
    private static boolean ensure(){
        if(roots!=null)return true;
        if(failed)return false;
        try(Reader reader=Minecraft.getInstance().getResourceManager().openAsReader(MODEL)){
            List<Ur77Node> all=new ArrayList<>(),top=new ArrayList<>();
            for(JsonElement e:JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("nodes"))all.add(new Ur77Node(e.getAsJsonObject()));
            Ur77Node found=null;
            for(Ur77Node n:all){
                if(n.parent>=0&&n.parent<all.size())all.get(n.parent).children.add(n);else top.add(n);
                if(n.name.equals("rocket"))found=n;
            }
            roots=top;rocket=found;return true;
        }catch(IOException|RuntimeException ex){
            failed=true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[line-charge] cannot load {}",MODEL,ex);
            return false;
        }
    }
    /**
     * The bay in model space (centre of the 2-block footprint at the origin, front -Z).
     * seconds: since the fire command (-1 = stowed); rocketInBay: draw the rocket in the bay.
     */
    public static void bay(PoseStack p,MultiBufferSource b,int light,int overlay,float seconds,boolean rocketInBay){
        if(!ensure())return;
        var out=b.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        float raise=seconds<0?-1:Math.min(seconds,RAISE_SECONDS);
        java.util.function.Predicate<Ur77Node> skip=rocketInBay?null:n->n==rocket;
        for(Ur77Node n:roots)n.draw(p,out,light,overlay,raise,seconds,true,skip);
    }
    /** The rocket alone at the pose origin, nose -Z; flash = seconds since fire for the exhaust (-1 = off). */
    public static void rocket(PoseStack p,MultiBufferSource b,int light,int overlay,float flash){
        if(!ensure()||rocket==null)return;
        rocket.draw(p,b.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),light,overlay,-1,flash,false,null);
    }
}
