package com.yourname.radaraddon.world;

/** Narrow, nested read scopes; values are restored in finally, never shared across threads. */
public final class FlightReadScope {
    private static final ThreadLocal<Object> WEATHER = new ThreadLocal<>();
    private static final ThreadLocal<Object> SUPPORT = new ThreadLocal<>();
    private static final ThreadLocal<Object> FLUID = new ThreadLocal<>();
    private static final ThreadLocal<Object> WALL = new ThreadLocal<>();
    private static final ThreadLocal<Object> LOCATION = new ThreadLocal<>();
    public static Object enterLocation(Object level) { Object prev = LOCATION.get(); LOCATION.set(level); return prev; }
    public static void leaveLocation(Object prev) { LOCATION.set(prev); }
    public static boolean location(Object level) { return level != null && LOCATION.get() == level; }
    private FlightReadScope() {}

    public static Object enterWeather(Object level) { Object previous = WEATHER.get(); WEATHER.set(level); return previous; }
    public static void leaveWeather(Object previous) { WEATHER.set(previous); }
    public static boolean weather(Object level) { return level != null && WEATHER.get() == level; }
    public static Object enterSupport(Object player) { Object previous = SUPPORT.get(); SUPPORT.set(player); return previous; }
    public static void leaveSupport(Object previous) { SUPPORT.set(previous); }
    public static boolean support(Object player) { return player != null && SUPPORT.get() == player; }
    public static Object enterFluid(Object player) { Object previous = FLUID.get(); FLUID.set(player); return previous; }
    public static void leaveFluid(Object previous) { FLUID.set(previous); }
    public static Object fluid() { return FLUID.get(); }
    public static Object enterWall(Object player) { Object previous = WALL.get(); WALL.set(player); return previous; }
    public static void leaveWall(Object previous) { WALL.set(previous); }
    public static Object wall() { return WALL.get(); }
}
