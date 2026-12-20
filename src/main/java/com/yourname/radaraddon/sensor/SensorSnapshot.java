package com.yourname.radaraddon.sensor;

/** Versioned world for the kernel. Immutable after publish. */
public final class SensorSnapshot {
    public final long dimKey;
    public final long terrainVer;
    public final long dynamicVer;
    public final long radarVer;
    public final long gameTime;
    public final long worldSeed;
    public final int seaLevel;
    public final SensorBody[] bodies;
    public final SensorHeightGrid terrain;
    public final SensorJamSource[] jams;
    public final SeenTerrainSlice seen;
    public final EmClimateSlice climate;
    @FunctionalInterface public interface Region {
        EmClimateSlice at(long tick,int sea,double x,double y,double z,EmClimateSlice base);
    }
    private final Region region;
    public SensorSnapshot at(double x,double y,double z){
        return region==null?this:new SensorSnapshot(dimKey,terrainVer,dynamicVer,radarVer,gameTime,worldSeed,
                seaLevel,bodies,terrain,jams,seen,region.at(gameTime,seaLevel,x,y,z,climate));
    }

    public SensorSnapshot(long dimKey, long terrainVer, long dynamicVer, long radarVer,
                          long gameTime, long worldSeed, int seaLevel,
                          SensorBody[] bodies, SensorHeightGrid terrain, SensorJamSource[] jams) {
        this(dimKey, terrainVer, dynamicVer, radarVer, gameTime, worldSeed, seaLevel,
                bodies, terrain, jams, SeenTerrainSlice.EMPTY, EmClimateSlice.EMPTY);
    }

    public SensorSnapshot(long dimKey, long terrainVer, long dynamicVer, long radarVer,
                          long gameTime, long worldSeed, int seaLevel,
                          SensorBody[] bodies, SensorHeightGrid terrain, SensorJamSource[] jams,
                          SeenTerrainSlice seen) {
        this(dimKey, terrainVer, dynamicVer, radarVer, gameTime, worldSeed, seaLevel,
                bodies, terrain, jams, seen, EmClimateSlice.EMPTY);
    }

    public SensorSnapshot(long dimKey, long terrainVer, long dynamicVer, long radarVer,
                          long gameTime, long worldSeed, int seaLevel,
                          SensorBody[] bodies, SensorHeightGrid terrain, SensorJamSource[] jams,
                          SeenTerrainSlice seen, EmClimateSlice climate) {
        this(dimKey,terrainVer,dynamicVer,radarVer,gameTime,worldSeed,seaLevel,bodies,terrain,jams,seen,climate,null);
    }

    public SensorSnapshot(long dimKey,long terrainVer,long dynamicVer,long radarVer,long gameTime,long worldSeed,
                          int seaLevel,SensorBody[] bodies,SensorHeightGrid terrain,SensorJamSource[] jams,
                          SeenTerrainSlice seen,EmClimateSlice climate,Region region){
        this.region=region;
        this.dimKey = dimKey;
        this.terrainVer = terrainVer;
        this.dynamicVer = dynamicVer;
        this.radarVer = radarVer;
        this.gameTime = gameTime;
        this.worldSeed = worldSeed;
        this.seaLevel = seaLevel;
        this.bodies = bodies != null ? bodies : new SensorBody[0];
        this.terrain = terrain != null ? terrain : SensorHeightGrid.empty(seaLevel);
        this.jams = jams != null ? jams : new SensorJamSource[0];
        this.seen = seen != null ? seen : SeenTerrainSlice.EMPTY;
        this.climate = climate != null ? climate : EmClimateSlice.EMPTY;
    }

    public int heightAt(double x, double z) {
        int h = terrain.heightOrUnknown(x, z);
        if (h != Integer.MIN_VALUE) return h;
        return seen.heightOrUnknown(x, z);
    }

    public static SensorSnapshot empty(long dimKey) {
        return new SensorSnapshot(dimKey, 0, 0, 0, 0, 0, 63, new SensorBody[0],
                SensorHeightGrid.empty(63), new SensorJamSource[0], SeenTerrainSlice.EMPTY,
                EmClimateSlice.EMPTY);
    }
}
