package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (code review r1 M2): what {@link CrewLoadStep} needs from the vehicle's storage and the breech, over items of type
 * {@code T} (an ItemStack in the game, a stand-in on the GV bench). Identity matters: {@link #insert} handing back the very
 * same instance means "refused". Server thread. Top-level.
 */
public interface CrewLoadOps<T> {
    /** CrewAmmoRules.BORE_* of the breech now. */
    int bore();

    /** {ap, he, carts} aboard now. */
    int[] counts();

    /** A copy of one item of this kind aboard (nothing taken), null if none. */
    T peek(int kind);

    /** One item of this kind taken out of storage, null if none. */
    T take(int kind);

    /** Through the breech; {@code simulate} = CBC's dry run. Returns what CBC hands back (the same instance when refused). */
    T insert(T item, boolean simulate);

    boolean empty(T item);

    /** The two are the same round (same item kind). */
    boolean sameKind(T a, T b);

    T copy(T item);

    /** Back into storage, else dropped at the gun: never lost, never made up. */
    void keep(T item);
}
