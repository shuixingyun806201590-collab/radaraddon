package com.yourname.radaraddon.cannon.giant;

/**
 * ROT-2b: one cell of the giant rotary cannon in the gun's own grid (forward = -z, up = +y, the rotor axis through column
 * (0,0); z 0..3 = loader, z -1..-n = barrels). Same grid as {@code art/cbc_rotary_cannon_20261117/build_giant_kit.py}.
 * Top-level record (tick / render data).
 */
public record GiantCell(int cx, int cy, int z) {

    public GiantCell offset(int dx, int dy, int dz) {
        return new GiantCell(cx + dx, cy + dy, z + dz);
    }

    public int manhattan(GiantCell o) {
        return Math.abs(cx - o.cx) + Math.abs(cy - o.cy) + Math.abs(z - o.z);
    }

    /** Python tuple style, as in kit_rules.json: "(0, -4, 2)". */
    public String text() {
        return "(" + cx + ", " + cy + ", " + z + ")";
    }

    /** Python f"({cx},{cy},{z})" style: "(2,0,-1)". */
    public String compact() {
        return "(" + cx + "," + cy + "," + z + ")";
    }

    /** Python f"({cx},{cy})" style: "(1,0)". */
    public String compact2() {
        return "(" + cx + "," + cy + ")";
    }

    /** Python c[:2] style: "(1, 1)". */
    public String text2() {
        return "(" + cx + ", " + cy + ")";
    }
}
