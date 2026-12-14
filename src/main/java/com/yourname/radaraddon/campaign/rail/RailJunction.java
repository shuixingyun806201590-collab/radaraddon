package com.yourname.radaraddon.campaign.rail;

/** Create's planar track axes. A crossing retains both independent paths. */
public final class RailJunction {
    private RailJunction() {}
    public static int axes(String shape) {
        return switch(shape) {
            case "xo" -> 1; case "zo" -> 2; case "pd" -> 4; case "nd" -> 8;
            case "cr_o" -> 3; case "cr_d" -> 12;
            case "cr_pdx" -> 5; case "cr_pdz" -> 6;
            case "cr_ndx" -> 9; case "cr_ndz" -> 10;
            default -> 0;
        };
    }
    public static String shape(int mask) {
        return switch(mask) {
            case 1 -> "xo"; case 2 -> "zo"; case 4 -> "pd"; case 8 -> "nd";
            case 3 -> "cr_o"; case 12 -> "cr_d";
            case 5 -> "cr_pdx"; case 6 -> "cr_pdz";
            case 9 -> "cr_ndx"; case 10 -> "cr_ndz";
            default -> "";
        };
    }
}
