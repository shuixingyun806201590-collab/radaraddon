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
    private final java.util.Map<String,Integer> rates;
    private final int[] settings={-10,22,0,0,0,0,40};
    private static final String[] LABELS={"俯角","仰角","轴 X","轴 Y","轴 Z","炮塔转速","高低机转速"};
    private GroupScreen(GroupSetupPacket packet){
        super(Component.literal("火控编组仪"));
        pivot=packet.pivot();
        lower=packet.lower();
        settings[5]=packet.yawRate();
        rates=packet.rates();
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
        name=addRenderableWidget(new EditBox(font,x-99,y-90,105,16,title));
        name.setMaxLength(20);
        name.setHint(Component.literal("输入组名"));
        name.setValue(label);
        name.setResponder(s->settings[6]=rates.getOrDefault(s.strip(),40));
        setInitialFocus(name);
        button(x+10,y-91,90,lower?"副武器 RMB":"主武器 LMB",()->{lower=!lower;rebuildWidgets();});
        for(int i=0;i<settings.length;i++){
            int n=i,lo=i==0?-45:i==1?0:i==5?0:i==6?5:-16,hi=i==0?0:i==1?85:i==5?120:i==6?90:16;
            button(x+4,y-69+i*20,20,"−",()->adjust(n,lo,hi,-1));
            button(x+80,y-69+i*20,20,"+",()->adjust(n,lo,hi,1));
        }
        button(x-100,y+88,63,"删除组",()->submit(true));
        button(x-31,y+88,62,"取消",this::onClose);
        button(x+37,y+88,63,"保存",()->submit(false));
    }
    private void adjust(int n,int lo,int hi,int direction){
        int value=settings[n];
        if(n==5 && value==0)value=36;
        value+=direction*(n>=5?2:1)*(hasShiftDown()?5:1);
        settings[n]=n==5 && value<5?(settings[n]==5?0:5):Math.max(lo,Math.min(hi,value));
    }
    private void submit(boolean delete){
        if(name.getValue().isBlank())return;
        TankNetwork.sendToServer(new GroupSavePacket(pivot,name.getValue(),lower,settings[0],settings[1],settings[2],settings[3],settings[4],delete,settings[5],settings[6]));
        onClose();
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        int x=width/2,y=height/2;
        g.fill(x-110,y-115,x+110,y+112,0xf0101c22);
        g.drawString(font,title,x-99,y-108,0xffc0efff);
        for(int i=0;i<settings.length;i++){
            g.drawString(font,LABELS[i],x-96,y-64+i*20,0xffb2cdcf);
            g.drawCenteredString(font,i<2?settings[i]+"°":i<5?String.valueOf(settings[i]*.5):settings[i]==0?"默认":settings[i]+"°/s",x+52,y-64+i*20,0xffeffaff);
        }
        g.drawString(font,"Shift ×5 · 轴步长 0.5 格",x-99,y+74,0xff9ab2ba);
        super.render(g,mx,my,dt);
    }
}
