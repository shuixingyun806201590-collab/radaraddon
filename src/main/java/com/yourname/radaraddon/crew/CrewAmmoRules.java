package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1; TK-018 #17; card review 8.2 H5 / H6, 8.3 M1): the vehicle's real rounds through the QF breech, pure.
 * <ul>
 *   <li>{@link #pick}: the breech wants a shot first, then a full cartridge (GroundGunnery.reload asks for {@code cartridge} once
 *       the shot is in). A shot goes in only with a full cartridge also aboard (M1: never a shot stuck in the bore waiting);
 *       only the chosen kind (H6 / Q8a: HE chosen and none left → nothing loads, the player switches with R; never an AP shot in
 *       its place, never anything made up);</li>
 *   <li>{@link #accepted}: CBC took the item only when the bore state moved the way that item moves it (EMPTY → SHOT for a shot,
 *       SHOT → READY for a cartridge) - not "the stack handed back is another one" (a cancelled load or a shrunk stack would
 *       otherwise eat or duplicate a real round, H5). Bore states: GroundTurretPort.BORE_* (0 empty, 1 shot, 2 ready).</li>
 * </ul>
 * Top-level.
 */
public final class CrewAmmoRules {
    private CrewAmmoRules() {}

    public static final int NONE = 0, AP = 1, HE = 2, CARTRIDGE = 3;
    /** GroundTurretPort bore states (copied: crew/ does not import the ground AI). */
    public static final int BORE_EMPTY = 0, BORE_SHOT = 1, BORE_READY = 2;

    /** The item kind to take for this insert, or NONE when the vehicle has none to give. */
    public static int pick(boolean cartridge, boolean he, int ap, int heCount, int carts) {
        if (cartridge) return carts > 0 ? CARTRIDGE : NONE;
        if (carts <= 0) return NONE;                                   // a shot only with its cartridge aboard
        if (he) return heCount > 0 ? HE : NONE;
        return ap > 0 ? AP : NONE;
    }

    /** The bore state an insert of this item starts from. */
    public static int needs(boolean cartridge) {
        return cartridge ? BORE_SHOT : BORE_EMPTY;
    }

    /** CBC really took the item: the bore moved from {@link #needs} to the next state. */
    public static boolean accepted(int before, int after, boolean cartridge) {
        return cartridge ? before == BORE_SHOT && after == BORE_READY : before == BORE_EMPTY && after == BORE_SHOT;
    }

    /**
     * SCOPE-M1 (review R2, acceptance 4.1 #8d): the ammo letter's kind - the shot last pushed into the breech
     * ({@code CrewLoadStep.lastShotKind}, set when it is loaded, so a pending AP / HE switch does not show) while the gun is
     * loaded; {@link #NONE} for an empty breech or nothing pushed in yet.
     */
    public static int chambered(boolean loaded, int lastShotKind) {
        return loaded && (lastShotKind == AP || lastShotKind == HE) ? lastShotKind : NONE;
    }

    /**
     * User 11-19 (the sight said "AP 0 / HE 0 / charges 0, loading, no ammunition" with a full carousel): rounds by kind over
     * every store of the gun's turret - the carousel's cassettes (projectiles AP / HE, charges), racks and chests in it - as
     * {ap, he, carts}; {@code kinds[i]} the kind of stack i ({@link #AP} / {@link #HE} / {@link #CARTRIDGE}, anything else not
     * counted), {@code counts[i]} its size.
     */
    public static int[] tally(int[] kinds, int[] counts) {
        int[] n = new int[3];
        for (int i = 0; kinds != null && counts != null && i < Math.min(kinds.length, counts.length); i++) {
            int c = Math.max(0, counts[i]);
            if (kinds[i] == AP) n[0] += c;
            else if (kinds[i] == HE) n[1] += c;
            else if (kinds[i] == CARTRIDGE) n[2] += c;
        }
        return n;
    }
}
