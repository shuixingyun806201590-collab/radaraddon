package com.yourname.radaraddon.campaign;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Node threat warnings for the client HUD (bitmask per {@link CampaignThreatPacket}).
 * Zone codes fire once on entry (re-armed after {@link #REARM_TICKS} outside); DET refreshes while a
 * campaign sensor keeps detecting the player. Only public node positions, the player's own intel, or
 * an enemy actively engaging the player feed a warning — never an undetected unit's position.
 */
@Mod.EventBusSubscriber(modid = "radaraddon")
public final class CampaignThreats {
    /** LCK: a node fire-control radar has locked your vehicle (shown before any launch, also on vehicles without RWR gear). */
    /** HEL: an enemy attack helicopter is engaging your vessel (user 10-19). Bit 8: the packet mask is a short since campaign protocol 6. */
    public static final int DET = 0, PAC = 1, RDR = 2, FTR = 3, BMR = 4, NAV = 5, ASM = 6, LCK = 7, HEL = 8, CODES = 9;
    static final int PERIOD = 10, REARM_TICKS = 200, DET_HOLD = 40, INTEL_FRESH = 100;
    static final double BOMBER_RANGE = 3000, SHIP_RANGE = 5000;
    private static final Map<UUID, CampaignThreatMemory> MEMORY = new HashMap<>();

    private CampaignThreats() {}

    /** Called by {@link CampaignIntel#enemySees} when a campaign radar really sees the player. */
    public static void detected(ServerPlayer p, long gameTime) {
        MEMORY.computeIfAbsent(p.getUUID(), k -> new CampaignThreatMemory()).detectedAt = gameTime;
    }

    /** Called by CampaignBases.lock every node tick while a fire-control lock is held on this player's vehicle. */
    public static void locked(ServerPlayer p, long gameTime) {
        MEMORY.computeIfAbsent(p.getUUID(), k -> new CampaignThreatMemory()).lockedAt = gameTime;
    }

    static void tick(ServerLevel l, CampaignSavedData d) {
        long now = l.getGameTime();
        if (now % PERIOD != 0) return;
        double radarRange = d.config.get("threat_radar"), pacRange = d.config.get("threat_pac");
        for (ServerPlayer p : l.players()) {
            // Exempt players (creative without engage_creative, spectators) are never engaged, so they get no warnings either.
            if (CampaignIntel.exempt(d, p) || p instanceof net.minecraftforge.common.util.FakePlayer) continue;
            CampaignThreatMemory m = MEMORY.computeIfAbsent(p.getUUID(), k -> new CampaignThreatMemory());
            // Everyone gets warnings (on foot too); ASM only matters to someone aboard a surface vessel.
            int inside = zones(d, p, CampaignIntel.playerPos(p), radarRange, pacRange,
                    CampaignIntel.playerShip(p) != 0 && !CampaignIntel.airborne(l, p), d.config.get("asm_range"));
            int mask = (now - m.detectedAt <= DET_HOLD ? 1 << DET : 0) | (now - m.lockedAt <= DET_HOLD ? 1 << LCK : 0);
            for (int code = PAC; code < CODES; code++) {
                if (code == LCK || (inside & (1 << code)) == 0) continue;
                if (now - m.lastInside[code] > REARM_TICKS) mask |= 1 << code;
                m.lastInside[code] = now;
            }
            if (mask != 0) { CampaignNetwork.sendThreats(p, new CampaignThreatPacket((short) mask)); m.lastMask = mask; m.lastSentAt = now; }
        }
    }

    private static int zones(CampaignSavedData d, ServerPlayer p, Vec3 pos, double radarRange, double pacRange, boolean surface, double asmRange) {
        int bits = 0;
        for (CampaignNode n : d.nodes.values()) {
            if (n.disabled) continue;
            CampaignUnit radar = CampaignRuntime.component(d, n, CampaignKind.RADAR);
            if (radar == null || !radar.alive()) continue;   // no radar: the node cannot see or guide
            if (radar.radiating && radar.pos.distanceToSqr(pos) <= radarRange * radarRange) bits |= 1 << RDR;
            for (CampaignKind k : new CampaignKind[]{CampaignKind.PAC2, CampaignKind.PAC3}) {
                CampaignUnit u = CampaignRuntime.component(d, n, k);
                if ((!CampaignPacCycle.manages(n)||CampaignPacCycle.state(n)==CampaignPacCycle.READY) && u != null && u.alive() && u.ammo>0 && u.pos.distanceToSqr(pos) <= pacRange * pacRange) bits |= 1 << PAC;
            }
            // ASM: coastal battery with a live launcher, radar on, and the player on the water/ground (aircraft never trigger it)
            if (surface && n.coastal() && radar.radiating) for (CampaignUnit u : d.units.values())
                if (u.node == n.id && u.kind == CampaignKind.ASM && u.alive() && u.pos.distanceToSqr(pos) <= asmRange * asmRange) { bits |= 1 << ASM; break; }
        }
        Map<Long, CompoundTag> known = d.intel.get(p.getUUID());
        for (CampaignUnit u : d.units.values()) {
            if (!u.alive() || !u.kind.mobile()) continue;
            if (u.kind == CampaignKind.FIGHTER || u.kind == CampaignKind.HELI) {
                if (p.getUUID().equals(u.hostile) && (u.task.equals("ENGAGE") || u.task.equals("REINFORCE"))) bits |= 1 << (u.kind == CampaignKind.HELI ? HEL : FTR);
                continue;
            }
            CompoundTag seen = known == null ? null : known.get(u.contact);
            if (seen == null || seen.getBoolean("destroyed") || d.clock - seen.getLong("seen") > INTEL_FRESH) continue;
            double r = u.kind == CampaignKind.BOMBER ? BOMBER_RANGE : SHIP_RANGE;
            if (u.pos.distanceToSqr(pos) <= r * r) bits |= 1 << (u.kind == CampaignKind.BOMBER ? BMR : NAV);
        }
        return bits;
    }

    /** /campaign debug: last HUD mask sent to this player and its age in ticks (-1 = never). */
    public static String lastSent(ServerPlayer p, long now) {
        CampaignThreatMemory m = MEMORY.get(p.getUUID());
        if (m == null || m.lastSentAt < 0) return "从未发送";
        String[] names = {"DET", "PAC", "RDR", "FTR", "BMR", "NAV", "ASM", "LCK", "HEL"};
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < names.length; i++) if ((m.lastMask & (1 << i)) != 0) b.append(names[i]).append(' ');
        return b.toString().trim() + "（" + (now - m.lastSentAt) / 20 + " 秒前）";
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent e) { MEMORY.remove(e.getEntity().getUUID()); CampaignPlayerShip.forget(e.getEntity().getUUID()); }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent e) { MEMORY.clear(); }
}
