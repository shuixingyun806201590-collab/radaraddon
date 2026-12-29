package com.yourname.radaraddon.client.worldmap;

import com.mojang.math.Axis;
import com.yourname.radaraddon.campaign.SurveyStrip;
import com.yourname.radaraddon.radionet.RadioMarkSnap;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;

/** Map-only reconnaissance. Local X follows the track, Y spans the photographic swath. */
final class RadioReconOverlay {
    private static final int PAPER=0xfff1e7cf, GOLD=0xffffce71, CHARCOAL=0xff222526;
    private RadioReconFilm film;

    void begin(double length){film=new RadioReconFilm(length);}
    void reset(){film=null;}

    String draw(GuiGraphics g,Font f,WorldMapView view,int x,int y,int w,int h,
                BlockPos from,BlockPos to,boolean planning,double progress){
        double dx=(double)to.getX()-from.getX(),dz=(double)to.getZ()-from.getZ();
        double length=Math.hypot(dx,dz),zoom=view.pxPerBlock,px=length*zoom;
        double now=Util.getMillis()/1000.0;
        if(!planning && (film==null || film.done(now)))return "";
        if(film!=null)film.advance(now,progress);
        if(length==0)return "请选择不同的起点和终点";
        boolean valid=length<=2.0*SurveyStrip.RANGE;
        String quote=valid?Math.round(length)+" 米  ·  "+SurveyStrip.price(length)+" 券":"航线超出范围";
        int[] a=view.worldToScreen(from.getX(),from.getZ(),x,y,w,h);
        int[] b=view.worldToScreen(to.getX(),to.getZ(),x,y,w,h);
        double angle=Math.atan2(dz,dx);
        double exit=film==null?0:film.exit(now);
        // Project the viewport onto the route. Very long routes still draw at most one screen of dashes.
        double mid=((x+w*0.5-a[0])*dx+(y+h*0.5-a[1])*dz)/length;
        double radius=Math.hypot(w,h)*0.5+5;
        double lo=Math.max(0,mid-radius),hi=Math.min(px,mid+radius);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(a[0],a[1],0);
        pose.mulPose(Axis.ZP.rotation((float)angle));
        int span=(int)Math.round(RadioReconFilm.WIDTH*zoom);
        if(exit<1 && hi>lo){
            int half=(int)Math.round(RadioReconFilm.WIDTH*0.5*zoom);
            for(int i=(int)(lo/10)*10;i<hi;i+=10){
                int r=Math.min((int)px,i+5);
                g.fill(i,-half,r,1-half,alpha(0x968ed9cc,1-exit));
                g.fill(i,half,r,1+half,alpha(0x968ed9cc,1-exit));
                g.fill(i,0,r,1,alpha(valid?GOLD:0xffff725c,1-exit));
            }
        }
        if(film!=null && hi>lo){
            double step=film.spacing*zoom;
            int width=RadioReconFilm.width(step);
            if(width>=3 && span>=4){
                int first=Math.max(0,(int)(lo/step)),end=Math.min(film.count(),(int)(hi/step)+1);
                for(int i=first;i<end;i++){
                    double age=film.age(i,now);
                    if(age>=RadioReconFilm.LIFE)continue;
                    pose.pushPose();
                    pose.translate((i+0.5)*step,0,0);
                    if(dx<0)pose.mulPose(Axis.ZP.rotationDegrees(180));
                    pose.translate(-width*0.5,-span*0.5,0);
                    frame(g,f,width,span,i+1,film.frames,age);
                    pose.popPose();
                }
            }
        }
        pose.popPose();
        if(exit<1){
            label(g,f,a,"起点",dx<=0,1-exit);
            label(g,f,b,"终点",dx>0,1-exit);
        }
        if(planning && px>10 && f.width(quote)+14<w){
            int tw=f.width(quote);
            int tx=Math.max(x+6,Math.min(x+w-tw-6,b[0]-tw/2));
            int ty=Math.min(y+h-40,b[1]<y+45?b[1]+21:b[1]-29);
            g.fill(tx-4,ty-3,tx+tw+4,ty+12,0xf2101918);
            g.drawString(f,quote,tx,ty,valid?GOLD:0xffff725c,false);
        }
        if(!planning && progress>0 && exit<1){
            double t=film.progress()+exit*48/Math.max(1,px);
            int[] at=view.worldToScreen(from.getX()+dx*t,from.getZ()+dz*t,x,y,w,h);
            plane(g,f,at[0],at[1],angle,1-exit,now);
        }
        return quote;
    }

    private static void label(GuiGraphics g,Font f,int[] p,String name,boolean right,double opacity){
        if(opacity<0.03)return;
        int w=f.width(name),x=p[0]+(right?7:-7-w),y=p[1]-4;
        g.fill(x-2,y-2,x+w+2,y+10,alpha(0xd512201e,opacity));
        g.drawString(f,name,x,y,alpha(GOLD,opacity),false);
        g.fill(p[0]-2,p[1]-2,p[0]+3,p[1]+3,alpha(GOLD,opacity));
    }

    private static int alpha(int color,double k){
        return ((int)Math.round((color>>>24)*k)<<24)|(color&0xffffff);
    }
    private static String pad(int n){return n<10?"0"+n:Integer.toString(n);}

    private static void frame(GuiGraphics g,Font font,int w,int h,int index,int count,double age){
        double a=RadioReconFilm.fade(age);
        if(a<0.003)return;
        int edge=alpha(PAPER,a),rail=alpha(CHARCOAL,a);
        g.fill(0,0,w,h,alpha(0x22e3cfac,a));
        if(age<0.22)g.fill(0,0,w,h,alpha(0x99fff6dc,1-age/0.22));
        g.renderOutline(0,0,w,h,edge);
        if(w<12 || h<16)return;
        for(int top:new int[]{1,h-5}){
            g.fill(1,top,w-1,top+4,rail);
            for(int i=3;i+3<w-2;i+=7)g.fill(i,top+1,i+3,top+3,edge);
        }
        if(w<24 || h<26)return;
        for(int x:new int[]{3,w-4})for(int y:new int[]{7,h-8}){
            g.fill(x,y,x+(x==3?5:-4),y+1,edge);
            g.fill(x,y,x+1,y+(y==7?5:-4),edge);
        }
        g.fill(w/2-3,h/2,w/2+4,h/2+1,edge);
        g.fill(w/2,h/2-3,w/2+1,h/2+4,edge);
        // Vanilla font treats very small alpha as opaque. Keep glyphs wholly inside the gate.
        if(h<44 || a<0.025)return;
        String number="F"+pad(index)+"/"+pad(count);
        if(font.width(number)+20<=w)stamp(g,font,number,10,9,edge,rail);
        if(w>=54 && font.width("35MM")+20<=w)stamp(g,font,"35MM",w-10-font.width("35MM"),h-17,edge,rail);
    }
    private static void stamp(GuiGraphics g,Font font,String text,int x,int y,int fg,int bg){
        g.fill(x-1,y-1,x+font.width(text)+1,y+9,bg);
        g.drawString(font,text,x,y,fg,false);
    }

    private static void plane(GuiGraphics g,Font font,int x,int y,double angle,double opacity,double now){
        var pose=g.pose();
        pose.pushPose();
        pose.translate(x,y,0);
        pose.mulPose(Axis.ZP.rotation((float)angle));
        pose.pushPose();
        pose.translate(3*Math.cos(angle)+4*Math.sin(angle),4*Math.cos(angle)-3*Math.sin(angle),0);
        silhouette(g,alpha(0x79000000,opacity));
        pose.popPose();
        for(int side:new int[]{-9,9})for(int j=0;j<10;j++)
            g.fill(-3-j*4,side,1-j*4,side+1,alpha(0xb0e7f4ee,opacity*(1-j/10.0)));
        silhouette(g,alpha(0xff12201f,opacity));
        g.fill(-8,-1,10,1,alpha(PAPER,opacity));
        g.fill(-2,-9,0,10,alpha(PAPER,opacity));
        g.fill(0,-5,2,6,alpha(PAPER,opacity));
        g.fill(-8,-4,-7,5,alpha(PAPER,opacity));
        g.fill(-10,-1,-8,1,alpha(0xffff6046,opacity*(0.75+0.25*Math.cos(now*7))));
        pose.popPose();
        g.fill(x,y-16,x+1,y-9,alpha(PAPER,opacity));
        if(opacity<1)g.setColor(1,1,1,(float)opacity);
        try{
            RadioNatoSymbology.drawSymbol(g,font,x,y-24,RadioMarkSnap.AFF_FRIEND,RadioMarkSnap.FN_SURVEY,"RECON","",10);
        }finally{
            if(opacity<1)g.setColor(1,1,1,1);
        }
    }
    private static void silhouette(GuiGraphics g,int c){
        g.fill(-9,-2,9,2,c);g.fill(9,-1,11,1,c);
        g.fill(-3,-10,1,11,c);g.fill(1,-6,3,7,c);
        g.fill(-9,-5,-6,6,c);
    }
}
