package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;

public final class SiegeXaeroLayer {
    private SiegeXaeroLayer(){}

    public static void paint(GuiGraphics g,int w,int h,double camX,double camZ,double scale,double div){
        var mc=Minecraft.getInstance();
        var t=SiegeClient.siege;
        var points=SiegeClient.points;
        if(t==null || mc.level==null || points.length==0 || !(scale>1e-9) || !(div>0))return;
        if(!CampaignClient.state.getString("dimension").equals(mc.level.dimension().location().toString()))return;
        double u=scale/div,ox=w*.5-camX*scale,oy=h*.5-camZ*scale;
        double cx=ox+t.getInt("cx")*u,cy=oy+t.getInt("cz")*u,r=SiegeClient.cityRadius*u;
        if(r>0 && (cx+1.1*r+60<0 || cx-1.1*r-60>w || cy+1.1*r+60<0 || cy-1.1*r-60>h))return;
        int[] blue=SiegeClient.hqOurs,red=SiegeClient.hqFoe;
        var c=new ThreatCanvas(g.pose().last().pose(),(float)(1/mc.getWindow().getGuiScale()));
        c.begin();
        try{
            if(r>1){
                int n=Math.max(24,Math.min(360,(int)(r*.45)));
                for(int i=0;i<n;i++){
                    double a=i*2*Math.PI/n,b=(i+.55)*2*Math.PI/n;
                    c.mapLine(cx+r*Math.cos(a),cy+r*Math.sin(a),cx+r*Math.cos(b),cy+r*Math.sin(b),.7,0x7e8792,.72f);
                }
            }
            for(int i=0;i<points.length;i++){
                var p=points[i];
                for(int j:p.links())if(j>i && j<points.length){
                    var q=points[j];
                    c.mapLine(ox+p.x()*u,oy+p.z()*u,ox+q.x()*u,oy+q.z()*u,.75,0x7e8792,.8f);
                }
            }
            if(r>0 && !t.contains("defenseLeft")){
                double base=t.getInt("hqRadius")*u;
                base(c,blue,ox,oy,u,base,SiegeHud.OURS);
                base(c,red,ox,oy,u,base,SiegeHud.FOE);
            }
            for(var p:points){
                double x=ox+p.x()*u,y=oy+p.z()*u,size=Math.max(2,p.r()*u);
                if(x+size+9<0 || x-size-9>w || y+size+9<0 || y-size-9>h)continue;
                int rgb=p.color()&0xffffff;
                var ring=SiegeHud.circle(x,y,size);
                c.fill(ring,rgb,.19f);
                c.stroke(ring,true,1.5,rgb,.95f);
                if(p.contested())c.stroke(SiegeHud.arc(x,y,Math.max(9,size+3),.76,false),false,1.7,0xd98a2b,1f);
                if(u>=.055){
                    var badge=SiegeHud.circle(x,y,7);
                    c.fill(badge,0x16191d,.82f);
                    c.stroke(badge,true,1,rgb,1f);
                }
            }
        }finally{c.end();}
        if(u<.055)return;
        for(var p:points){
            int x=(int)Math.round(ox+p.x()*u),y=(int)Math.round(oy+p.z()*u);
            if(x>=0 && x<w && y>=0 && y<h)g.drawCenteredString(mc.font,p.code(),x,y-4,SiegeHud.TEXT);
        }
        if(r>0 && !t.contains("defenseLeft")){
            label(g,blue,ox,oy,u,"我方基地");
            label(g,red,ox,oy,u,"敌方基地");
        }
    }

    private static void base(ThreatCanvas c,int[] a,double ox,double oy,double u,double r,int col){
        if(a.length<3)return;
        double x=ox+a[0]*u,y=oy+a[2]*u;
        c.stroke(SiegeHud.circle(x,y,Math.max(3,r)),true,1.5,col&0xffffff,.72f);
        if(u<.055)return;
        double[] shield={x-6,y-6,x+6,y-6,x+5,y+2,x,y+7,x-5,y+2};
        c.fill(shield,col&0xffffff,.96f);
        c.stroke(shield,true,1,0xf3f3ef,.9f);
    }

    private static void label(GuiGraphics g,int[] a,double ox,double oy,double u,String name){
        if(a.length<3)return;
        XaeroLabels.current().priority(g,Minecraft.getInstance().font,name,
                (int)Math.round(ox+a[0]*u),(int)Math.round(oy+a[2]*u),19);
    }
}
