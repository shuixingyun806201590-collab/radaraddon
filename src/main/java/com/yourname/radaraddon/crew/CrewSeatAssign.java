package com.yourname.radaraddon.crew;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * CREW-P1: who sits where when a group boards one vehicle (our crew and TAOV crew go through the same call, card 9d). Pure.
 * Seats in order driver -> gunner -> commander -> other, same role by block coordinates; each free seat takes the nearest crew
 * member not yet given a seat. A seat with a live reservation is skipped (its holder keeps it if the holder is in this group);
 * an expired reservation is free again. One crew member never gets two seats.
 */
public final class CrewSeatAssign {
    private CrewSeatAssign() {}

    public static final int ROLE_DRIVER = 0, ROLE_GUNNER = 1, ROLE_COMMANDER = 2, ROLE_OTHER = 3;

    /** A seat as the assigner sees it. pos = world point (for distance); block = block coordinates (for ordering). */
    public record Seat(int role, int bx, int by, int bz, double[] pos, boolean occupied, UUID reservedBy, long reservedUntil) {}

    /** A crew member: id and world position. */
    public record Crew(UUID id, double[] pos) {}

    /** Result: seat index in the input list -> crew id. */
    public record Pick(int seat, UUID crew) {}

    public static boolean reservationLive(Seat s, long now) {
        return s.reservedBy() != null && s.reservedUntil() > now;
    }

    public static List<Pick> assign(List<Seat> seats, List<Crew> crew, long now) {
        List<Pick> out = new ArrayList<>();
        if (seats == null || crew == null || seats.isEmpty() || crew.isEmpty()) return out;
        Integer[] order = new Integer[seats.size()];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, Comparator.<Integer>comparingInt(i -> roleRank(seats.get(i).role()))
                .thenComparingInt(i -> seats.get(i).bx()).thenComparingInt(i -> seats.get(i).by()).thenComparingInt(i -> seats.get(i).bz()));
        Set<UUID> given = new HashSet<>();
        Set<UUID> inGroup = new HashSet<>();
        for (Crew c : crew) inGroup.add(c.id());
        // a live reservation held by someone in this group stays theirs (they are already walking there)
        for (int i : order) {
            Seat s = seats.get(i);
            if (!s.occupied() && reservationLive(s, now) && inGroup.contains(s.reservedBy()) && !given.contains(s.reservedBy())) {
                given.add(s.reservedBy());
                out.add(new Pick(i, s.reservedBy()));
            }
        }
        for (int i : order) {
            Seat s = seats.get(i);
            if (s.occupied() || reservationLive(s, now)) continue;
            Crew best = null;
            double bestD = Double.POSITIVE_INFINITY;
            for (Crew c : crew) {
                if (given.contains(c.id())) continue;
                double d = (s.pos() != null && c.pos() != null) ? CrewRules.dist(s.pos(), c.pos()) : Double.MAX_VALUE;
                if (d < bestD || (d == bestD && best != null && c.id().compareTo(best.id()) < 0)) {
                    best = c;
                    bestD = d;
                }
            }
            if (best == null) break;
            given.add(best.id());
            out.add(new Pick(i, best.id()));
        }
        return out;
    }

    private static int roleRank(int role) {
        return role >= ROLE_DRIVER && role <= ROLE_COMMANDER ? role : ROLE_OTHER;
    }
}
