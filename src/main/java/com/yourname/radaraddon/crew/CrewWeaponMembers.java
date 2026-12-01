package com.yourname.radaraddon.crew;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;
import static com.yourname.radaraddon.crew.CrewWeaponMember.*;

/** Server-authoritative per-member controls. No call here fires or takes over a weapon. */
final class CrewWeaponMembers {
    private CrewWeaponMembers() {}
    static void handle(ServerPlayer p,CrewGunSession s,CrewWeaponMemberPacket request,boolean control) {
        var members=s.weapons.boundMounts(s.backend);
        if(control && request.action()!=CrewWeaponMemberPacket.QUERY) {
            var member=members.stream().filter(m->m.id().equals(request.id())).findFirst().orElse(null);
            if(member!=null) {
                var b=member.backend();
                if(b.present(s.level,s.ship) && b.owner(s.level,s.ship)<=CrewGunRules.OWNER_AI && !b.firePending(s.level,s.ship)) {
                    var mount=b.optical(s.level,s.ship);
                    if(mount!=null && request.action()==CrewWeaponMemberPacket.IR && mount.ir())
                        CrewIrService.toggle(p,request.ship(),request.epoch(),mount);
                    else if(mount!=null && mount.arm() && (request.action()==CrewWeaponMemberPacket.ARM_CYCLE || request.action()==CrewWeaponMemberPacket.ARM_CLEAR))
                        CrewArmService.action(p,request.ship(),request.epoch(),mount,request.action()==CrewWeaponMemberPacket.ARM_CYCLE?CrewArmActionPacket.CYCLE:CrewArmActionPacket.CLEAR,false);
                }
            }
        }
        int page=CrewWeaponMemberPagePacket.page(request.page(),members.size()),start=page*CrewWeaponMemberPagePacket.PAGE_SIZE;
        var entries=new ArrayList<CrewWeaponMember>();
        int[] sharedRounds=null;
        for(int i=start;i<Math.min((long)start+CrewWeaponMemberPagePacket.PAGE_SIZE,members.size());i++) {
            var m=members.get(i);var b=m.backend();boolean present=b.present(s.level,s.ship);
            var read=present?b.readout(s.level,s.ship):CrewGunReadout.NONE;
            boolean pending=present&&b.firePending(s.level,s.ship);int flags=present?PRESENT:0;
            if(read.ready()&&!pending)flags|=READY;if(read.loaded())flags|=LOADED;if(pending)flags|=PENDING;
            if(present&&b.simpleAmmo(s.level,s.ship))flags|=SIMPLE;
            if(present&&b.supportsAmmoSelection(s.level,s.ship)&&b.ammoLocked(s.level,s.ship))flags|=AMMO_LOCKED;
            if(present&&control&&!pending&&b.owner(s.level,s.ship)<=CrewGunRules.OWNER_AI)flags|=CONTROL;
            int[] rounds=present?b.rounds(s.level,s.ship,s.level.getGameTime()):null;
            if(present&&rounds==null) {
                if(sharedRounds==null)sharedRounds=CrewAmmoStore.counts(s.level,s.ship,s.level.getGameTime(),true);
                rounds=sharedRounds;flags|=SHARED;
            }
            if(rounds!=null&&rounds.length>=3)flags|=ROUNDS;
            var sensor=CrewWeaponSensorState.EMPTY;var mount=present?b.optical(s.level,s.ship):null;
            if(mount!=null) {
                if(mount.ir())sensor=CrewIrService.indication(s.level,mount.position());
                else if(mount.arm())sensor=CrewArmService.indication(s.level,mount.position());
            }
            entries.add(new CrewWeaponMember(m.id(),m.name(),flags,!present?CrewGunRules.R_NO_GUN:pending?CrewGunRules.R_RELOADING:read.reason(),
                (flags&ROUNDS)!=0?rounds[0]:0,(flags&ROUNDS)!=0?rounds[1]:0,(flags&ROUNDS)!=0?rounds[2]:0,sensor));
        }
        CrewNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(()->p),new CrewWeaponMemberPagePacket(request.ship(),s.weaponEpoch,members.size(),page,entries));
    }
}
