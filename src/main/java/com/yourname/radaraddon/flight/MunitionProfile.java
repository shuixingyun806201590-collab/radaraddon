package com.yourname.radaraddon.flight;

/** Immutable, versioned gameplay data. Distances are blocks, time seconds, mass kg. */
public final class MunitionProfile {
    public final String id;
    public final int version;
    public final double lifetimeSeconds, dryMassKg, initialFuelMassKg;
    public final double dryInertiaX, dryInertiaY, dryInertiaZ;
    public final double fuelInertiaX, fuelInertiaY, fuelInertiaZ;
    public final double referenceArea, zeroLiftDragCoefficient, crossflowDragCoefficient;
    public final double liftSlopePerRad, maxLiftCoefficient, inducedDragFactor;
    public final double stabilityArmBlocks, angularDamping;
    public final double maxControlForce, maxControlTorque, controlReferencePressure;
    private final double[] stageDurations, stageThrust, stageMassFlow;
    public final ControlSurfaceProfile controls;
    public final FlightMassCenters massCenters;

    public MunitionProfile(String id, int version, double lifetimeSeconds,
                           double dryMassKg, double initialFuelMassKg,
                           double dryInertiaX, double dryInertiaY, double dryInertiaZ,
                           double fuelInertiaX, double fuelInertiaY, double fuelInertiaZ,
                           double referenceArea, double zeroLiftDragCoefficient, double crossflowDragCoefficient,
                           double liftSlopePerRad, double maxLiftCoefficient, double inducedDragFactor,
                           double stabilityArmBlocks, double angularDamping,
                           double maxControlForce, double maxControlTorque, double controlReferencePressure,
                           double[] stageDurations, double[] stageThrust, double[] stageMassFlow) {
        this(id, version, lifetimeSeconds, dryMassKg, initialFuelMassKg,
            dryInertiaX, dryInertiaY, dryInertiaZ, fuelInertiaX, fuelInertiaY, fuelInertiaZ,
            referenceArea, zeroLiftDragCoefficient, crossflowDragCoefficient, liftSlopePerRad,
            maxLiftCoefficient, inducedDragFactor, stabilityArmBlocks, angularDamping,
            maxControlForce, maxControlTorque, controlReferencePressure, stageDurations, stageThrust,
            stageMassFlow, ControlSurfaceProfile.NONE, FlightMassCenters.ORIGIN);
    }

    private MunitionProfile(String id, int version, double lifetimeSeconds,
                           double dryMassKg, double initialFuelMassKg,
                           double dryInertiaX, double dryInertiaY, double dryInertiaZ,
                           double fuelInertiaX, double fuelInertiaY, double fuelInertiaZ,
                           double referenceArea, double zeroLiftDragCoefficient, double crossflowDragCoefficient,
                           double liftSlopePerRad, double maxLiftCoefficient, double inducedDragFactor,
                           double stabilityArmBlocks, double angularDamping,
                           double maxControlForce, double maxControlTorque, double controlReferencePressure,
                           double[] stageDurations, double[] stageThrust, double[] stageMassFlow,
                           ControlSurfaceProfile controls, FlightMassCenters massCenters) {
        this.controls=java.util.Objects.requireNonNull(controls);
        this.massCenters=java.util.Objects.requireNonNull(massCenters);
        if (id == null || id.isBlank() || version < 1) throw new IllegalArgumentException("profile identity");
        positive(lifetimeSeconds); positive(dryMassKg);
        positive(dryInertiaX); positive(dryInertiaY); positive(dryInertiaZ);
        positive(controlReferencePressure);
        nonnegative(initialFuelMassKg); nonnegative(fuelInertiaX); nonnegative(fuelInertiaY); nonnegative(fuelInertiaZ);
        nonnegative(referenceArea); nonnegative(zeroLiftDragCoefficient); nonnegative(crossflowDragCoefficient);
        nonnegative(liftSlopePerRad); nonnegative(maxLiftCoefficient); nonnegative(inducedDragFactor);
        nonnegative(stabilityArmBlocks); nonnegative(angularDamping); nonnegative(maxControlForce); nonnegative(maxControlTorque);
        if (stageDurations == null || stageThrust == null || stageMassFlow == null
                || stageDurations.length > 2 || stageDurations.length != stageThrust.length
                || stageDurations.length != stageMassFlow.length) throw new IllegalArgumentException("engine stages");
        this.stageDurations = stageDurations.clone();
        this.stageThrust = stageThrust.clone();
        this.stageMassFlow = stageMassFlow.clone();
        for (int i = 0; i < stageDurations.length; i++) {
            positive(this.stageDurations[i]); nonnegative(this.stageThrust[i]); nonnegative(this.stageMassFlow[i]);
            if (this.stageThrust[i] > 0 && (this.stageMassFlow[i] <= 0 || initialFuelMassKg <= 0)) {
                throw new IllegalArgumentException("thrust requires propellant flow");
            }
        }
        this.id = id; this.version = version; this.lifetimeSeconds = lifetimeSeconds;
        this.dryMassKg = dryMassKg; this.initialFuelMassKg = initialFuelMassKg;
        this.dryInertiaX = dryInertiaX; this.dryInertiaY = dryInertiaY; this.dryInertiaZ = dryInertiaZ;
        this.fuelInertiaX = fuelInertiaX; this.fuelInertiaY = fuelInertiaY; this.fuelInertiaZ = fuelInertiaZ;
        this.referenceArea = referenceArea; this.zeroLiftDragCoefficient = zeroLiftDragCoefficient;
        this.crossflowDragCoefficient = crossflowDragCoefficient;
        this.liftSlopePerRad = liftSlopePerRad; this.maxLiftCoefficient = maxLiftCoefficient;
        this.inducedDragFactor = inducedDragFactor; this.stabilityArmBlocks = stabilityArmBlocks;
        this.angularDamping = angularDamping; this.maxControlForce = maxControlForce;
        this.maxControlTorque = maxControlTorque; this.controlReferencePressure = controlReferencePressure;
    }

    public int stageCount() { return stageDurations.length; }
    /** Use only when defining a new profile version; old registered profiles must remain unchanged. */
    public MunitionProfile withControls(ControlSurfaceProfile controls) {
        return new MunitionProfile(id,version,lifetimeSeconds,dryMassKg,initialFuelMassKg,
            dryInertiaX,dryInertiaY,dryInertiaZ,fuelInertiaX,fuelInertiaY,fuelInertiaZ,
            referenceArea,zeroLiftDragCoefficient,crossflowDragCoefficient,liftSlopePerRad,maxLiftCoefficient,
            inducedDragFactor,stabilityArmBlocks,angularDamping,maxControlForce,maxControlTorque,
            controlReferencePressure,stageDurations,stageThrust,stageMassFlow,controls,massCenters);
    }
    /** Construction boundary used by the sealed assembly calculator; no hot-loop configuration mutation. */
    public MunitionProfile withAssembly(double dry,double fuel,double dryIx,double dryIy,double dryIz,
            double fuelIx,double fuelIy,double fuelIz,FlightMassCenters centers,double[] durations,double[] thrust,double[] flow) {
        return new MunitionProfile(id,version,lifetimeSeconds,dry,fuel,dryIx,dryIy,dryIz,fuelIx,fuelIy,fuelIz,
            referenceArea,zeroLiftDragCoefficient,crossflowDragCoefficient,liftSlopePerRad,maxLiftCoefficient,
            inducedDragFactor,stabilityArmBlocks,angularDamping,maxControlForce,maxControlTorque,
            controlReferencePressure,durations,thrust,flow,controls,centers);
    }
    public double stageDurationSeconds(int stage) { return stageDurations[stage]; }
    public double stageThrustNewtons(int stage) { return stageThrust[stage]; }
    public double stageMassFlowKgPerSecond(int stage) { return stageMassFlow[stage]; }

    /** Allocation is limited to spawning; step() reuses its input/output objects. */
    public MunitionState initialState() {
        MunitionState state = new MunitionState();
        state.fuelMassKg = initialFuelMassKg;
        state.massKg = dryMassKg + initialFuelMassKg;
        return state;
    }

    /** Deliberately isolated prototype values, not replacements for existing ammunition balance. */
    public static MunitionProfile prototypeBomb() {
        return new MunitionProfile("radaraddon:prototype_bomb", 1, 180, 12, 0,
                1.6, 1.6, .2, 0, 0, 0,
                .035, .32, 2.0, .2, .1, .06, .22, .05,
                0, 0, 100, new double[0], new double[0], new double[0]);
    }

    /**
     * Unpowered coefficients copied from {@link #prototypeBomb()}. The HE 7 warhead stays in
     * MediumBombexplodeProcedure; this is not a retune of that explosion.
     */
    public static MunitionProfile prototypeMediumBomb() {
        return new MunitionProfile("radaraddon:prototype_medium_bomb", 1, 180, 12, 0,
                1.6, 1.6, .2, 0, 0, 0,
                .035, .32, 2.0, .2, .1, .06, .22, .05,
                0, 0, 100, new double[0], new double[0], new double[0]);
    }

    /**
     * Kind 3 IR close missile. Aero coefficients match {@link #prototypeRocket()} so this is not a new drag curve.
     * Sustain thrust 38.42 N is the sea-level equilibrium at 132 blocks/s (the existing 6.60 blocks/tick cap)
     * with density 1.225, area 0.02 and Cd 0.18. Boost is that thrust times the existing 1.40 multiplier.
     * Stages are the existing 35-tick boost and 320-tick burn. The warhead stays in CloseMissileexplodeProcedure.
     */
    public static MunitionProfile prototypeCloseMissile() {
        ControlSurfaceProfile surfaces = new ControlSurfaceProfile(
                ControlSurfaceProfile.X | ControlSurfaceProfile.Y,
                Math.toRadians(20), Math.toRadians(160), 1, .2, 0);
        return new MunitionProfile("radaraddon:prototype_close_missile", 1, 24, 10, 2,
                1.5, 1.5, .12, .4, .4, .08,
                .02, .18, 1.3, .3, .15, .03, .18, .03,
                0, 12, 100, new double[] {1.75, 14.25}, new double[] {53.79, 38.42}, new double[] {0.2286, 0.1123})
                .withControls(surfaces);
    }

    /**
     * AGM1–4 share this envelope. Lifetime is the existing 3000-tick {@code fadongji} cutoff.
     * Aero numbers match {@link #prototypeCloseMissile()} so this is not a retune.
     */
    public static MunitionProfile prototypeAgm() {
        ControlSurfaceProfile surfaces = new ControlSurfaceProfile(
                ControlSurfaceProfile.X | ControlSurfaceProfile.Y,
                Math.toRadians(20), Math.toRadians(160), 1, .2, 0);
        return new MunitionProfile("radaraddon:prototype_agm", 1, 150, 24, 4,
                1.5, 1.5, .12, .4, .4, .08,
                .02, .18, 1.3, .3, .15, .03, .18, .03,
                0, 12, 100, new double[] {1.75, 14.25}, new double[] {53.79, 38.42}, new double[] {0.2286, 0.1123})
                .withControls(surfaces);
    }

    /**
     * Template for {@link com.yourname.radaraddon.ordnance.OrdinanceModuleMap} v1.
     * Mass, inertia and thrust are replaced per layout. Aero numbers are gameplay placeholders,
     * not a retune of {@link com.yourname.radaraddon.ordnance.OrdinanceWarhead}.
     * Lifetime matches {@code OrdinanceBallisticFlight.LIFE_TICKS / 20}.
     */
    public static MunitionProfile prototypeOrdinance() {
        return new MunitionProfile("radaraddon:prototype_ordinance", 1, 900, 1, 0,
                1, 1, .1, 0, 0, 0,
                .2, .25, 1.2, .2, .1, .05, .2, .04,
                0, 0, 100, new double[0], new double[0], new double[0])
                .withControls(ControlSurfaceProfile.NONE);
    }

    /** G2 starting gameplay values, not measured real-world weapon data; no motor or speed hold. */
    public static MunitionProfile prototypeGlideBomb() {
        return new MunitionProfile("radaraddon:prototype_glide_bomb",1,180,12,0,
            1.6,1.6,.2,0,0,0,.4,.07,.2,4,1.2,.08,.15,.08,
            0,8,100,new double[0],new double[0],new double[0])
            .withControls(new ControlSurfaceProfile(ControlSurfaceProfile.X|ControlSurfaceProfile.Y,
                .35,1.2,.55,.25,.5));
    }

    public static MunitionProfile prototypeRocket() {
        return new MunitionProfile("radaraddon:prototype_rocket", 1, 120, 8, 2,
                1.5, 1.5, .12, .4, .4, .08,
                .02, .18, 1.3, .3, .15, .03, .18, .03,
                0, 0, 100, new double[] {.3, 2.7}, new double[] {160, 110}, new double[] {1, 1.7 / 2.7});
    }

    private static void positive(double value) {
        if (!Double.isFinite(value) || value <= 0) throw new IllegalArgumentException("positive finite profile value required");
    }
    private static void nonnegative(double value) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("nonnegative finite profile value required");
    }
}
