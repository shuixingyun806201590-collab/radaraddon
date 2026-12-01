package com.yourname.radaraddon.crew.client;

import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.guidance.aam.IrCaptureRules;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Presentation of confirmed facts only. No scans, requests, timing guesses or fire side effects. */
public final class CrewCombatPanel {
    public static final int TEXT=0xFFE0E8D7,DIM=0xFF9DA9A4,GOOD=0xFF91D6A1,WAIT=0xFFD8CC9F;
    private CrewCombatPanel() {}
    private static Component tr(String key,Object... args) { return Component.translatable("crew.radaraddon."+key,args); }
    public static List<CrewCombatLine> weapon(CrewGunStatusPacket s,CrewWeaponListPacket list,Component keys) {
        var rows=new ArrayList<CrewCombatLine>();
        if(list==null || list.ship()!=s.shipId || list.epoch()!=s.weaponEpoch) {
            rows.add(new CrewCombatLine(tr("weapon_wait"),WAIT));
            rows.add(new CrewCombatLine(keys,DIM));return List.copyOf(rows);
        }
        rows.add(new CrewCombatLine(list.selectedName(),TEXT));
        if(list.grouped()) {
            var g=list.groupInfo();
            var name=g.name().isEmpty()?tr("weapon_group_default",g.index()+1):Component.literal(g.name());
            rows.add(new CrewCombatLine(tr("combat.group",name,g.available(),g.members(),tr(g.sequential()?"combat.sequential":"combat.salvo")),DIM));
        }
        rows.add(new CrewCombatLine(tr(s.designated?"combat.designated":"combat.control."+s.state),DIM));
        boolean pending=(s.controls&CrewGunStatusPacket.C_FIRE_PENDING)!=0;
        boolean ready=CrewDesignateRules.holds(s.state) && (s.flags&(CrewGunStatusPacket.F_LAID|CrewGunStatusPacket.F_LOADED))==(CrewGunStatusPacket.F_LAID|CrewGunStatusPacket.F_LOADED) && s.reason==CrewGunRules.R_NONE && !pending;
        Component state=pending?tr("combat.pending"):!CrewDesignateRules.holds(s.state)?tr("combat.unavailable"):
            ready?tr("combat.ready"):s.reason!=CrewGunRules.R_NONE?tr("gun_why."+s.reason):
            tr((s.flags&CrewGunStatusPacket.F_LOADED)!=0?"gun_hud_loaded":"gun_hud_unloaded");
        rows.add(new CrewCombatLine(state,ready?GOOD:WAIT));
        // Group counts belong to the primary weapon; do not total shared magazines or imply all members are ready.
        Component ammo=(s.controls&CrewGunStatusPacket.C_AMMO_COUNT)!=0?tr("weapon_rounds",Math.max(0,s.ap)):
            tr("combat.rounds",Math.max(0,s.ap),Math.max(0,s.he));
        rows.add(new CrewCombatLine(list.grouped()?tr("combat.primary",ammo):ammo,TEXT));
        if((s.controls&CrewGunStatusPacket.C_AMMO_COUNT)==0)rows.add(new CrewCombatLine(tr("combat.charges",Math.max(0,s.carts)),DIM));
        if(s.ammoSelection) {
            boolean locked=(s.flags&CrewGunStatusPacket.F_AMMO_LOCKED)!=0;
            boolean he=(s.flags&(locked&&(s.flags&CrewGunStatusPacket.F_SHOT_KNOWN)!=0?CrewGunStatusPacket.F_SHOT_HE:CrewGunStatusPacket.F_HE))!=0;
            rows.add(new CrewCombatLine(tr(locked?"combat.ammo_locked":"combat.ammo_next",tr(he?"ammo_he":"ammo_ap")),locked?WAIT:DIM));
        }
        rows.add(new CrewCombatLine(keys,DIM));return List.copyOf(rows);
    }
    public static List<CrewCombatLine> sensors(CrewGunStatusPacket s,CrewWeaponListPacket list,CrewRadarFramePacket radar,CrewIrStatePacket ir,CrewArmStatePacket arm,Component radarKey,Component irKey,Component armKey) {
        var rows=new ArrayList<CrewCombatLine>();
        if((s.controls&CrewGunStatusPacket.C_RADAR)!=0) {
            boolean on=(s.controls&CrewGunStatusPacket.C_RADAR_ON)!=0;
            rows.add(new CrewCombatLine(tr("radar_key",radarKey,tr(on?"on":"off")),on?GOOD:DIM));
            // Power and picture are separate streams: an old lock cannot survive confirmed power-off.
            if(on) {
                rows.add(new CrewCombatLine(radar==null||radar.ship()!=s.shipId?tr("weapon_wait"):
                    tr("combat.radar_state",tr("radar_state."+radar.state()),tr("radar_phase."+radar.phase())),TEXT));
                if(radar!=null&&radar.ship()==s.shipId)rows.add(new CrewCombatLine(tr("combat.tracks",radar.total()),DIM));
            }
        }
        if(list==null || list.ship()!=s.shipId || list.epoch()!=s.weaponEpoch)return List.copyOf(rows);
        if(list.tools().supports(CrewWeaponTools.IR)) {
            if(ir!=null&&(ir.ship()!=s.shipId||ir.epoch()!=s.weaponEpoch))ir=null;
            Component detail=ir==null?tr("weapon_wait"):tr(ir.enabled()?"ir_state."+ir.code():"off");
            float meter=ir!=null&&ir.enabled()&&Float.isFinite(ir.signal())?Math.max(0,Math.min(1,ir.signal())):-1;
            rows.add(new CrewCombatLine(tr("ir_hud",irKey,detail),ir!=null&&ir.enabled()&&ir.code()==IrCaptureRules.CAPTURED?GOOD:WAIT,meter));
        }
        if(list.tools().supports(CrewWeaponTools.ARM)) {
            if(arm!=null&&(arm.ship()!=s.shipId||arm.epoch()!=s.weaponEpoch))arm=null;
            rows.add(new CrewCombatLine(tr("arm_hud",armKey,tr(arm==null?"weapon_wait":"arm_state."+arm.state())),arm!=null&&arm.state()==1?GOOD:WAIT));
        }
        return List.copyOf(rows);
    }
}
