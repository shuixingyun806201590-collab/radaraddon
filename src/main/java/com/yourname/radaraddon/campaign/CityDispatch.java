package com.yourname.radaraddon.campaign;

/** Admission order only. Once admitted a survey runs to completion. */
final class CityDispatch {
    private CityDispatch() {}
    static boolean covered(int done,int total) { return total>0 && done>=total; }
    static double rank(double distance,int radius,boolean capital,boolean forced,boolean resume,int near) {
        int tier = forced ? 0 : distance <= radius+near ? (capital ? 1 : 2) : resume ? 3 : capital ? 4 : 5;
        return tier * 100_000_000.0 + distance;
    }
    static boolean recovery(int tick,double ms,long spent,long previous) {
        return tick%4==0 && ms>=0 && ms<=35 && spent<32_000_000L && previous<45_000_000L;
    }
    static int swap(int slot,int first,int priority) {
        if (priority < 0) return slot;
        return slot == first ? priority : slot == priority ? first : slot;
    }
}
