package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** A confirmed mode belongs to the current weapon epoch, never to a client-side tentative choice. */
public final class CrewWeaponProfileScreen extends Screen {
    private final long ship,epoch;
    private final Component weapon;
    private CrewWeaponProfile confirmed;
    private final Button[] choices=new Button[5];
    private int left,top,panelWidth,ticks;
    public CrewWeaponProfileScreen(long ship,long epoch,Component weapon) {
        super(Component.translatable("crew.radaraddon.profile_title"));this.ship=ship;this.epoch=epoch;this.weapon=weapon;
    }
    @Override protected void init() {
        panelWidth=Math.min(360,width-16);left=(width-panelWidth)/2;top=Math.max(2,(height-236)/2);
        for(int i=0;i<choices.length;i++) {
            final int choice=i;
            choices[i]=addRenderableWidget(Button.builder(Component.empty(),b->send(CrewWeaponProfilePacket.SET,choice))
                .bounds(left+8,top+48+i*26,panelWidth-16,22)
                .tooltip(Tooltip.create(Component.translatable("crew.radaraddon.profile_hint."+i))).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(left+8,top+206,panelWidth-16,20).build());
        refresh();send(CrewWeaponProfilePacket.QUERY,0);
    }
    private void send(int action,int choice) { CrewNetwork.sendToServer(new CrewWeaponProfilePacket(ship,epoch,action,choice)); }
    public static void receive(CrewWeaponProfileStatePacket packet) {
        if(Minecraft.getInstance().screen instanceof CrewWeaponProfileScreen screen && packet.ship()==screen.ship && packet.epoch()==screen.epoch) {
            screen.confirmed=packet.profile();screen.refresh();
        }
    }
    private void refresh() {
        var status=CrewGunView.status();
        boolean allowed=confirmed!=null && status!=null && status.weaponEpoch==epoch && CrewDesignateRules.holds(status.state);
        for(int i=0;i<choices.length;i++) if(choices[i]!=null) {
            boolean selected=confirmed!=null && confirmed.selected()==i;
            choices[i].active=allowed && confirmed.supports(i) && !selected;
            var name=Component.translatable("crew.radaraddon.profile."+i);
            choices[i].setMessage(selected?Component.translatable("crew.radaraddon.profile_selected",name):name);
        }
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        var status=CrewGunView.status();
        if(CrewWeaponsClient.ship()!=ship || status==null || status.weaponEpoch!=epoch) { minecraft.setScreen(null);return; }
        refresh();if(++ticks%20==0) send(CrewWeaponProfilePacket.QUERY,0);
    }
    @Override public void onClose() { minecraft.setScreen(CrewWeaponsClient.ship()==ship?new CrewWeaponToolsScreen(ship):null); }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        renderBackground(g);g.fill(left,top,left+panelWidth,top+236,0xF0202826);
        g.drawCenteredString(font,title,width/2,top+8,0xD7E3D8);
        g.drawCenteredString(font,font.plainSubstrByWidth(weapon.getString(),panelWidth-16),width/2,top+28,0xB6C9BB);
        Component note=Component.translatable(confirmed==null?"crew.radaraddon.profile_wait":confirmed.supported()==0?"crew.radaraddon.profile_unavailable":"crew.radaraddon.weapon_tools_primary");
        g.drawCenteredString(font,font.plainSubstrByWidth(note.getString(),panelWidth-16),width/2,top+185,0x8DA396);
        super.render(g,mx,my,partial);
    }
}
