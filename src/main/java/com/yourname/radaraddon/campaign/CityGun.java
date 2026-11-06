package com.yourname.radaraddon.campaign;

/**
 * PL-016 S4a: one air-defence gun of a campaign town, as the runtime that fires it (S4b) reads it ({@link CampaignCityGuns#all}).
 * {@code x, y, z}: the muzzle, the air block over the barrel's top - the shell is made at its middle and nothing stands over it up to
 * the sky (the barrels point straight up). {@code kind}: {@link #HEAVY} a heavy gun, {@link #LIGHT} an autocannon. {@code town}: the
 * town's place (0..23, place i in zone i % 4); {@code id}: the gun's number in its town (the same while the town stands);
 * {@code site}: its position (a light pair two guns, a heavy position one); {@code built}: its blocks stand (a town still being built
 * builds its guns with the chunk they are in). Only guns that fire are listed (an older capital's other six are ornaments).
 */
public record CityGun(int town, boolean capital, int id, int site, int kind, int x, int y, int z, boolean built) {
    public static final int HEAVY = 0, LIGHT = 1;
}
