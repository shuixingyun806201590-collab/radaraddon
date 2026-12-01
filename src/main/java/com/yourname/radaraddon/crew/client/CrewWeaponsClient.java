package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Server-confirmed armament list, scoped to the current occupied vehicle. */
@Mod.EventBusSubscriber(modid="radaraddon",value=Dist.CLIENT)
public final class CrewWeaponsClient {
    private CrewWeaponsClient() {}
    private static CrewWeaponListPacket list;
    private static long requestedShip=-1,requestedAt=Long.MIN_VALUE/2;
    private static boolean openDown,nextDown;
    public static CrewWeaponListPacket list() { return list; }
    public static Component groupName(CrewWeaponGroupInfo group) {
        return group.name().isEmpty()?Component.translatable("crew.radaraddon.weapon_group_default",group.index()+1):Component.literal(group.name());
    }
    public static long ship() {
        var mc=Minecraft.getInstance();
        if(mc.player==null || mc.level==null || !mc.player.isAlive() || mc.player.isSpectator()
            || !(mc.player.getVehicle() instanceof CrewSeatEntity seat) || seat.seatCell()==null
            || (seat.seatRole()!=CrewSeatAssign.ROLE_GUNNER && seat.seatRole()!=CrewSeatAssign.ROLE_COMMANDER)
            || !CrewGunView.statusFresh()) return -1;
        var ship=VsPhysics.shipAt(mc.level,seat.seatCell());
        var status=CrewGunView.status();
        return ship!=null && VsPhysics.shipId(ship)==status.shipId?status.shipId:-1;
    }
    public static void request(int action,String id,int page) {
        long ship=ship();if(ship<0) return;
        if(action!=CrewWeaponPacket.QUERY && list==null) { request(CrewWeaponPacket.QUERY,"",page);return; }
        var group=list==null?CrewWeaponGroupInfo.EMPTY:list.groupInfo();
        CrewNetwork.sendToServer(new CrewWeaponPacket(ship,action,id,page,group.id(),group.revision()));
        requestedShip=ship;requestedAt=Minecraft.getInstance().level.getGameTime();
    }
    public static void receive(CrewWeaponListPacket packet) {
        if(packet.ship()!=ship()) return;
        list=packet;
        if(Minecraft.getInstance().screen instanceof CrewWeaponScreen screen) screen.update(packet);
        if(Minecraft.getInstance().screen instanceof CrewWeaponGroupsScreen screen) screen.update(packet);
        if(Minecraft.getInstance().screen instanceof CrewWeaponToolsScreen screen) screen.update(packet);
    }
    public static void tool(int action) {
        long ship=ship();var status=CrewGunView.status();
        if(list==null || ship<0 || list.ship()!=ship || status==null || !CrewDesignateRules.holds(status.state)
            || status.weaponEpoch!=list.epoch() || !list.tools().supports(action)) return;
        CrewNetwork.sendToServer(new CrewWeaponToolPacket(ship,list.epoch(),action));
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if(e.phase!=TickEvent.Phase.END) return;
        // These keys are shared with the airborne HUD. Forge may give the click to only one mapping; use held edges.
        boolean od=CrewGunKeys.WEAPONS.isDown(),nd=CrewGunKeys.NEXT_WEAPON.isDown();
        boolean open=od&&!openDown,next=nd&&!nextDown;openDown=od;nextDown=nd;
        while(CrewGunKeys.WEAPONS.consumeClick()) { }
        while(CrewGunKeys.NEXT_WEAPON.consumeClick()) { }
        var mc=Minecraft.getInstance();long ship=ship();
        if(ship<0) { list=null;requestedShip=-1;return; }
        if(list!=null && list.ship()!=ship) list=null;
        if(mc.screen==null && open) { mc.setScreen(new CrewWeaponScreen(ship));return; }
        // N belongs to the thermal channel while the EO camera owns input; still consume its held edge.
        if(mc.screen==null && next && !CrewOpticalClient.inputOwned()) { request(CrewWeaponPacket.NEXT,"",list==null?0:list.page());return; }
        if(requestedShip!=ship || list==null && mc.level.getGameTime()-requestedAt>=20)
            request(CrewWeaponPacket.QUERY,"",0);
    }
    @SubscribeEvent public static void render(RenderGuiEvent.Post e) {
        var mc=Minecraft.getInstance();
        if(mc.screen!=null || mc.options.hideGui || CrewOpticalClient.inputOwned() || ship()<0 || list==null) return;
        var g=e.getGuiGraphics();
        Component name=list.grouped()?Component.translatable("crew.radaraddon.weapon_group_hud",groupName(list.groupInfo()),list.groupCount(),list.selectedName()):list.selectedName();
        Component hint=Component.translatable("crew.radaraddon.weapon_keys",CrewGunKeys.WEAPONS.getTranslatedKeyMessage(),CrewGunKeys.NEXT_WEAPON.getTranslatedKeyMessage());
        int max=Math.max(40,g.guiWidth()/2-20);
        String label=mc.font.plainSubstrByWidth(name.getString(),max);
        g.fill(6,7,Math.min(g.guiWidth()-6,Math.max(mc.font.width(label),mc.font.width(hint))+14),35,0xD0212827);
        g.drawString(mc.font,label,10,10,0xE0E8D7,false);
        g.drawString(mc.font,hint,10,23,0x9DA9A4,false);
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) {
        list=null;requestedShip=-1;requestedAt=Long.MIN_VALUE/2;
        openDown=nextDown=false;
    }
}
