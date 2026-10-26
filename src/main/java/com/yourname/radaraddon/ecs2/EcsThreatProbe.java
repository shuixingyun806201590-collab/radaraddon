package com.yourname.radaraddon.ecs2;

/**
 * What the classifier may know about one contact. Filled by {@link EcsThreatProbes} from an entity
 * or a VS platform; pure data so the table is testable without the game.
 *
 * @param registryPath   entity type path without namespace ("" for VS platforms)
 * @param className      simple class name, lower case
 * @param fleetRound     {@code FleetRound} constant name, or null
 * @param interceptor    our own / anyone's anti-missile interceptor
 * @param friendly       IFF says friendly (own ship launch, same team)
 * @param ballistic      ballistic re-entry threat
 * @param ciwsShell      CBC cannon shell the CIWS can engage
 * @param aircraft       VS platform flagged as aircraft
 * @param drone          VS platform that is small / unmanned
 * @param nuclear        nuclear payload hint (registry name)
 */
public record EcsThreatProbe(String registryPath, String className, String fleetRound,
                             boolean interceptor, boolean friendly, boolean ballistic, boolean ciwsShell,
                             boolean aircraft, boolean drone, boolean nuclear) {
    public static EcsThreatProbe entity(String registryPath, String className, String fleetRound,
                                        boolean interceptor, boolean friendly, boolean ballistic, boolean ciwsShell) {
        String p = registryPath == null ? "" : registryPath;
        return new EcsThreatProbe(p, className == null ? "" : className, fleetRound, interceptor, friendly,
                ballistic, ciwsShell, false, false, p.contains("nuclear") || p.contains("nuke"));
    }

    public static EcsThreatProbe platform(boolean aircraft, boolean drone, boolean friendly) {
        return new EcsThreatProbe("", "", null, false, friendly, false, false, aircraft, drone, false);
    }
}
