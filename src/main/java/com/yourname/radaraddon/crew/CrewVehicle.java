package com.yourname.radaraddon.crew;

import java.util.*;

/** Identity belongs to the assembled vehicle, never to a template, name, or cloned seat NBT. */
public final class CrewVehicle {
    final UUID id;
    UUID owner, anchor;
    final Set<UUID> members = new LinkedHashSet<>(), officers = new LinkedHashSet<>(),
            invited = new LinkedHashSet<>(), paired = new LinkedHashSet<>(), stoodDown = new LinkedHashSet<>();
    final Map<UUID, UUID> recruits = new LinkedHashMap<>();
    final Map<UUID, String> names = new HashMap<>();
    final Map<String, Integer> options = new LinkedHashMap<>();
    boolean rides = true, commissioned;

    CrewVehicle(UUID id, UUID owner) { this.id = id; this.owner = owner; }
    boolean member(UUID who) { return owner.equals(who) || members.contains(who); }
    boolean manages(UUID who) { return owner.equals(who) || officers.contains(who); }
    boolean invite(UUID actor, UUID who) {
        return manages(actor) && !member(who) && invited.add(who);
    }
    boolean accept(UUID who) { return invited.remove(who) && members.add(who); }
    boolean rank(UUID actor, UUID who) {
        if (!owner.equals(actor) || !members.contains(who)) return false;
        if (!officers.remove(who)) officers.add(who);
        return true;
    }
    boolean remove(UUID actor, UUID who) {
        if (!manages(actor) || manages(who)) return false;
        return members.remove(who) || invited.remove(who);
    }
    boolean enlist(UUID actor, UUID npc, UUID recruiter) {
        if (!member(actor) || !actor.equals(recruiter) || recruits.putIfAbsent(npc, recruiter) != null) return false;
        commissioned = true;
        return true;
    }
    boolean release(UUID actor, UUID npc) {
        if (!(manages(actor) || actor.equals(recruits.get(npc))) || recruits.remove(npc)==null) return false;
        stoodDown.remove(npc);
        names.remove(npc);
        return true;
    }
    void transfer(UUID to) {
        owner = to;
        members.clear(); invited.clear(); officers.clear(); recruits.clear(); stoodDown.clear(); names.clear(); paired.clear();
        commissioned = false;
    }
}
