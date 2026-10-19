package com.yourname.radaraddon.campaign.client;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
public final class CampaignMapScreen extends Screen {
    private double cx,cz,zoom=.015;
    public CampaignMapScreen(){super(Component.literal("区域战役"));}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){g.fill(0,0,width,height,0xff101922);CampaignClient.paint(g,width,height,cx,cz,zoom,1);g.fill(0,0,width,28,0xdf081016);g.drawString(font,"区域战役 · 拖动平移 / 滚轮缩放 / ESC 返回",12,10,0xffe1e8e9,false);g.drawString(font,"色块为公开边界；部队仅显示已获取情报，问号表示失联。",12,height-18,0xffbac7cf,false);super.render(g,mx,my,partial);}
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){if(button==0){cx-=dx/zoom;cz-=dy/zoom;return true;}return super.mouseDragged(x,y,button,dx,dy);}
    @Override public boolean mouseScrolled(double x,double y,double delta){zoom=Math.max(.004,Math.min(2,zoom*Math.pow(1.2,delta)));return true;}
}
