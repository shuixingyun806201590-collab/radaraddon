package com.yourname.radaraddon.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** PNG alpha is line coverage. The alarm, idle glow and object highlights share one texture. */
final class HallDeskArt {
    private static final ResourceLocation DESK=new ResourceLocation("radaraddon","textures/gui/hall/desk.png");

    static void frame(GuiGraphics g,HallCanvas c,ResourceLocation image,float zoom,float u,float v,int ink,float alpha) {
        var mc=Minecraft.getInstance();
        var textures=mc.getTextureManager();
        var loaded=textures.getTexture(image,null);
        if(loaded==null && mc.getResourceManager().getResource(image).isEmpty()) {
            if(!image.equals(DESK)) { frame(g,c,DESK,1,0,0,ink,alpha); return; }
            for(var h:HallDeskHotspot.values()) {
                int x=c.x(h.x1),y=c.y(h.y1);
                g.renderOutline(x,y,c.x(h.x2)-x,c.y(h.y2)-y,ink);
                g.drawCenteredString(mc.font,h.label.split("  /")[0],c.x((h.x1+h.x2)/2),c.y((h.y1+h.y2)/2)-4,ink);
            }
            return;
        }
        // UV cropping keeps the framing independent of the screen and texture resolutions.
        float span=1024/zoom;
        if(loaded==null) textures.getTexture(image).setFilter(true,false);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.setColor((ink>>16&255)/255f,(ink>>8&255)/255f,(ink&255)/255f,alpha);
        try {
            g.blit(image,c.x(),c.y(),c.w(),c.h(),u*(1024-span),v*(1024-span),
                    Math.round(span),Math.round(span),1024,1024);
        } finally {
            g.setColor(1,1,1,1);
            RenderSystem.disableBlend();
        }
    }

    static void desk(GuiGraphics g,HallCanvas c,HallDeskHotspot hover,long now,int ink) {
        frame(g,c,DESK,1,0,0,ink,1);
        // Soft pulse on the pendant, a moving scan across the wall scope and a quiet breathing glow.
        double breath=.5+.5*Math.sin(now*.002);
        boost(g,c,HallDeskHotspot.MILU,ink,(float)(.06+.14*breath));
        int cx=c.x(.767),cy=c.y(.287),r=c.x(.839)-cx;
        double angle=now*.00165;
        for(int i=0;i<4;i++) {
            double a=angle-i*.075;
            line(g,cx,cy,cx+r*(float)Math.cos(a),cy+r*(float)Math.sin(a),ink&0xffffff|(98-25*i)<<24);
        }
        pulse(g,c.x(.502),c.y(.466),ink,now);
        if(hover==null) return;
        boost(g,c,hover,ink,.91f);
        int x=c.x(hover.x1),y=c.y(hover.y1),right=c.x(hover.x2),bottom=c.y(hover.y2);
        brackets(g,x,y,right,bottom,Math.max(4,c.w()/96),ink);
        var font=Minecraft.getInstance().font;
        int w=font.width(hover.label)+12;
        int sx=Math.max(c.x()+2,Math.min(c.x(1)-w-2,(x+right-w)/2)),sy=Math.max(20,y-17);
        g.fill(sx,sy,sx+w,sy+15,0xee051912);
        g.fill(sx,sy,sx+w,sy+1,ink);
        g.drawString(font,hover.label,sx+6,sy+4,ink,false);
    }

    private static void boost(GuiGraphics g,HallCanvas c,HallDeskHotspot h,int ink,float alpha) {
        g.enableScissor(c.x(h.x1),c.y(h.y1),c.x(h.x2),c.y(h.y2));
        try { frame(g,c,DESK,1,0,0,ink,alpha); }
        finally { g.disableScissor(); }
    }

    static void pulse(GuiGraphics g,int x,int y,int ink,long now) {
        int a=(int)(90+72*Math.sin(now*.004));
        g.fill(x-3,y-3,x+4,y+4,(ink&0xffffff)|(a/3<<24));
        g.fill(x-1,y-1,x+2,y+2,ink);
    }

    private static void brackets(GuiGraphics g,int x,int y,int right,int bottom,int d,int color) {
        for(int k=0;k<4;k++) {
            int sx=(k&1)==0?x:right, sy=k<2?y:bottom;
            g.fill(sx,sy,sx+((k&1)==0?d:-d),sy+1,color);
            g.fill(sx,sy,sx+1,sy+(k<2?d:-d),color);
        }
    }
    private static void line(GuiGraphics g,float x,float y,float x2,float y2,int color) {
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y,0);
        pose.mulPose(Axis.ZP.rotation((float)Math.atan2(y2-y,x2-x)));
        g.fill(0,0,(int)Math.round(Math.hypot(x2-x,y2-y)),1,color);
        pose.popPose();
    }

    static void cursor(GuiGraphics g,int x,int y,int ink,boolean hover,boolean skip,long sinceClick) {
        g.pose().pushPose();
        g.pose().translate(x,y,500);
        try {
            if(skip) {
                for(int a=-5;a<=1;a+=6) {
                    line(g,a,-5,a+6,0,ink); line(g,a+6,0,a,5,ink);
                }
            } else if(sinceClick>=0 && sinceClick<230) {
                int r=4+(int)sinceClick/25;
                line(g,-r,0,0,-r,ink); line(g,0,-r,r,0,ink);
                line(g,r,0,0,r,ink); line(g,0,r,-r,0,ink);
                g.fill(-1,-1,2,2,ink);
            } else {
                if(hover) brackets(g,-3,-3,14,15,4,ink);
                line(g,0,0,11,5,ink); line(g,11,5,6,6,ink);
                line(g,6,6,11,11,ink); line(g,11,11,9,13,ink);
                line(g,9,13,4,8,ink); line(g,4,8,3,12,ink);
                line(g,3,12,0,0,ink);
            }
        } finally { g.pose().popPose(); }
    }
}
