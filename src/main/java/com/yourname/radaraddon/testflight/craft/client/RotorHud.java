package com.yourname.radaraddon.testflight.craft.client;

import com.yourname.radaraddon.testflight.craft.CraftStatePacket;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;

final class RotorHud {
    private static final int MINT=0xff76ffe0,INK=0xffeafff9,WARN=0xffffc76b;
    private static String decimal(double n){
        long v=Math.round(n*10);
        return (v<0?"-":"")+Math.abs(v)/10+"."+Math.abs(v)%10;
    }

    static void draw(GuiGraphics g,Font font,CraftStatePacket s,Vec3 v,Vec3 pos,Vec3 nose,int width,int rail){
        var info=CraftClient.layout;
        int w=g.guiWidth(),h=g.guiHeight(),cy=h/2;
        boolean armed=info.getBoolean("armed"),weak=info.getBoolean("weak");
        int margin=width>0?9:Math.max(12,w/8);
        int y=width>0?rail-18:cy-34;
        int x=w-margin;
        int left=margin+4;
        int box=Math.min(92,w/4);
        double agl=info.getDouble("clearance");
        boolean known=Double.isFinite(agl);
        int speed=(int)Math.round(Math.hypot(v.x,v.z)*3.6);
        String mode=info.getInt("enginePhase")==0 || !armed?"待机":!s.automatic()?"飞行 · 总距":s.speed()==0?"悬停辅助":"升降 "+Math.round(s.speed());
        boolean overload=info.getBoolean("overload");
        String status=overload?"直升机超载":s.live()==0?"主桨损坏":weak?"升力不足":mode;
        g.fill(margin,y,margin+box,y+62,0x73031920);
        g.fill(margin,y,margin+2,y+12,weak?WARN:MINT);
        g.drawString(font,status,left,y+2,weak?WARN:MINT);
        g.drawString(font,"转速 "+info.getInt("rpm")+" RPM",left,y+15,INK);
        g.drawString(font,"总距 "+Math.round(s.throttle()*100)+"%",left,y+27,MINT);
        g.drawString(font,speed+" km/h",left,y+39,INK);
        g.drawString(font,"主桨 "+s.live()+"/"+info.getInt("engines"),left,y+51,MINT);
        g.fill(margin,y+62,margin+(int)(box*s.throttle()),y+64,MINT);
        int trim=info.getInt("trim");
        if(trim>0 && trim<=100){
            int tick=margin+box*trim/100;
            g.fill(tick-1,y+60,tick+1,y+65,WARN);
        }
        if(info.getBoolean("hasTail")){
            int rpm=info.getInt("tailRpm");
            g.drawString(font,"尾桨 "+rpm+" RPM",left,y+68,rpm>0?MINT:WARN);
        }
        int engineY=y+(info.getBoolean("hasTail")?80:68);
        g.drawString(font,CraftFlightHud.engineLabel(),left,engineY,info.getBoolean("engineOn")?MINT:WARN);
        double mass=info.getDouble("mass");
        String load="机重 "+(mass>0?decimal(mass/1000)+" t":"未知")+"  /  可托举 "+decimal(info.getDouble("liftKg")/1000)+" t";
        String warning=overload?"此直升机超载，需更多螺旋桨提供升力":weak?"主桨受损，升力不足":null;
        int top=Math.max(2,y-(warning==null?14:26));
        int wide=Math.max(font.width(load),warning==null?0:font.width(warning));
        g.fill(margin,top-2,left+wide+4,top+(warning==null?10:22),0x990a171d);
        if(warning!=null)g.drawString(font,warning,left,top,WARN);
        g.drawString(font,load,left,top+(warning==null?0:12),weak?WARN:INK);
        g.fill(x-box,y,x,y+62,0x73031920);
        int mid=y+31;
        g.fill(x-12,y+4,x-11,y+59,MINT);
        for(int i=-4;i<=4;i++){
            int ty=mid+i*6;
            g.fill(x-(i%2==0?19:16),ty,x-12,ty+1,MINT);
        }
        int mark=mid-(int)Math.round(Math.max(-24,Math.min(24,v.y*3)));
        int color=known && agl<6 && v.y<-2?WARN:MINT;
        for(int i=0;i<5;i++)g.fill(x-10+i,mark-i,x-9+i,mark+i+1,color);
        int tx=x-box+4;
        g.drawString(font,known?"离地":"高度",tx,y+4,MINT);
        g.drawString(font,Math.round(known?Math.max(0,agl):pos.y)+" m",tx,y+17,INK);
        g.drawString(font,decimal(v.y),tx,y+34,color);
        g.drawString(font,"m/s",tx,y+47,MINT);
        // Ground drift relative to the nose. A short stationary cross becomes a moving vector.
        double len=Math.hypot(nose.x,nose.z);
        if(len<.01 || w<400)return;
        double dx=(v.z*nose.x-v.x*nose.z)/len,dy=-(v.x*nose.x+v.z*nose.z)/len;
        double scale=Math.min(3,24/Math.max(.001,Math.hypot(dx,dy)));
        int cx=w/2,base=cy+42;
        int u=(int)Math.round(dx*scale),t=(int)Math.round(dy*scale);
        g.fill(cx-9,base,cx-3,base+1,MINT);
        g.fill(cx+4,base,cx+10,base+1,MINT);
        int steps=Math.max(Math.abs(u),Math.abs(t));
        for(int i=1;i<steps;i+=2){
            int px=cx+u*i/steps,py=base+t*i/steps;
            g.fill(px,py,px+1,py+1,MINT);
        }
        g.renderOutline(cx+u-2,base+t-2,5,5,INK);
    }
}
