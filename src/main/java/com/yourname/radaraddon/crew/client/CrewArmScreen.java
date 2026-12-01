package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Receiver controls, no client-picked emitter identity. A group operates its primary physical mount. */
public final class CrewArmScreen extends Screen {
    private final long ship,epoch;
    private int left,top,w,ticks;
    public CrewArmScreen(long ship,long epoch){super(Component.translatable("crew.radaraddon.arm_title"));this.ship=ship;this.epoch=epoch;}
    @Override protected void init(){
        w=Math.min(360,width-24);left=(width-w)/2;top=Math.max(2,(height-202)/2);
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.arm_cycle"),b->CrewArmClient.action(CrewArmActionPacket.CYCLE)).bounds(left+8,top+112,w-16,22).build());
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.arm_clear"),b->CrewArmClient.action(CrewArmActionPacket.CLEAR)).bounds(left+8,top+138,w-16,22).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+8,top+174,w-16,20).build());
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        var s=CrewGunView.status();if(CrewWeaponsClient.ship()!=ship||s==null||s.weaponEpoch!=epoch){minecraft.setScreen(null);return;}
        if(++ticks%10==0)CrewArmClient.action(CrewArmActionPacket.QUERY);
    }
    @Override public void onClose(){minecraft.setScreen(CrewWeaponsClient.ship()==ship?new CrewWeaponToolsScreen(ship):null);}
    @Override public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);g.fill(left,top,left+w,top+202,0xF0202826);g.drawCenteredString(font,title,width/2,top+9,0xD7E3D8);
        var p=CrewArmClient.state();g.drawCenteredString(font,CrewArmClient.detail(p),width/2,top+34,0xD8CC9F);
        if(p!=null){
            if(p.state()!=0)g.drawCenteredString(font,Component.translatable("crew.radaraddon.arm_kind."+p.selectedKind()),width/2,top+50,0x91D6A1);
            g.drawCenteredString(font,Component.translatable("crew.radaraddon.arm_count",p.contacts().size()),width/2,top+66,0xB6C9BB);
        }
        g.drawCenteredString(font,font.plainSubstrByWidth(Component.translatable("crew.radaraddon.arm_help").getString(),w-16),width/2,top+88,0x8DA396);
        super.render(g,mx,my,partial);
    }
}
