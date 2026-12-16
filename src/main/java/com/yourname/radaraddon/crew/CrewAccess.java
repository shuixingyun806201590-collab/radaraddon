package com.yourname.radaraddon.crew;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Camera and delegated panel control are separate, revocable ride-scoped capabilities. */
record CrewAccess(UUID car, UUID guest, UUID host, long cell, boolean panel) {
    static final Set<CrewAccess> requests = new LinkedHashSet<>(), grants = new HashSet<>();
    static final Map<CrewAccess,Integer> held = new HashMap<>();
    boolean involves(UUID id) { return guest.equals(id) || host.equals(id); }
    boolean valid(MinecraftServer server) {
        ServerPlayer a=server.getPlayerList().getPlayer(guest), b=server.getPlayerList().getPlayer(host);
        if (a==null || b==null || !a.isAlive() || !b.isAlive() || a.level()!=b.level()
                || !(a.getVehicle() instanceof CrewSeatEntity s) || s.seatPos()==null
                || s.seatRole()!=CrewSeatAssign.ROLE_COMMANDER || !(b.getVehicle() instanceof CrewSeatEntity t)
                || t.seatPos()==null || t.seatPos().asLong()!=cell) return false;
        CrewVehicle v=CrewFleet.at(a.serverLevel(),s.seatPos());
        return v!=null && v.id.equals(car) && v.member(guest) && v.member(host) && CrewFleet.at(a.serverLevel(),t.seatPos())==v;
    }
    static void forget(java.util.function.Predicate<CrewAccess> test) {
        requests.removeIf(test); grants.removeIf(test); held.keySet().removeIf(test);
    }
    static void tick(MinecraftServer server) {
        forget(a -> !a.valid(server));
        held.values().removeIf(until->until < server.getTickCount());
    }
    boolean ask(ServerPlayer p) {
        if (!guest.equals(p.getUUID()) || !valid(p.server)) return false;
        if (!grants.contains(this) && requests.add(this))
            CrewFleet.message(p.server.getPlayerList().getPlayer(host),p.getScoreboardName()+" 申请"+(panel?"面板":"镜头")+"控制，打开车辆管理处理");
        return true;
    }
    boolean reply(ServerPlayer p, boolean allow) {
        if (!host.equals(p.getUUID()) || !valid(p.server)) return false;
        if (allow) return requests.remove(this) && grants.add(this);
        requests.remove(this); held.remove(this); grants.remove(this); return true;
    }
    boolean hold(ServerPlayer p) {
        if (!guest.equals(p.getUUID()) || !grants.contains(this) || !valid(p.server)) return false;
        if (held.keySet().stream().anyMatch(x->x.cell==cell && x.panel==panel && !equals(x))) return false;
        held.put(this,p.server.getTickCount()+10);
        return true;
    }
}
