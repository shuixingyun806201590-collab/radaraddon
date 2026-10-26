package com.yourname.radaraddon.ecs2;

/** What the console does with its CIWS this scan. */
public enum EcsGunPolicy {
    /** No ECS control: every gun runs its own local search. */
    RELEASE,
    /** Planner gun targets go to the guns; the rest stay local. */
    DISPATCH,
    /** Doctrine weapons hold: guns are occupied and silent. */
    HOLD
}
