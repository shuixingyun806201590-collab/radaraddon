package com.yourname.radaraddon.crew;

/**
 * CREW-P1: input of one {@link CrewBoardState#step}. now / since: game time and when the state began; horiz / height: to the
 * approach point; toSeat: world distance to the seat (NaN unknown); speed: vehicle m/s; mine: the reservation is still mine;
 * ownerOk: owner online, same dimension, alive (TAOV crew: true); ownerOnShip: owner on a ship; loaded: crew chunk loaded;
 * alive; approachFound: a standable approach point exists; seatFree: no rider. Top-level.
 */
public record CrewBoardIn(long now, long since, double horiz, double height, double toSeat, double speed, boolean mine,
                          boolean ownerOk, boolean ownerOnShip, boolean loaded, boolean alive, boolean approachFound, boolean seatFree) {}
