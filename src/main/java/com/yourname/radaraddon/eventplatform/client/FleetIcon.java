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

/** Project occupied cells once per selection. The director screen draws a single icon quad. */
final class FleetIcon {
    private static final int W=336, H=160;
    private static final ResourceLocation ID=new ResourceLocation("radaraddon","dynamic/event_preview");
    private boolean loaded;
    private int wait;
    private String selected="";

    void select(String id) {
        if (selected.equals(id)) return;
        clear();
        selected=id;
        if (!id.isEmpty()) EventClient.send("fleet_preview","id",id);
    }

    // Rapid list switches can land within the server's four-tick preview rate limit.
    void tick() {
        if (!loaded && !selected.isEmpty() && ++wait==12) EventClient.send("fleet_preview","id",selected);
    }

    void clear() {
        wait=0;
        if (loaded) Minecraft.getInstance().getTextureManager().release(ID);
        loaded=false;
        selected="";
    }

    boolean draw(GuiGraphics g, int x, int y, int w, int h) {
        if (loaded) GuiShaderSafeMesh.blit(g, ID, x,y,w,h,0,0,1,1);
        return loaded;
    }

    void receive(CompoundTag data) {
        if (selected.isEmpty() || !selected.equals(data.getString("id"))) return;
        int[] xyz=data.getIntArray("points");
        if (xyz.length==0 || xyz.length>8192*3 || xyz.length%3!=0) return;
        if (loaded) Minecraft.getInstance().getTextureManager().release(ID);
        NativeImage icon=new NativeImage(W,H,true);
        float[] depth=new float[W*H];
        Arrays.fill(depth,Float.NEGATIVE_INFINITY);
        double base=.8*data.getDouble("hx")+.6*data.getDouble("hz");
        double up=.36*data.getDouble("hx")+.48*data.getDouble("hz")+.80*data.getDouble("hy");
        double k=Math.min((W-6)/Math.max(2,2*base),(H-6)/Math.max(2,2*up));
        // Two orthogonal view axes, with per-pixel ray entry into each projected voxel.
        for (int i=0;i<xyz.length;i+=3) {
            double x=xyz[i]/16., y=xyz[i+1]/16., z=xyz[i+2]/16.;
            double px=W*.5+k*(.8*x-.6*z), py=H*.5+k*(.36*x-.8*y+.48*z);
            double pz=.48*x+.6*y+.64*z;
            int r=(int)Math.ceil(k)+1;
            for (int v=Math.max(0,(int)py-r);v<=Math.min(H-1,(int)py+r);v++)
                for (int u=Math.max(0,(int)px-r);u<=Math.min(W-1,(int)px+r);u++) {
                    double a=(u+.5-px)/k,b=(v+.5-py)/k;
                    double dx=.8*a+.36*b,dy=-.8*b,dz=-.6*a+.48*b;
                    double tx=(.49-dx)/.48,ty=(.49-dy)/.6,tz=(.49-dz)/.64;
                    double t=Math.min(tx,Math.min(ty,tz));
                    if (dx+.48*t<-.49 || dy+.6*t<-.49 || dz+.64*t<-.49) continue;
                    if (t+pz<=depth[v*W+u]) continue;
                    depth[v*W+u]=(float)(t+pz);
                    int shade=t==ty ? 205 : t==tx ? 126 : 86;
                    int value=shade+((xyz[i]/16^xyz[i+2]/16)&1)*9;
                    icon.setPixelRGBA(u,v,0xff000000 | (value+24)<<16 | (value+13)<<8 | value-12);
                }
        }
        ShaderPipelineCompat.aroundTextureUpload(()->{
            DynamicTexture tex=new DynamicTexture(icon);
            tex.setFilter(false,false);
            Minecraft.getInstance().getTextureManager().register(ID,tex);
        });
        loaded=true;
    }
}
