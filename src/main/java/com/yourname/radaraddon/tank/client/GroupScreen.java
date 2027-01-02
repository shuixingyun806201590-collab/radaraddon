package com.yourname.radaraddon.tank.client;

import com.yourname.radaraddon.tank.TankNetwork;
import com.yourname.radaraddon.turret.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class GroupScreen extends Screen {
    private final long pivot;
    private boolean lower;
    private EditBox name;
    private final int[] settings={-10,22,0,0,0};
    private static final String[] LABELS={"俯角","仰角","轴 X","轴 Y","轴 Z"};
    private GroupScreen(GroupSetupPacket packet){
        super(Component.literal("火控编组仪"));
        pivot=packet.pivot();
        lower=packet.lower();
    }
    public static void open(GroupSetupPacket packet){
        Minecraft.getInstance().setScreen(new GroupScreen(packet));
    }
    private void button(int x,int y,int w,String label,Runnable action){
        addRenderableWidget(Button.builder(Component.literal(label),b->action.run()).bounds(x,y,w,18).build());
    }
    @Override protected void init(){
        int x=width/2,y=height/2;
        String label=name==null?"":name.getValue();
        name=addRenderableWidget(new EditBox(font,x-99,y-77,105,16,title));
        name.setMaxLength(20);
        name.setHint(Component.literal("输入组名"));
        name.setValue(label);
        setInitialFocus(name);
        button(x+10,y-78,90,lower?"副武器 RMB":"主武器 LMB",()->{lower=!lower;rebuildWidgets();});
        for(int i=0;i<5;i++){
            int n=i,lo=i==0?-45:i==1?0:-16,hi=i==0?0:i==1?85:16;
            button(x+4,y-54+i*20,20,"−",()->settings[n]=Math.max(lo,settings[n]-1));
            button(x+80,y-54+i*20,20,"+",()->settings[n]=Math.min(hi,settings[n]+1));
        }
        button(x-100,y+66,63,"删除组",()->submit(true));
        button(x-31,y+66,62,"取消",this::onClose);
        button(x+37,y+66,63,"保存",()->submit(false));
    }
    private void submit(boolean delete){
        if(name.getValue().isBlank())return;
        TankNetwork.sendToServer(new GroupSavePacket(pivot,name.getValue(),lower,settings[0],settings[1],settings[2],settings[3],settings[4],delete));
        onClose();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        int x=width/2,y=height/2;
        g.fill(x-110,y-103,x+110,y+95,0xf0101c22);
        g.drawString(font,title,x-99,y-95,0xffc0efff);
        for(int i=0;i<5;i++){
            g.drawString(font,LABELS[i],x-96,y-49+i*20,0xffb2cdcf);
            g.drawCenteredString(font,i<2?settings[i]+"°":String.valueOf(settings[i]*.5),x+52,y-49+i*20,0xffeffaff);
        }
        g.drawString(font,"同名覆盖 · 轴偏移步长 0.5 格",x-99,y+51,0xff9ab2ba);
        super.render(g,mx,my,dt);
    }
}
