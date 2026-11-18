package com.yourname.radaraddon.crew;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P3S (card 3.1, review L4'): each seated player's gun sight state on the server - the optics last sent to him (for
 * which ship) and whether he traverses by hand. Cleared by P3's four exits, each once: off a loaded ship's crew seat (got off /
 * died / other dimension / logged out / chunk unloaded: {@link #retain} / {@link #forget}), ship deleted / pooled
 * ({@link #shipGone}), server stopping ({@link #clear}), the gun's back end changed (mount broken / disassembled:
 * {@link #backendChanged}). Nothing here holds the gun scope: the crew never occupies it (review B1, (b')). Server thread.
 * Pure (no Minecraft). Top-level.
 */
public final class CrewGunSightBook {
    /** The ship each player sits on (as last seen here). */
    private final Map<UUID, Long> ship = new HashMap<>();
    private final Map<UUID, Long> sentShip = new HashMap<>();
    private final Map<UUID, CrewGunOptics> sent = new HashMap<>();
    private final Map<UUID, Boolean> manual = new HashMap<>();

    /** Must {@code o} (this ship's optics now) be sent to the player: never sent, another ship, or changed. */
    public boolean needsSend(UUID p, long shipId, CrewGunOptics o) {
        Long s = sentShip.get(p);
        return s == null || s != shipId || !java.util.Objects.equals(sent.get(p), o);
    }

    public void sent(UUID p, long shipId, CrewGunOptics o) {
        ship.put(p, shipId);
        sentShip.put(p, shipId);
        sent.put(p, o);
    }

    /** The player's sight just opened (card 3.2: optics are sent when the sight opens): send them again. */
    public void opened(UUID p) {
        sentShip.remove(p);
        sent.remove(p);
    }

    /** The player's traverse mode this tick (from his intent); true when it changed (logged once). */
    public boolean manual(UUID p, long shipId, boolean m) {
        Long on = ship.put(p, shipId);
        Boolean was = manual.put(p, m);
        if (on != null && on != shipId) was = null;                // another vehicle: a new sight
        return (was != null && was) != m;
    }

    public boolean manual(UUID p) {
        return Boolean.TRUE.equals(manual.get(p));
    }

    /** Anything kept for the player. */
    public boolean has(UUID p) {
        return ship.containsKey(p) || sentShip.containsKey(p) || sent.containsKey(p) || manual.containsKey(p);
    }

    /** Exit 1: only players still in a crew seat on a loaded ship keep their state; how many were dropped. */
    public int retain(Collection<UUID> seated) {
        Set<UUID> gone = new HashSet<>(players());
        gone.removeAll(seated);
        for (UUID p : gone) drop(p);
        return gone.size();
    }

    /** Exit 1 (logged out / changed dimension): 1 when the player had state. */
    public int forget(UUID p) {
        boolean had = has(p);
        drop(p);
        return had ? 1 : 0;
    }

    /** Exit 2: the ship was deleted / pooled - everyone's state for it. */
    public int shipGone(long shipId) {
        return dropShip(shipId);
    }

    /** Exit 4: the ship's gun back end changed (mount broken / disassembled) - its players get the new optics next tick. */
    public int backendChanged(long shipId) {
        return dropShip(shipId);
    }

    /** Exit 3: server stopping. */
    public int clear() {
        int n = players().size();
        ship.clear();
        sentShip.clear();
        sent.clear();
        manual.clear();
        return n;
    }

    private int dropShip(long shipId) {
        Set<UUID> on = new HashSet<>();
        for (Map.Entry<UUID, Long> e : ship.entrySet()) if (e.getValue() == shipId) on.add(e.getKey());
        for (UUID p : on) drop(p);
        return on.size();
    }

    private Set<UUID> players() {
        Set<UUID> all = new HashSet<>(ship.keySet());
        all.addAll(sentShip.keySet());
        all.addAll(sent.keySet());
        all.addAll(manual.keySet());
        return all;
    }

    private void drop(UUID p) {
        ship.remove(p);
        sentShip.remove(p);
        sent.remove(p);
        manual.remove(p);
    }
}
