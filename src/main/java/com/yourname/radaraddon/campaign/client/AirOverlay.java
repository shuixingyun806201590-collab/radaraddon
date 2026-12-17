package com.yourname.radaraddon.campaign.client;

import com.yourname.radaraddon.campaign.CampaignUnit;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import java.util.function.DoubleToIntFunction;

final class AirOverlay {
    static int hud(GuiGraphics g,int width){
        String town=CampaignClient.state.getString("airAlarm");
        if(town.isEmpty())return 6;
        String text="空袭警报   /   "+town+"   ·   IL-28 × "+CampaignClient.state.getInt("airCount");
        var font=Minecraft.getInstance().font;
        int x=width/2,r=font.width(text)/2+12;
        g.fill(x-r,5,x+r,23,0xe72e1419);g.fill(x-r,5,x-r+3,23,0xffff624c);
        g.drawCenteredString(font,text,x,10,0xffffd6bd);
        return 27;
    }
    static void paint(GuiGraphics g,DoubleToIntFunction sx,DoubleToIntFunction sy){
        var planes=CampaignClient.state.getList("airRaids",10);
        if(planes.isEmpty())return;
        var font=Minecraft.getInstance().font;
        for(int i=0;i<planes.size();i++){
            var t=planes.getCompound(i);var p=CampaignUnit.vector(t,"p");var v=CampaignUnit.vector(t,"v");
            int x=sx.applyAsInt(p.x),y=sy.applyAsInt(p.z);
            double a=Math.atan2(v.z,v.x),dx=Math.cos(a),dz=Math.sin(a);
            int color=0xffff654f;
            g.fill(x-4,y-4,x+5,y+5,0xdf301317);
            for(int k=-4;k<=9;k++){
                int px=x+(int)Math.round(k*dx),py=y+(int)Math.round(k*dz);
                g.fill(px-1,py-1,px+1,py+1,color);
                if(Math.abs(k)<5){
                    px=x-(int)Math.round(k*dz+Math.abs(k)*.45*dx);
                    py=y+(int)Math.round(k*dx-Math.abs(k)*.45*dz);
                    g.fill(px-1,py-1,px+1,py+1,color);
                }
            }
            if(i!=0)continue;
            String label="IL-28 × "+planes.size()+"  ›  "+t.getString("town");
            g.fill(x-4,y+10,x+font.width(label)+4,y+24,0xdc251217);
            g.drawString(font,label,x,y+13,0xffffc7a9,false);
        }
    }
    private AirOverlay(){}
}
