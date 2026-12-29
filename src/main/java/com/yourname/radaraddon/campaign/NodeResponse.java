package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.LaserPodRackScan;
import com.yourname.radaraddon.deadlystrike.DsHooks;
import com.yourname.radaraddon.deadlystrike.DsWeaponChannel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Per-save, server-thread NODE_LOST inbox. One rising edge per outage, independent of radar contact. */
public final class NodeResponse {
    private final Map<UUID, NodeSortie> flights = new HashMap<>();
    private final Map<Integer, CompoundTag> orders = new java.util.TreeMap<>();
    private static final int LIMIT = 256;
    private static final int TIMEOUT = 30 * AirRules.MINUTE;

    void sample(ServerLevel l, CampaignSavedData d) {
        flights.values().removeIf(s -> d.clock - s.seen > NodeSortie.KEEP);
        for (var p : l.players()) {
            long ship = CampaignIntel.playerShip(p);
            if (ship <= 0 || !p.isAlive() || p.isSpectator()) continue;
            var s = flights.get(p.getUUID());
            if (s == null) {
                if (flights.size() >= LIMIT) continue;
                flights.put(p.getUUID(), s = new NodeSortie());
            }
            boolean flying = CampaignIntel.airborne(l,p);
            int aa = 0, ground = 0;
            // Loaded hardpoints, not ammo rounds. Avoid rescanning a full shipyard every second in flight.
            if (s.ship != ship || !flying || s.landed >= 0 || s.aa+s.ground == 0 || d.clock % 100 == 1) {
                for (var slot : DsHooks.loadout(l,ship).slots) {
                    if (!slot.loaded || slot.smoke()) continue;
                    byte k=(byte)slot.rackKind;
                    if (slot.airToAir()) aa++;
                    else if (slot.channel == DsWeaponChannel.ORDINANCE || slot.agm() || slot.arm() ||
                            slot.pgm() || slot.torpedo() || slot.surfaceStrike() || slot.mineRail() ||
                            LaserPodRackScan.isBombKind(k) || LaserPodRackScan.isRocketKind(k) ||
                            LaserPodRackScan.isAgmKind(k) || LaserPodRackScan.isLineChargeKind(k) ||
                            k == LaserPodRackScan.KIND_FAR_ROCKET_GUIDED) ground++;
                }
            }
            s.sample(ship, d.clock, flying, aa, ground);
        }
    }

    void observe(CampaignSavedData d, CampaignNode n, UUID owner) {
        if (n == null || n.temporary || !CampaignPacCycle.manages(n) && !"RADAR".equals(n.type)) return;
        boolean lost = n.disabled || n.radarOffline || CampaignPacCycle.state(n) == CampaignPacCycle.DESTROYED;
        if (lost == n.lossSent) return;
        n.lossSent = lost;
        d.setDirty();
        if (!lost || CampaignPacTest.active(d) && (!d.pacTestAir || d.pacTestNode != n.id)) return;
        enqueue(d,n,owner!=null?owner:n.radarKiller,false);
        n.radarKiller=null;
    }

    /** Optional scripted air challenge. Same airspace, cooldown, airport stock and quota as a real outage. */
    public static boolean challenge(ServerPlayer player, int nodeId) {
        var l = player.serverLevel();
        var d = CampaignSavedData.get(l);
        var n = nodeId<0 ? AirCommand.local(d,CampaignIntel.playerPos(player)) : d.nodes.get(nodeId);
        if (!d.enabled || d.paused || n == null || !CampaignPacCycle.manages(n) || n.temporary ||
                CampaignPacTest.active(d) || d.air.protectedPlayer(d,player) || CampaignIntel.playerShip(player)<=0 ||
                !CampaignIntel.airborne(l,player) || !AirCommand.inside(d,n.zone,CampaignIntel.playerPos(player))) return false;
        return d.air.losses.enqueue(d,n,player.getUUID(),true);
    }

    private boolean enqueue(CampaignSavedData d, CampaignNode n, UUID owner, boolean forced) {
        if (n.id < 0 || n.id >= 16 || orders.containsKey(n.id)) return false;
        var order = new CompoundTag();
        order.putInt("node",n.id);
        order.putInt("zone",n.zone);
        order.putInt("wave",1);
        order.putLong("expires",d.clock+TIMEOUT);
        if (owner != null) {
            order.putUUID("pilot",owner);
            var s = flights.get(owner);
            if (forced || s != null && d.clock - s.seen <= NodeSortie.KEEP)
                order.putBoolean("air",forced || s.airCombat());
        }
        orders.put(n.id,order);
        d.setDirty();
        return true;
    }

    private static boolean eligible(ServerLevel l, CampaignSavedData d, CampaignNode n, ServerPlayer p) {
        return p != null && p.serverLevel() == l && !d.air.protectedPlayer(d,p) &&
                CampaignIntel.playerShip(p)>0 && CampaignIntel.airborne(l,p) &&
                AirCommand.inside(d,n.zone,CampaignIntel.playerPos(p));
    }

    void dispatch(ServerLevel l, CampaignSavedData d, CampaignCityData cd) {
        if (orders.isEmpty()) return;
        for (var it=orders.values().iterator(); it.hasNext();) {
            var o=it.next();
            var n=d.nodes.get(o.getInt("node"));
            if (n==null || n.zone!=o.getInt("zone") || d.clock>=o.getLong("expires")) {
                it.remove();d.setDirty();continue;
            }
            if (d.clock<o.getLong("next") || CampaignPacTest.active(d) && d.pacTestNode!=n.id) continue;
            ServerPlayer p=null;
            if (o.hasUUID("pilot")) {
                p=l.getServer().getPlayerList().getPlayer(o.getUUID("pilot"));
                if (!eligible(l,d,n,p)) continue;
            } else {
                double best=Double.MAX_VALUE;
                for (var candidate:l.players()) if (eligible(l,d,n,candidate)) {
                    double distance=CampaignIntel.playerPos(candidate).distanceToSqr(n.pos);
                    if (distance<best) { best=distance; p=candidate; }
                }
                if (p==null) continue;
                o.putUUID("pilot",p.getUUID());
                d.setDirty();
            }
            if (!o.contains("air")) {
                var s=flights.get(p.getUUID());
                o.putBoolean("air",s!=null && s.airCombat());
                d.setDirty();
            }
            int wave=o.getInt("wave");
            if (!d.air.scramble(l,d,cd,n,p,wave)) continue;
            int next=NodeSortie.next(wave,o.getBoolean("air"));
            if (next==0) it.remove();
            else {
                o.putInt("wave",next);
                o.putLong("next",d.clock+AirRules.MINUTE);
                o.putLong("expires",d.clock+TIMEOUT);
            }
            d.setDirty();
        }
    }

    void save(CompoundTag out) {
        var list=new ListTag();
        for (var o:orders.values()) list.add(o.copy());
        out.put("nodeLost",list);
        var samples=new ListTag();
        flights.forEach((id,s)->{
            var t=new CompoundTag();
            t.putUUID("id",id);t.putLong("ship",s.ship);t.putLong("seen",s.seen);
            t.putLong("landed",s.landed);t.putInt("aa",s.aa);t.putInt("ground",s.ground);
            samples.add(t);
        });
        out.put("sorties",samples);
    }

    void load(CompoundTag in) {
        orders.clear();flights.clear();
        for (var tag:in.getList("nodeLost",10)) {
            var t=(CompoundTag)tag;
            int node=t.getInt("node"), wave=t.getInt("wave");
            if (node>=0 && node<16 && wave>=1 && wave<=3) orders.put(node,t.copy());
        }
        for (var tag:in.getList("sorties",10)) {
            var t=(CompoundTag)tag;
            if (!t.hasUUID("id") || flights.size()>=LIMIT) continue;
            var s=new NodeSortie();
            s.ship=t.getLong("ship");s.seen=t.getLong("seen");s.landed=t.getLong("landed");
            s.aa=t.getInt("aa");s.ground=t.getInt("ground");
            flights.put(t.getUUID("id"),s);
        }
    }
}
