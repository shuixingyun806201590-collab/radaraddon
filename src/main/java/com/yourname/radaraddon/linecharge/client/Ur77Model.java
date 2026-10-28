package com.yourname.radaraddon.linecharge.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yourname.radaraddon.linecharge.LineChargeGeometry;
import com.yourname.radaraddon.linecharge.LineChargeServer;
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
    /**
     * UR77-4: the art track raises the rails to 40 deg, but the rocket flies off at the launch climb (NOMINAL_CLIMB, ~29 deg).
     * The bay now plays the track only up to that elevation (launchRaise s into it), eased to a stop over RAISE_SECONDS.
     * tail: rocket tail behind its origin; slide: how far the rocket runs up its rails from ignition to release, which puts
     * its tail on the rope exit (LineChargeServer.EXIT_Y, on the rails' axis over the footprint centre).
     */
    private static float launchRaise=RAISE_SECONDS,tail=.75f,slide;
    private Ur77Model(){}
    public static void reset(){roots=null;rocket=null;failed=false;}
    /** Rocket tail distance behind its origin (the hose is tied there). */
    public static float tail(){return ensure()?tail:.75f;}
    /** How far the rocket runs up its rails between ignition and release. */
    public static float slideLength(){return ensure()?slide:0;}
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
            roots=top;rocket=found;
            if(found!=null)launchPose(found);
            return true;
        }catch(IOException|RuntimeException ex){
            failed=true;
            com.yourname.radaraddon.RadarAddonMod.LOGGER.error("[line-charge] cannot load {}",MODEL,ex);
            return false;
        }
    }
    /** Where the rocket's raise track reaches the launch elevation, and the slide that takes its tail to the exit from there. */
    private static void launchPose(Ur77Node r){
        double want=Math.atan(LineChargeGeometry.NOMINAL_CLIMB);
        float at=RAISE_SECONDS;
        for(float t=0;t<=RAISE_SECONDS;t+=.005f){float[] q=r.raisedR(t);if(2*Math.atan2(q[0],q[3])>=want){at=t;break;}}
        launchRaise=at;tail=r.tailZ();
        float[] pivot=r.raisedT(at);
        // Rails' direction in model space (front -Z): up sin, forward cos; slide = (exit - pivot) along it + the tail.
        double sin=Math.sin(want),cos=Math.cos(want);
        slide=(float)Math.max(0,(LineChargeServer.EXIT_Y-pivot[1])*sin+pivot[2]*cos+tail);
    }
    /** Seconds into the art raise track at seconds since the fire command: up to the launch elevation, easing to a stop. */
    static float raise(float seconds){
        if(seconds<0)return -1;
        float u=Math.min(1,seconds/RAISE_SECONDS);
        return launchRaise*u*(2-u);
    }
    /** Rocket run up its rails: from the ignition (motor lit) to the release, accelerating. */
    static float slide(float seconds){
        float f=(seconds*20-LineChargeGeometry.IGNITE_TICKS)/(LineChargeGeometry.RELEASE_TICKS-LineChargeGeometry.IGNITE_TICKS);
        return f<=0?0:slide*Math.min(1,f*f);
    }
    /**
     * The bay in model space (centre of the 2-block footprint at the origin, front -Z).
     * seconds: since the fire command (-1 = stowed); rocketInBay: draw the rocket in the bay.
     */
    public static void bay(PoseStack p,MultiBufferSource b,int light,int overlay,float seconds,boolean rocketInBay){
        if(!ensure())return;
        var out=b.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        java.util.function.Predicate<Ur77Node> skip=rocketInBay?null:n->n==rocket;
        for(Ur77Node n:roots)n.draw(p,out,light,overlay,raise(seconds),seconds,true,skip,rocket,seconds<0?0:slide(seconds));
    }
    /** The rocket alone at the pose origin, nose -Z; flash = seconds since fire for the exhaust (-1 = off). */
    public static void rocket(PoseStack p,MultiBufferSource b,int light,int overlay,float flash){
        if(!ensure()||rocket==null)return;
        rocket.draw(p,b.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),light,overlay,-1,flash,false,null);
    }
}
