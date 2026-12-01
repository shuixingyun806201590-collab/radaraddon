package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Paginated physical mount selection. Group members fire through their original weapon backends. */
public final class CrewWeaponScreen extends Screen {
    private final long ship;
    private CrewWeaponListPacket data;
    private int left,top,panelWidth;
    public CrewWeaponScreen(long ship) {
        super(Component.translatable("crew.radaraddon.weapons"));this.ship=ship;
        data=CrewWeaponsClient.list();
    }
    @Override protected void init() {
        rebuild();
        CrewWeaponsClient.request(CrewWeaponPacket.QUERY,"",data==null?0:data.page());
    }
    public void update(CrewWeaponListPacket packet) {
        if(packet.ship()!=ship) return;
        data=packet;rebuild();
    }
    private void rebuild() {
        clearWidgets();panelWidth=Math.min(460,width-24);left=(width-panelWidth)/2;top=Math.max(6,(height-228)/2);
        int page=data==null?0:data.page();
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.flight_short"),
            b->minecraft.setScreen(new CrewFlightScreen(ship))).bounds(left+panelWidth-195,top+4,52,18).build());
        var members=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_members_short"),
            b->{if(data!=null)minecraft.setScreen(new CrewWeaponMembersScreen(ship,data.epoch()));}).bounds(left+panelWidth-139,top+4,65,18).build());
        members.active=data!=null;
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.radar_contacts"),
            b->minecraft.setScreen(new CrewRadarScreen(ship))).bounds(left+panelWidth-70,top+4,65,18).build());
        if(data!=null) for(int i=0;i<data.entries().size();i++) {
            var row=data.entries().get(i);
            String label=(row.active()?"> ":"")+(page*CrewWeaponListPacket.PAGE_SIZE+i+1)+". "+row.name().getString();
            var button=addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label,panelWidth-48)),
                b->CrewWeaponsClient.request(CrewWeaponPacket.SELECT,row.id(),page)).bounds(left+5,top+26+i*19,panelWidth-41,18).build());
            button.setTooltip(Tooltip.create(Component.translatable("crew.radaraddon.weapon_position",row.name(),row.offset().getX(),row.offset().getY(),row.offset().getZ())));
            var group=addRenderableWidget(Button.builder(Component.literal(row.grouped()?"−":"+"),
                b->CrewWeaponsClient.request(CrewWeaponPacket.TOGGLE_GROUP,row.id(),page)).bounds(left+panelWidth-32,top+26+i*19,27,18).build());
            group.setTooltip(Tooltip.create(Component.translatable(row.grouped()?"crew.radaraddon.weapon_remove_group":"crew.radaraddon.weapon_add_group")));
        }
        int y=top+182;
        var prev=addRenderableWidget(Button.builder(Component.literal("<"),b->CrewWeaponsClient.request(CrewWeaponPacket.QUERY,"",page-1)).bounds(left+5,y,24,18).build());
        prev.active=data!=null && page>0;
        var next=addRenderableWidget(Button.builder(Component.literal(">"),b->CrewWeaponsClient.request(CrewWeaponPacket.QUERY,"",page+1)).bounds(left+panelWidth-29,y,24,18).build());
        next.active=data!=null && page<CrewWeaponListPacket.page(Integer.MAX_VALUE,data.total());
        var group=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_use_group",data==null?0:data.groupCount()),
            b->CrewWeaponsClient.request(CrewWeaponPacket.USE_GROUP,"",page)).bounds(left+5,top+204,panelWidth-188,18).build());
        group.active=data!=null && data.groupInfo().members()>0;
        group.setTooltip(Tooltip.create(Component.translatable("crew.radaraddon.weapon_group_help")));
        var tools=addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_tools_short"),
            b->minecraft.setScreen(new CrewWeaponToolsScreen(ship))).bounds(left+panelWidth-178,top+204,58,18).build());
        tools.active=data!=null && data.tools().supported()!=0;
        addRenderableWidget(Button.builder(Component.translatable("crew.radaraddon.weapon_groups"),
            b->minecraft.setScreen(new CrewWeaponGroupsScreen(ship))).bounds(left+panelWidth-116,top+204,58,18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(left+panelWidth-54,top+204,49,18).build());
    }
    @Override public void tick() { if(CrewWeaponsClient.ship()!=ship) onClose(); }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        renderBackground(g);
        g.fill(left,top,left+panelWidth,top+228,0xF0202826);
        var heading=data==null?title:Component.translatable("crew.radaraddon.weapon_list_group",CrewWeaponsClient.groupName(data.groupInfo()));
        g.drawString(font,Component.literal(font.plainSubstrByWidth(heading.getString(),panelWidth-206)),left+6,top+8,0xD7E3D8,false);
        if(data==null || data.entries().isEmpty()) g.drawCenteredString(font,Component.translatable(data==null?"crew.radaraddon.weapon_wait":"crew.radaraddon.weapon_none"),width/2,top+88,0xA5ADA9);
        if(data!=null) g.drawCenteredString(font,Component.translatable("crew.radaraddon.weapon_page",data.page()+1,CrewWeaponListPacket.page(Integer.MAX_VALUE,data.total())+1,data.total()),width/2,top+187,0xA5ADA9);
        super.render(g,mouseX,mouseY,partial);
    }
}
