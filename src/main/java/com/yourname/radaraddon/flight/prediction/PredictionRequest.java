package com.yourname.radaraddon.flight.prediction;

import com.yourname.radaraddon.flight.*;
import java.util.Objects;

/** Defensive copies at submission boundary. Contains no world/entity/callback reference. */
public final class PredictionRequest {
    public final PredictionKey key;
    public final long version,generation,startTick,seed,capturedNanos;
    public final int ticks;
    public final MunitionProfile profile;
    final MunitionState state=new MunitionState();
    final FlightCommand command=new FlightCommand();
    final EnvironmentSnapshot environment=new EnvironmentSnapshot();
    final PredictionTerrain terrain;
    public PredictionRequest(PredictionKey key,long version,long generation,long seed,long startTick,int ticks,
            MunitionProfile profile,MunitionState state,FlightCommand command,EnvironmentSnapshot environment,
            PredictionTerrain terrain) {
        this.key=Objects.requireNonNull(key); this.profile=Objects.requireNonNull(profile);
        if(version<0||generation<1||ticks<1||ticks>1200||!state.isFinite()||!command.isFinite()||!environment.isFinite()
                ||!Double.isFinite(environment.gustAmplitude)||environment.gustAmplitude<0
                ||!Double.isFinite(environment.seaLevelDensity)||environment.seaLevelDensity<0
                ||!Double.isFinite(environment.meanWindX)||!Double.isFinite(environment.meanWindY)||!Double.isFinite(environment.meanWindZ))
            throw new IllegalArgumentException("Invalid prediction snapshot");
        this.version=version; this.generation=generation; this.seed=seed; this.startTick=startTick; this.ticks=ticks;
        capturedNanos=System.nanoTime(); this.state.copyFrom(state); this.command.copyFrom(command);
        this.environment.copyFrom(environment); this.terrain=Objects.requireNonNull(terrain);
    }
}
