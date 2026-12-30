package com.yourname.radaraddon.eventplatform.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.client.GuiShaderSafeMesh;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import java.util.Arrays;

/** The turntable reprojects the selected preview locally, retaining only one strip of thumbnails. */
final class FleetIcon {
    private static final int W=448, H=224;
    private static final double START=Math.atan2(.6,.8);
    private static final ResourceLocation ID=new ResourceLocation("radaraddon","dynamic/event_preview");
    private final ResourceLocation[] slots=new ResourceLocation[7];
    private final String[] names=new String[slots.length];
    private final float[] depth=new float[W*H];
    private DynamicTexture texture;
    private int wait,next;
    private int[] points;
    private double radius,height,yaw=START;
    private boolean dirty;
    private String selected="";

    void select(String id) {
        if (selected.equals(id)) return;
        points=null;
        yaw=START;
        wait=0;
        selected=id;
        if (!id.isEmpty()) EventClient.send("fleet_preview","id",id);
    }

    void tick() {
        if (points==null && !selected.isEmpty() && ++wait==12) EventClient.send("fleet_preview","id",selected);
    }

    void clear() {
        var manager=Minecraft.getInstance().getTextureManager();
        if (texture!=null) manager.release(ID);
        texture=null;
        for (int i=0;i<slots.length;i++) {
            if (names[i]!=null) manager.release(slots[i]);
            names[i]=null;
        }
        points=null;
        selected="";
        wait=next=0;
    }

    void rotate(double radians) {
        yaw=(yaw+radians)%(Math.PI*2);
        dirty=true;
    }

    boolean draw(GuiGraphics g,int x,int y,int w,int h) {
        if (points==null) return false;
        if (dirty) {
            project(texture.getPixels(),yaw);
            ShaderPipelineCompat.aroundTextureUpload(()->texture.upload());
            dirty=false;
        }
        blit(g,ID,x,y,w,h);
        return true;
    }

    boolean thumbnail(GuiGraphics g,String id,int x,int y,int w,int h) {
        for (int i=0;i<names.length;i++) if (id.equals(names[i])) {
            blit(g,slots[i],x,y,w,h);
            return true;
        }
        return false;
    }

    private static void blit(GuiGraphics g,ResourceLocation id,int x,int y,int w,int h) {
        int width=Math.min(w,h*2),height=width/2;
        GuiShaderSafeMesh.blit(g,id,x+(w-width)/2,y+(h-height)/2,width,height,0,0,1,1);
    }

    void receive(CompoundTag data) {
        if (selected.isEmpty() || !selected.equals(data.getString("id"))) return;
        int[] xyz=data.getIntArray("points");
        if (xyz.length==0 || xyz.length>8192*3 || xyz.length%3!=0) return;
        points=xyz;
        radius=Math.hypot(data.getDouble("hx"),data.getDouble("hz"));
        height=data.getDouble("hy");
        dirty=true;
        ShaderPipelineCompat.aroundTextureUpload(()->{
            var manager=Minecraft.getInstance().getTextureManager();
            if (texture==null) {
                texture=new DynamicTexture(W,H,true);
                texture.setFilter(false,false);
                manager.register(ID,texture);
            }
            int slot=next;
            for (int i=0;i<names.length;i++) if (selected.equals(names[i])) { slot=i; break; }
            if (!selected.equals(names[slot])) next=(next+1)%names.length;
            if (names[slot]!=null) manager.release(slots[slot]);
            if (slots[slot]==null) slots[slot]=new ResourceLocation("radaraddon","dynamic/event_strip_"+slot);
            var image=new NativeImage(112,56,true);
            project(image,START);
            var small=new DynamicTexture(image);
            small.setFilter(false,false);
            manager.register(slots[slot],small);
            names[slot]=selected;
        });
    }

    private void project(NativeImage image,double angle) {
        int w=image.getWidth(),h=image.getHeight();
        image.fillRect(0,0,w,h,0);
        Arrays.fill(depth,0,w*h,Float.NEGATIVE_INFINITY);
        double c=Math.cos(angle),s=Math.sin(angle),a=.46,b=Math.sqrt(1-a*a);
        double k=Math.min((w-6)/Math.max(2,2*radius),(h-6)/Math.max(2,2*(radius*a+height*b)));
        double rx=s*b,rz=c*b;
        if (Math.abs(rx)<1e-8) rx=1e-8;
        if (Math.abs(rz)<1e-8) rz=1e-8;
        double fx=Math.copySign(.5,rx),fz=Math.copySign(.5,rz);
        int r=(int)Math.ceil(k)+1;
        for (int i=0;i<points.length;i+=3) {
            double x=points[i]/16.,y=points[i+1]/16.,z=points[i+2]/16.;
            double px=w*.5+k*(c*x-s*z), py=h*.5+k*(a*(s*x+c*z)-b*y), pz=rx*x+a*y+rz*z;
            int grain=((points[i]/16^points[i+2]/16)&1)*8;
            for (int v=Math.max(0,(int)py-r);v<=Math.min(h-1,(int)py+r);v++) {
                double dv=(v+.5-py)/k,dy=-b*dv,ty=(.5-dy)/a;
                for (int u=Math.max(0,(int)px-r);u<=Math.min(w-1,(int)px+r);u++) {
                    double du=(u+.5-px)/k,dx=c*du+s*a*dv,dz=-s*du+c*a*dv;
                    double tx=(fx-dx)/rx,tz=(fz-dz)/rz,t=Math.min(ty,Math.min(tx,tz));
                    if (t+pz<=depth[v*w+u] || Math.abs(dx+rx*t)>.50001 ||
                            Math.abs(dy+a*t)>.50001 || Math.abs(dz+rz*t)>.50001) continue;
                    depth[v*w+u]=(float)(t+pz);
                    int shade=(t==ty?201:t==tx?133:93)+grain;
                    image.setPixelRGBA(u,v,0xff000000 | (shade-5)<<16 | shade<<8 | (shade+3));
                }
            }
        }
    }
}
