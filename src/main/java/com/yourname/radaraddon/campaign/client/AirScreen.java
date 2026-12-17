package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Read-only, OP-only status view, fed through the existing campaign snapshot. */
final class AirScreen extends Screen {
    private int scroll;
    AirScreen(){super(Component.literal("战区空军调度"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public boolean mouseScrolled(double x,double y,double amount){
        scroll=Math.max(0,scroll-(int)Math.signum(amount)*2);return true;
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);
        int w=Math.min(width-24,480),x=(width-w)/2,y=16;
        g.fill(x,y,x+w,height-y,0xf50b1922);
        g.fill(x,y,x+3,y+28,0xff63d3c2);
        g.drawString(font,title,x+12,y+10,0xfff6efe1,false);
        g.drawString(font,"AIR   /   OPS",x+w-73,y+10,0xff67d8cb,false);
        var lines=CampaignClient.state.getList("airStatus",8);
        int n=Math.max(1,(height-90)/17);
        scroll=Math.min(scroll,Math.max(0,lines.size()-n));
        if(lines.isEmpty())g.drawString(font,"会话结束，请重新执行 /campaign air",x+12,y+41,0xffffbe85,false);
        for(int i=0;i<n&&i+scroll<lines.size();i++){
            String line=lines.getString(i+scroll);
            int by=y+32+i*17;
            if(i%2==0)g.fill(x+6,by,x+w-6,by+17,0xff142c39);
            int color=line.startsWith("机场")?0xff7be7d4:line.startsWith("空袭")?0xffffb38f:0xffdae5ed;
            String shown=font.plainSubstrByWidth(line,w-26);
            g.drawString(font,shown,x+12,by+4,color,false);
            if(!shown.equals(line)&&my>=by&&my<by+17)g.renderTooltip(font,Component.literal(line),mx,my);
        }
        g.drawString(font,"滚轮翻阅   /   ESC 返回",x+12,height-y-17,0xff91b2c2,false);
        super.render(g,mx,my,partial);
    }
}
