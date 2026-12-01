package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Named persistent groups; next/previous browse any number without sending the full configuration to the client. */
public final class CrewWeaponGroupsScreen extends Screen {
    private final long ship;
    private CrewWeaponListPacket data;
    private EditBox name;
    private Button mode,previous,next;
    private int left,top,panelWidth;
    public CrewWeaponGroupsScreen(long ship) { super(Component.translatable("crew.radaraddon.weapon_groups"));this.ship=ship;data=CrewWeaponsClient.list(); }
    private void send(int action,String value) { CrewWeaponsClient.request(action,value,data==null?0:data.page()); }
    @Override protected void init() {
        panelWidth=Math.min(360,width-24);left=(width-panelWidth)/2;top=Math.max(6,(height-224)/2);
        previous=addRenderableWidget(Button.builder(Component.literal("<"),b->send(CrewWeaponPacket.PREV_GROUP,"")).bounds(left+8,top+28,24,18).build());
        next=addRenderableWidget(Button.builder(Component.literal(">"),b->send(CrewWeaponPacket.NEXT_GROUP,"")).bounds(left+panelWidth-32,top+28,24,18).build());
        name=new EditBox(font,left+8,top+54,panelWidth-78,20,Component.translatable("crew.radaraddon.weapon_group_name"));name.setMaxLength(64);
        name.setHint(Component.translatable("crew.radaraddon.weapon_group_name"));addRenderableWidget(name);
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->send(CrewWeaponPacket.RENAME_GROUP,name.getValue())).bounds(left+panelWidth-64,top+54,56,20).build());
        int half=(panelWidth-20)/2;
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_group_new"),b->send(CrewWeaponPacket.CREATE_GROUP,"")).bounds(left+8,top+82,half,20).build());
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_group_delete"),b->send(CrewWeaponPacket.DELETE_GROUP,"")).bounds(left+12+half,top+82,half,20).build());
        mode=addRenderableWidget(Button.builder(Component.empty(),b->send(CrewWeaponPacket.TOGGLE_MODE,"")).bounds(left+8,top+110,panelWidth-16,20).build());
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_group_clear"),b->send(CrewWeaponPacket.CLEAR_GROUP,"")).bounds(left+8,top+138,panelWidth-16,20).build());
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_group_back"),b->onClose()).bounds(left+8,top+194,panelWidth-16,20).build());
        if(data!=null) name.setValue(data.groupInfo().name());refresh();send(CrewWeaponPacket.QUERY,"");
    }
    public void update(CrewWeaponListPacket packet) {
        if(packet.ship()!=ship) return;
        if(name!=null && (data==null || !data.groupInfo().id().equals(packet.groupInfo().id()) || !data.groupInfo().name().equals(packet.groupInfo().name())))
            name.setValue(packet.groupInfo().name());
        data=packet;refresh();
    }
    private void refresh() {
        if(mode==null) return;
        previous.active=next.active=data!=null && data.groupInfo().total()>1;
        mode.setMessage(Component.translatable(data!=null && data.groupInfo().sequential()?"crew.radaraddon.weapon_group_sequential":"crew.radaraddon.weapon_group_salvo"));
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() { if(CrewWeaponsClient.ship()!=ship) minecraft.setScreen(null); }
    @Override public void onClose() { minecraft.setScreen(CrewWeaponsClient.ship()==ship?new CrewWeaponScreen(ship):null); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+panelWidth,top+224,0xF0202826);
        g.drawCenteredString(font,title,width/2,top+8,0xD7E3D8);
        if(data!=null) {
            var group=data.groupInfo();
            var label=Component.translatable("crew.radaraddon.weapon_group_page",CrewWeaponsClient.groupName(group),group.index()+1,group.total());
            g.drawCenteredString(font,Component.literal(font.plainSubstrByWidth(label.getString(),panelWidth-76)),width/2,top+33,0xC7D6CC);
            g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_group_members",group.available(),group.members()),width/2,top+168,0xC7D6CC);
            g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_group_saved"),width/2,top+181,0x8DA396);
        }
        super.render(g,mx,my,partial);
    }
}
