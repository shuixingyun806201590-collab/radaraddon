package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.yourname.radaraddon.client.ShaderPipelineCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/** Themed resource-pack plates take precedence. Otherwise print a small shaded tactical engraving. */
final class FieldDispatchPlate {
    private static final int W=224,H=126;
    private final Map<String,ResourceLocation> sheets=new HashMap<>();
    private final Map<String,ResourceLocation> generated=new HashMap<>();
    private final int[] tone=new int[W*H];
    private final Random random=new Random(7);

    void blit(GuiGraphics g,String category,int x,int y,int width,int height) {
        String key=switch(category) {
            case "air","sea","land","nuclear","industry" -> category;
            default -> "front";
        };
        ResourceLocation id=sheets.computeIfAbsent(key,this::locate);
        g.blit(id,x,y,width,height,0f,0f,W,H,W,H);
    }

    void close() {
        var manager=Minecraft.getInstance().getTextureManager();
        generated.values().forEach(manager::release);
        generated.clear();
        sheets.clear();
    }

    private ResourceLocation locate(String key) {
        Minecraft mc=Minecraft.getInstance();
        var resource=new ResourceLocation("radaraddon","textures/gui/dispatch/"+key+".png");
        if(mc.getResourceManager().getResource(resource).isPresent()) return resource;
        random.setSeed(31L*key.hashCode());
        landscape(key);
        // Twice the resolution of the drawing. Ink spreads on alternating rows like a dot-matrix printer.
        var image=new NativeImage(W*2,H*2,false);
        for(int y=0;y<H*2;y++) for(int x=0;x<W*2;x++) {
            int v=tone[(y/2)*W+x/2]+random.nextInt(31)-15;
            int k=Math.max(26,Math.min(227,v+(((x+y)&1)==0?34:-34)));
            image.setPixelRGBA(x,y,0xff000000|((k-9)<<16)|(k<<8)|(k+1));
        }
        ShaderPipelineCompat.aroundTextureUpload(()->{
            var texture=new DynamicTexture(image);
            texture.setFilter(true,false);
            generated.put(key,mc.getTextureManager().register("field_dispatch",texture));
        });
        return generated.get(key);
    }

    private void landscape(String key) {
        for(int y=0;y<H;y++) for(int x=0;x<W;x++) {
            int ridge=(int)(37+3*Math.cos(x*.05)+2*Math.sin(x*.19)+random.nextInt(3));
            int value=y<ridge?166+y: y<44?104:144+random.nextInt(29);
            tone[y*W+x]=value;
        }
        for(int i=0;i<20;i++)
            oval(random.nextInt(W),random.nextInt(30),10+random.nextInt(22),random.nextInt(4)+1,190+random.nextInt(31));
        if(key.equals("sea")) {
            for(int i=0;i<260;i++) {
                int x=random.nextInt(W),y=45+random.nextInt(81);
                line(x,y,x+random.nextInt(23),y,83+random.nextInt(155));
            }
            ship(111,62,1); ship(1,108,2);
            jet(173,29,1);
            return;
        }
        for(int i=0;i<24;i++) {
            int x=i*10;
            line(x,44,3*x-328,125,116);
            line(0,44+i*i/4,223,44+i*i/4,127);
        }
        for(int i=0;i<100;i++) {
            int x=random.nextInt(W),y=45+random.nextInt(42);
            int r=1+(y-45)/13;
            oval(x,y,r+1,r,81+random.nextInt(54));
        }
        for(int i=-11;i<=11;i++) line(215+i/3,44,98+i,126,Math.abs(i)==11?213:92);
        for(int i=0;i<7;i++) line(202-16*i,53+11*i,194-16*i,58+11*i,209);
        if(key.equals("land")) {
            tank(163,72,1);tank(38,113,2);
            smoke(101,76);
        } else {
            for(int i=0;i<5;i++) depot(14+25*i,64+i%2*6,7);
            depot(39,104,14);depot(78,97,12);depot(106,90,10);
            if(key.equals("nuclear")) {
                for(int i=0;i<58;i++) {
                    int r=5+Math.abs(30-i)/3;
                    oval(120+random.nextInt(9),76-i,r,r,46+random.nextInt(110));
                }
                for(int i=0;i<58;i++) {
                    int x=random.nextInt(102)-51;
                    oval(121+x,18+x*x/260+random.nextInt(13),15,10,60+random.nextInt(129));
                }
                oval(120,74,44,4,230);
            } else {
                smoke(113,74); smoke(80,76);
                jet(162,28,1);jet(192,14,1);
                if(key.equals("air")) jet(158,103,2);
            }
        }
    }

    private void jet(int x,int y,int s) {
        for(int i=-8*s;i<=8*s;i++) {
            int left=Math.abs(i)/3,right=10*s-Math.abs(i);
            if(Math.abs(i)<2*s) { left=-10*s; right=18*s-Math.abs(i)*2; }
            if(Math.abs(i)<5*s) line(x-11*s,y+i,x-8*s,y+i,41);
            line(x+left,y+i,x+right,y+i-(right-left)/5,36);
        }
        line(x-9*s,y,x+13*s,y-3*s,92);
    }

    private void depot(int x,int y,int r) {
        oval(x+4,y,r+3,r/3,48);
        for(int k=-r;k<=r;k++) line(x+k,y,x+k,y-r,139-k*78/r);
        oval(x,y-r,r,r/3+1,39);
        oval(x,y-r,r-1,r/3,218);
        line(x+r/2,y-r+3,x+r/2,y,56);
    }

    private void smoke(int x,int y) {
        for(int i=0;i<68;i++) {
            int r=3+i/5;
            int u=x-i/2+random.nextInt(r)-r/2,v=y-i;
            oval(u,v,r,r*2/3,30+random.nextInt(39));
            oval(u-r/2,v-r/3,r/2,r/3,71+random.nextInt(42));
            if (i<10) oval(x+random.nextInt(21)-10,v,4,2,225);
        }
    }

    private void ship(int x,int y,int s) {
        for(int i=0;i<8*s;i++) line(x+i,y-8*s+i,x+92*s-i*2,y-8*s+i,50+i*3);
        for(int i=0;i<11*s;i++) line(x+24*s+i/2,y-8*s-i,x+62*s-i,y-8*s-i,65);
        for(int j=26;j<55;j+=4) line(x+j*s,y-12*s,x+(j+2)*s,y-12*s,199);
        line(x+44*s,y-19*s,x+44*s,y-34*s,34);
        line(x+39*s,y-27*s,x+49*s,y-27*s,34);
        line(x+37*s,y-18*s,x+44*s,y-30*s,54);
        line(x+50*s,y-18*s,x+44*s,y-30*s,54);
        oval(x+72*s,y-9*s,4*s,3*s,49);
        line(x+72*s,y-10*s,x+84*s,y-14*s,41);
        line(x,y,x+86*s,y,222);
    }

    private void tank(int x,int y,int s) {
        for(int i=0;i<10*s;i++) line(x+i/2,y-10*s+i,x+47*s-i/2,y-10*s+i,44);
        for(int i=0;i<7;i++) oval(x+(6+i*6)*s,y-4*s,2*s,2*s,99);
        oval(x+22*s,y-12*s,14*s,6*s,56);
        for(int i=0;i<s*2;i++) line(x+24*s,y-14*s+i,x+59*s,y-19*s+i,40);
        line(x+12*s,y-14*s,x+12*s,y-28*s,34);
        line(x+2*s,y-10*s,x+45*s,y-10*s,166);
    }

    private void oval(int x,int y,int rx,int ry,int c) {
        for(int dy=-ry;dy<=ry;dy++) {
            int dx=(int)Math.round(rx*Math.sqrt(1-dy*dy/(double)(ry*ry)));
            line(x-dx,y+dy,x+dx,y+dy,c);
        }
    }
    private void line(int x,int y,int u,int v,int shade) {
        int n=Math.max(1,Math.max(Math.abs(u-x),Math.abs(v-y)));
        for(int i=0;i<=n;i++) {
            int a=x+(u-x)*i/n,b=y+(v-y)*i/n;
            if(a>=0 && b>=0 && a<W && b<H) tone[b*W+a]=shade;
        }
    }
}
