package com.yourname.radaraddon.bench;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * FIGHT 阶段计数。SETTLE 期间忽略。同一船只记一次损失。
 * kind/reason 用字符串，避免纯类依赖 combat 包。
 */
public final class BenchTally {
    private boolean fighting;
    private final Map<Long, String> teamOf = new HashMap<>();
    private final Set<Long> lost = new HashSet<>();
    private int blueKills;
    private int redKills;
    private int blueLosses;
    private int redLosses;
    private int blueCoopKills;
    private int redCoopKills;
    private final Map<Long, Set<Long>> damagers = new HashMap<>();
    private int unattributedKills;
    private int removedOther;
    private double blueDmgMass;
    private double redDmgMass;
    private double blueDmgBlocks;
    private double redDmgBlocks;
    private double friendlyDmgMass;
    private double unattributedDmgMass;
    // W3：FIGHT 内拍数，由 BenchRunner 每拍写入；各队第一次受伤 / 第一次损失的拍数。
    private int fightTick;
    private final Map<String, Integer> firstDamageTick = new HashMap<>();
    private final Map<String, Integer> firstLossTick = new HashMap<>();

    public void bind(long shipId, String team) {
        if (shipId <= 0L || team == null) return;
        teamOf.put(shipId, team);
    }

    public void setFighting(boolean on) {
        this.fighting = on;
    }

    public boolean fighting() {
        return fighting;
    }

    /** W3：FIGHT 内当前拍数（只用于记"第一次"的时刻，不影响 EW-11 计分）。 */
    public void setFightTick(int tick) {
        this.fightTick = tick;
    }

    /** W3：该队第一次受伤（任何攻击方、任何 kind、amount≠0）的 FIGHT 内拍数；没有为 -1。 */
    public int firstDamageTick(String team) {
        Integer t = firstDamageTick.get(team);
        return t == null ? -1 : t;
    }

    /** W3：该队第一次损失（计入 blueLosses/redLosses 的那次）的 FIGHT 内拍数；没有为 -1。 */
    public int firstLossTick(String team) {
        Integer t = firstLossTick.get(team);
        return t == null ? -1 : t;
    }

    public String teamOf(long shipId) {
        return teamOf.get(shipId);
    }

    public Set<Long> ships() {
        return Set.copyOf(teamOf.keySet());
    }

    public void noteDamage(long targetShipId, long attackerShipId, String kind, double amount) {
        if (!fighting || amount == 0.0) return;
        String targetTeam = teamOf.get(targetShipId);
        if (targetTeam == null) return;
        firstDamageTick.putIfAbsent(targetTeam, fightTick);
        String atkTeam = teamOf.get(attackerShipId);
        boolean mass = kind == null || "MASS_FRACTION".equals(kind) || kind.isEmpty();
        boolean blocks = "BLOCKS".equals(kind);
        if (atkTeam == null) {
            if (mass) unattributedDmgMass += amount;
            return;
        }
        if (atkTeam.equals(targetTeam)) {
            if (mass) friendlyDmgMass += amount;
            return;
        }
        noteDamager(targetShipId, attackerShipId);
        if ("blue".equals(atkTeam)) {
            if (mass) blueDmgMass += amount;
            else if (blocks) blueDmgBlocks += amount;
        } else if ("red".equals(atkTeam)) {
            if (mass) redDmgMass += amount;
            else if (blocks) redDmgBlocks += amount;
        }
    }

    public void noteLost(long targetShipId, long attackerShipId, String reason) {
        if (!fighting) return;
        String targetTeam = teamOf.get(targetShipId);
        if (targetTeam == null) return;
        if (!lost.add(targetShipId)) return;
        if ("DELETED_BY_SHIPYARD".equals(reason)) {
            removedOther++;
            return;
        }
        if ("blue".equals(targetTeam)) blueLosses++;
        else if ("red".equals(targetTeam)) redLosses++;
        firstLossTick.putIfAbsent(targetTeam, fightTick);
        String atkTeam = teamOf.get(attackerShipId);
        if (atkTeam == null) {
            unattributedKills++;
            return;
        }
        noteDamager(targetShipId, attackerShipId);
        if ("blue".equals(atkTeam) && "red".equals(targetTeam)) {
            blueKills++;
            if (teamDamagers(targetShipId, "blue") >= 2) blueCoopKills++;
        } else if ("red".equals(atkTeam) && "blue".equals(targetTeam)) {
            redKills++;
            if (teamDamagers(targetShipId, "red") >= 2) redCoopKills++;
        }
    }

    /**
     * Census death (coords gone / underground / flung to origin): same ship once, loss + opposing kill.
     * Returns true when this call booked the loss. ShipLostEvent / SINK that already booked it is a no-op.
     */
    public boolean noteCensusLost(long targetShipId) {
        if (!fighting) return false;
        String targetTeam = teamOf.get(targetShipId);
        if (targetTeam == null) return false;
        if (!lost.add(targetShipId)) return false;
        if ("blue".equals(targetTeam)) {
            blueLosses++;
            redKills++;
            if (teamDamagers(targetShipId, "red") >= 2) redCoopKills++;
        } else if ("red".equals(targetTeam)) {
            redLosses++;
            blueKills++;
            if (teamDamagers(targetShipId, "blue") >= 2) blueCoopKills++;
        } else {
            lost.remove(targetShipId);
            return false;
        }
        firstLossTick.putIfAbsent(targetTeam, fightTick);
        return true;
    }

    private void noteDamager(long targetShipId, long attackerShipId) {
        if (attackerShipId <= 0L) return;
        Long key = Long.valueOf(targetShipId);
        Set<Long> set = damagers.get(key);
        if (set == null) {
            set = new HashSet<>();
            damagers.put(key, set);
        }
        set.add(Long.valueOf(attackerShipId));
    }

    private int teamDamagers(long targetShipId, String team) {
        Set<Long> set = damagers.get(Long.valueOf(targetShipId));
        if (set == null || team == null) return 0;
        int n = 0;
        for (Long id : set) {
            if (team.equals(teamOf.get(id))) n++;
        }
        return n;
    }

    public int coopKills(String team) {
        if ("blue".equals(team)) return blueCoopKills;
        if ("red".equals(team)) return redCoopKills;
        return 0;
    }

    public int blueKills() { return blueKills; }
    public int redKills() { return redKills; }
    public int blueLosses() { return blueLosses; }
    public int redLosses() { return redLosses; }
    public int unattributedKills() { return unattributedKills; }
    public int removedOther() { return removedOther; }
    public double blueDmgMass() { return blueDmgMass; }
    public double redDmgMass() { return redDmgMass; }
    public double blueDmgBlocks() { return blueDmgBlocks; }
    public double redDmgBlocks() { return redDmgBlocks; }
    public double friendlyDmgMass() { return friendlyDmgMass; }
    public double unattributedDmgMass() { return unattributedDmgMass; }
}
