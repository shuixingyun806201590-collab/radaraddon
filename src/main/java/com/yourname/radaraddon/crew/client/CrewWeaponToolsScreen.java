package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Physical-weapon controls confirmed by the server; group operations apply to the first member only. */
public final class CrewWeaponToolsScreen extends Screen {
    private final long ship;
    private CrewWeaponListPacket data;
    private final Map<Integer,Button> buttons=new LinkedHashMap<>();
    private int left,top,panelWidth;
    public CrewWeaponToolsScreen(long ship) { super(Component.translatable("crew.radaraddon.weapon_tools"));this.ship=ship;data=CrewWeaponsClient.list(); }
    @Override protected void init() {
        panelWidth=Math.min(340,width-24);left=(width-panelWidth)/2;top=Math.max(2,(height-236)/2);buttons.clear();
        int i=0;for(int action:new int[]{CrewWeaponTools.LOCK,CrewWeaponTools.LASER,CrewWeaponTools.STABILIZER,CrewWeaponTools.PROXIMITY,CrewWeaponTools.GPS,CrewWeaponTools.PROFILE,CrewWeaponTools.OPTICAL,CrewWeaponTools.IR,CrewWeaponTools.ARM}) {
            int row=i/2,buttonWidth=i<8?(panelWidth-20)/2:panelWidth-16;
            int x=left+8+(i%2==1?buttonWidth+4:0);i++;
            buttons.put(action,addRenderableWidget(Button.builder(Component.empty(),b->{
                if(action==CrewWeaponTools.GPS && data!=null) minecraft.setScreen(new CrewWeaponTargetScreen(ship,data.epoch(),data.selectedName()));
                else if(action==CrewWeaponTools.PROFILE && data!=null) minecraft.setScreen(new CrewWeaponProfileScreen(ship,data.epoch(),data.selectedName()));
                else { CrewWeaponsClient.tool(action);if(action==CrewWeaponTools.OPTICAL)minecraft.setScreen(null); }
            }).bounds(x,top+44+row*24,buttonWidth,22).build()));
        }
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_members"),b->{
            if(data!=null)minecraft.setScreen(new CrewWeaponMembersScreen(ship,data.epoch()));
        }).bounds(left+8,top+164,panelWidth-16,22).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+8,top+206,panelWidth-16,20).build());
        refresh();CrewWeaponsClient.request(CrewWeaponPacket.QUERY,"",data==null?0:data.page());
    }
    public void update(CrewWeaponListPacket packet) { if(packet.ship()==ship) { data=packet;refresh(); } }
    private void refresh() {
        var status=CrewGunView.status();
        for(var entry:buttons.entrySet()) {
            int action=entry.getKey();var button=entry.getValue();
            button.active=data!=null && status!=null && CrewDesignateRules.holds(status.state) && data.epoch()==status.weaponEpoch && data.tools().supports(action);
            var name=Component.translatable("crew.radaraddon.weapon_tool."+action);
            button.setMessage(action==CrewWeaponTools.GPS || action==CrewWeaponTools.PROFILE || action==CrewWeaponTools.OPTICAL || action==CrewWeaponTools.ARM?name:
                Component.translatable("crew.radaraddon.weapon_tool_state",name,Component.translatable(data!=null && data.tools().on(action)?"options.on":"options.off")));
        }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if(CrewWeaponsClient.ship()!=ship) minecraft.setScreen(null);else refresh(); }
    @Override public void onClose() { minecraft.setScreen(CrewWeaponsClient.ship()==ship?new CrewWeaponScreen(ship):null); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+panelWidth,top+236,0xF0202826);
        g.drawCenteredString(font,title,width/2,top+8,0xD7E3D8);
        if(data!=null) g.drawCenteredString(font,font.plainSubstrByWidth(data.selectedName().getString(),panelWidth-16),width/2,top+28,0xB6C9BB);
        g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_tools_primary"),width/2,top+189,0x8DA396);
        super.render(g,mx,my,partial);
    }
}
