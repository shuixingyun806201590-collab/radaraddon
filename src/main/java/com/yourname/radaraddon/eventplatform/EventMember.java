package com.yourname.radaraddon.eventplatform;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/** One recoverable entry per player, including participants offline at match end. */
final class EventMember {
    final UUID id;
    final long round;
    final CompoundTag original;
    String name, team = "";
    int kills, deaths;
    long damagedAt = -1;
    UUID attacker;
    String cause = "";
    int countdown;
    long requestedAt=-1;
    boolean waitingRespawn;

    EventMember(UUID id, long round, String name, CompoundTag original) {
        this.id=id;
        this.round=round;
        this.name=name;
        this.original=original;
    }

    boolean participating(long current) { return round==current && EventRules.side(team); }

    void resetHit() {
        damagedAt=-1;
        attacker=null;
        cause="";
        countdown=0;
        requestedAt=-1;
    }

    CompoundTag view() {
        CompoundTag t = new CompoundTag();
        t.putString("name",name);
        t.putString("team",team);
        t.putInt("kills",kills);
        t.putInt("deaths",deaths);
        return t;
    }

    CompoundTag save() {
        var tag=view();
        tag.putUUID("id",id);
        tag.putLong("round",round);
        tag.put("original",original.copy());
        tag.putBoolean("waiting",waitingRespawn);
        if (attacker!=null) {
            tag.putUUID("attacker",attacker);
            tag.putLong("hit",damagedAt);
            tag.putString("cause",cause);
        }
        return tag;
    }

    static EventMember read(CompoundTag tag) {
        if (!tag.hasUUID("id") || !tag.contains("original",10)) return null;
        var player=new EventMember(tag.getUUID("id"),tag.getLong("round"),tag.getString("name"),tag.getCompound("original"));
        String team=tag.getString("team");
        if (EventRules.side(team)) player.team=team;
        player.kills=tag.getInt("kills");
        player.deaths=tag.getInt("deaths");
        player.waitingRespawn=tag.getBoolean("waiting");
        if (tag.hasUUID("attacker")) {
            player.attacker=tag.getUUID("attacker");
            player.damagedAt=tag.getLong("hit");
            player.cause=tag.getString("cause");
        }
        return player;
    }
}
