package com.yourname.radaraddon.crew;

import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * CREW-P1: what counts as crew. Ours ({@link CrewMember}) always; TAOV's crew NPC only when the TAOV bridge installed itself
 * ({@link CrewTaovBridge}, the one class that imports TAOV) and handed in its predicate. No TAOV class is referenced here, so
 * nothing TAOV loads without TAOV (card 9c). Top-level.
 */
public final class CrewKinds {
    private CrewKinds() {}

    @Nullable private static volatile Predicate<Entity> taov;

    static void setTaov(@Nullable Predicate<Entity> p) {
        taov = p;
    }

    public static boolean isTaovCrew(@Nullable Entity e) {
        Predicate<Entity> p = taov;
        return e != null && p != null && p.test(e);
    }

    public static boolean isCrew(@Nullable Entity e) {
        return e instanceof CrewMember || isTaovCrew(e);
    }
}
