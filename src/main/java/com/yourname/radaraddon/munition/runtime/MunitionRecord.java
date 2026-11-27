package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.flight.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** Main-thread owned. NBT is a serialization boundary, never the integration database. */
public final class MunitionRecord {
    public final UUID id;
    public final int kind;
    public final MunitionDefinition definition;
    public final MunitionProfile profile;
    private double speedScale = 1, accelerationScale = 1;
    private MunitionProfile tunedProfile;
    public MunitionProfile flightProfile(double speed, double acceleration) {
        if (kind != 3 && kind != 5) return profile;
        if (tunedProfile == null || speed != speedScale || acceleration != accelerationScale) {
            tunedProfile = profile.withFlightScale(speed, acceleration);
            speedScale = speed;
            accelerationScale = acceleration;
        }
        return tunedProfile;
    }
    public final MunitionState state;
    public final CompoundTag profileSeed;
    public final MunitionContactState contactState=new MunitionContactState();
    public MunitionContact contact;
    public final FlightCommand command = new FlightCommand();
    public final FlightStepResult result = new FlightStepResult();
    public final FlightScratch scratch = new FlightScratch();
    public final EnvironmentSnapshot environment = new EnvironmentSnapshot();
    public Entity representation;
    public CompoundTag entityData = new CompoundTag();
    public UUID owner;
    public UUID impactEntity;
    public long generation = 1;
    public long lastTick = Long.MIN_VALUE;
    public boolean guidanceObserved;
    /** Transient seeker observation; target identity remains in the saved launch metadata. */
    public final FlightGuidance seekerObservation = new FlightGuidance();
    public boolean seekerAttached;
    public long seekerTick = Long.MIN_VALUE;
    public int dudTicks;
    public long pendingSince = -1;
    public int initialAge;
    public boolean virtual;
    public boolean waitingTerrain;
    /** Transient preparation/diagnostics; rebuilding these after load never resets flight state. */
    public boolean preciseTerrain = true;
    public boolean inFluid;
    public long lastPreparationTick = Long.MIN_VALUE;
    public int terrainWaitStreak;
    public int waitTicks;
    public int eventWaitTicks;
    public boolean pendingImpact;
    public boolean terminated;
    public boolean committing;
    /** Cosmetic event is transient and never affects collision/termination. */
    public boolean visualEventSent;
    public Vec3 impact;
    public MunitionRecord(UUID id, int kind) {
        this(id,kind,new CompoundTag());
    }
    public MunitionRecord(UUID id,int kind,CompoundTag seed) {
        this.id = id;
        definition = MunitionTypes.CATALOG.requireKind(kind);
        this.kind = definition.kind();
        profileSeed=seed.copy();
        profile = definition.resolveProfile(profileSeed);
        state = profile.initialState();
    }
    public Vec3 position() { return new Vec3(state.positionX, state.positionY, state.positionZ); }
    public Vec3 velocity() { return new Vec3(state.velocityX, state.velocityY, state.velocityZ); }
    public MunitionHandle handle() { return new MunitionHandle(id, generation, position(), velocity(), virtual, waitingTerrain); }
}
