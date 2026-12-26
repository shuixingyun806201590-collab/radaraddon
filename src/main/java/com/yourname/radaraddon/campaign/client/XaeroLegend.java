package com.yourname.radaraddon.campaign.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;

/** Both the switch state and its hit targets live entirely in the GuiMap client. */
public record XaeroLegend(int x,int y,int width,int cell,int button) {
    private static final int HEIGHT=22, BOTTOM_GAP=4;
    private static final int FULL_DISTANCE=6, HIDE_DISTANCE=28;
    private static final String[] TYPES={"RADAR","PAC","COASTAL","STRIKE"};
    private static boolean sam=true,asm=true;
    public static boolean sam() { return sam; }
    public static boolean asm() { return asm; }

    public static XaeroLegend place(Screen screen,Font font) {
        int button=Math.max(font.width("防空圈"),font.width("反舰圈"))+15;
        int cell=34;
        for (String type:TYPES) cell=Math.max(cell,font.width(XaeroNodes.label(type))+18);
        var layout=bottom(screen.width,screen.height,cell,button);
        // Keep the native right-hand controls and bottom toolbar accessible. Other
        // mods can add extra native widgets, so check their actual positions too.
        while (layout!=null) {
            int top=layout.y;
            for (var child:screen.children()) {
                if (!(child instanceof AbstractWidget w) || !w.visible || w.getHeight()>screen.height/2) continue;
                if (layout.x<w.getX()+w.getWidth()+3 && layout.x+layout.width>w.getX()-3
                        && layout.y<w.getY()+w.getHeight()+3 && layout.y+HEIGHT>w.getY()-3)
                    top=Math.min(top,w.getY()-HEIGHT-4);
            }
            if (top==layout.y) break;
            layout=at(screen.width,top,cell,button);
        }
        return layout;
    }

    static XaeroLegend bottom(int screenWidth,int screenHeight,int cell,int button) {
        var bar=at(screenWidth,screenHeight-HEIGHT-BOTTOM_GAP,cell,button);
        // Xaero paints its centred zoom readout directly, outside the widget list.
        if (bar!=null && bar.x<screenWidth/2+24)
            return at(screenWidth,screenHeight-HEIGHT-18,cell,button);
        return bar;
    }

    private static XaeroLegend at(int screenWidth,int top,int cell,int button) {
        if (top<6) return null;
        int right=screenWidth-32;
        if (right<cell*4+2*button+25) cell=16;
        int width=cell*4+button*2+19;
        return width>right-6 ? null : new XaeroLegend(right-width,top,width,cell,button);
    }

    // Distance to the whole bar keeps both switches and the gap between them at full opacity.
    int opacity(double mx,double my) {
        double dx=Math.max(0,Math.max(x-mx,mx-(x+width)));
        double dy=Math.max(0,Math.max(y-my,my-(y+HEIGHT)));
        double distance=Math.hypot(dx,dy);
        if (distance<=FULL_DISTANCE) return 255;
        if (!(distance<HIDE_DISTANCE)) return 0;
        double t=(HIDE_DISTANCE-distance)/(HIDE_DISTANCE-FULL_DISTANCE);
        int alpha=(int)Math.round(255*t*t*(3-2*t));
        // Minecraft Font treats alpha 0..3 as an opaque RGB colour.
        return alpha<4 ? 0 : alpha;
    }

    public boolean contains(double mx,double my) {
        return mx>=x && mx<x+width && my>=y && my<y+HEIGHT;
    }

    int buttonX(boolean sea) { return x+width-6-button-(sea?0:button+3); }
    private boolean onButton(double mx,double my,boolean sea) {
        int left=buttonX(sea);
        return mx>=left && mx<left+button && my>=y+3 && my<y+HEIGHT-3;
    }

    public boolean toggle(double mx,double my) {
        if (onButton(mx,my,false)) sam=!sam;
        else if (onButton(mx,my,true)) asm=!asm;
        else return false;
        return true;
    }

    public boolean drawIfNear(GuiGraphics g,Font font,double mx,double my,float minPx) {
        int alpha=opacity(mx,my);
        if (alpha==0) return false;
        ThreatCanvas c=new ThreatCanvas(g.pose().last().pose(),minPx);
        c.begin();
        try { drawBase(c,mx,my,alpha); }
        finally { c.end(); }
        int a=alpha<<24;
        if (cell>16) for (int i=0;i<TYPES.length;i++)
            g.drawString(font,XaeroNodes.label(TYPES[i]),x+20+i*cell,y+7,a|0xd6dce1,false);
        g.drawString(font,"防空圈",buttonX(false)+11,y+7,a|foreground(false),false);
        g.drawString(font,"反舰圈",buttonX(true)+11,y+7,a|foreground(true),false);
        return true;
    }

    void drawBase(ThreatCanvas c,double mx,double my,int alpha) {
        c.alpha=alpha/255f;
        pill(c,x,y,width,HEIGHT,0xdb141c20);
        c.mapLine(buttonX(false)-3.5,y+4,buttonX(false)-3.5,y+HEIGHT-4,1,0x8c9ca4,.4f);
        drawSwitch(c,false,mx,my);
        drawSwitch(c,true,mx,my);
        for(int i=0;i<TYPES.length;i++)
            XaeroNodes.badge(c,TYPES[i],x+13+i*cell,y+HEIGHT/2,false,.74);
    }

    private static int foreground(boolean sea) {
        return (sea?asm:sam) ? (sea?XaeroRange.ASM:XaeroRange.SAM) : 0x9ba3ac;
    }

    private void drawSwitch(ThreatCanvas c,boolean sea,double mx,double my) {
        int left=buttonX(sea),color=sea?XaeroRange.ASM:XaeroRange.SAM;
        boolean checked=sea?asm:sam,hover=onButton(mx,my,sea);
        pill(c,left,y+3,button,HEIGHT-6,checked ? (hover?0x68000000:0x32000000)|color :
                hover ? 0x7459656c : 0x483d484e);
        c.mapLine(left+5,y+11,left+9,y+11,4,foreground(sea),1);
        if (!checked) c.mapLine(left+6,y+11,left+8,y+11,2,0x192024,1);
    }

    private static void pill(ThreatCanvas c,int x,int y,int w,int h,int argb) {
        int r=h/2;
        float alpha=(argb>>>24)/255f;
        c.mapLine(x,y+r,x+w,y+r,h-10,argb,alpha);
        for (int row=0;row<5;row++) {
            int inset=(int)Math.round(r-Math.sqrt(r*r-Math.pow(r-row-.5,2)));
            c.mapLine(x+inset,y+row+.5,x+w-inset,y+row+.5,1,argb,alpha);
            c.mapLine(x+inset,y+h-row-.5,x+w-inset,y+h-row-.5,1,argb,alpha);
        }
    }
}
