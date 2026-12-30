package com.yourname.radaraddon.eventplatform;

final class EventRules {
    static final int DEPLOY_TICKS = 100, CREDIT_TICKS = 500;
    static final int KIT_SIZE = 54, MESSAGE_LENGTH = 180;
    private EventRules() {}

    static boolean side(String team) { return "red".equals(team) || "blue".equals(team); }
    static boolean inside(double x, double z, int cx, int cz, int r) {
        return x >= cx-r && x < cx+r+1.0 && z >= cz-r && z < cz+r+1.0;
    }
    static boolean full(int own, int other, int limit, boolean balance) {
        return own >= limit || balance && own > other;
    }
    static boolean credit(long now, long hit) {
        return hit >= 0 && now >= hit && now-hit <= CREDIT_TICKS;
    }
    static boolean accepts(String target, String team) {
        return "all".equals(target) || ("spec".equals(target) ? team.isEmpty() : side(target) && target.equals(team));
    }
    static boolean broadcast(String scope,String level,int seconds,String text) {
        return (side(scope) || "all".equals(scope) || "spec".equals(scope))
                && ("info".equals(level) || "warn".equals(level) || "alert".equals(level))
                && seconds>=1 && seconds<=30 && !text.isBlank() && text.length()<=MESSAGE_LENGTH
                && text.indexOf('§')<0 && text.chars().noneMatch(Character::isISOControl);
    }
}
