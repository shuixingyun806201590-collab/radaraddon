package com.yourname.radaraddon.eventplatform;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

/** Synthetic opposing roster entry for the isolated single-client redeployment check. */
public final class EventScoreProbe {
    private static final UUID OPPONENT=UUID.randomUUID();
    private EventScoreProbe() {}

    public static boolean hit(ServerPlayer pilot) {
        var d=EventPlatform.data(pilot.server);
        var m=new EventMember(OPPONENT,d.round,"蓝方测试员",new CompoundTag());
        d.members.put(OPPONENT,m);
        var pilotId=pilot.getUUID();
        m.team="red";
        EventMatch.hit(pilot.server,pilotId,OPPONENT,"空战");
        boolean ignored=d.member(pilotId).attacker==null;
        m.team="blue";
        EventMatch.hit(pilot.server,pilotId,OPPONENT,"空战");
        return ignored && OPPONENT.equals(d.member(pilotId).attacker);
    }

    public static boolean credited(ServerPlayer pilot) {
        var d=EventPlatform.data(pilot.server);
        var m=d.members.remove(OPPONENT);
        return m!=null && m.kills==1 && d.rscore==0 && d.bscore==1 && d.member(pilot.getUUID()).deaths==1;
    }
}
