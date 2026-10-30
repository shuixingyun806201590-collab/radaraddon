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
    /** Enable passive-drag stability limiting only for operator-tuned solver copies. */
    public final boolean flightTuned;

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
            stageMassFlow, ControlSurfaceProfile.NONE, FlightMassCenters.ORIGIN, false);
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
                           ControlSurfaceProfile controls, FlightMassCenters massCenters, boolean flightTuned) {
        this.flightTuned=flightTuned;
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
    /** Transient solver input only; saved profile identity, mass/fuel and engine timings stay unchanged. */
    public MunitionProfile withFlightScale(double speed, double acceleration) {
        positive(speed); positive(acceleration);
        if ((speed == 1 && acceleration == 1) || stageCount() == 0) return this;
        double[] thrust = stageThrust.clone();
        for (int i = 0; i < thrust.length; i++) thrust[i] *= acceleration;
        return new MunitionProfile(id,version,lifetimeSeconds,dryMassKg,initialFuelMassKg,
            dryInertiaX,dryInertiaY,dryInertiaZ,fuelInertiaX,fuelInertiaY,fuelInertiaZ,
            referenceArea,zeroLiftDragCoefficient * acceleration / (speed * speed),crossflowDragCoefficient,
            liftSlopePerRad,maxLiftCoefficient,inducedDragFactor,stabilityArmBlocks,angularDamping,
            maxControlForce,maxControlTorque,controlReferencePressure,stageDurations,thrust,stageMassFlow,
            controls,massCenters,true);
    }
    /** Use only when defining a new profile version; old registered profiles must remain unchanged. */
    public MunitionProfile withControls(ControlSurfaceProfile controls) {
        return new MunitionProfile(id,version,lifetimeSeconds,dryMassKg,initialFuelMassKg,
            dryInertiaX,dryInertiaY,dryInertiaZ,fuelInertiaX,fuelInertiaY,fuelInertiaZ,
            referenceArea,zeroLiftDragCoefficient,crossflowDragCoefficient,liftSlopePerRad,maxLiftCoefficient,
            inducedDragFactor,stabilityArmBlocks,angularDamping,maxControlForce,maxControlTorque,
            controlReferencePressure,stageDurations,stageThrust,stageMassFlow,controls,massCenters,flightTuned);
    }
    /** Construction boundary used by the sealed assembly calculator; no hot-loop configuration mutation. */
    public MunitionProfile withAssembly(double dry,double fuel,double dryIx,double dryIy,double dryIz,
            double fuelIx,double fuelIy,double fuelIz,FlightMassCenters centers,double[] durations,double[] thrust,double[] flow) {
        return new MunitionProfile(id,version,lifetimeSeconds,dry,fuel,dryIx,dryIy,dryIz,fuelIx,fuelIy,fuelIz,
            referenceArea,zeroLiftDragCoefficient,crossflowDragCoefficient,liftSlopePerRad,maxLiftCoefficient,
            inducedDragFactor,stabilityArmBlocks,angularDamping,maxControlForce,maxControlTorque,
            controlReferencePressure,durations,thrust,flow,controls,centers,flightTuned);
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

    /** Normal bomb, 115 m/s game terminal speed. This rigid kernel uses 10 blocks/s^2 gravity,
     * so Cd = 2 * mass * gravity / (sea-level density * area * speed^2). No engine or speed hold. */
    public static MunitionProfile prototypeBomb() {
        return new MunitionProfile("radaraddon:prototype_bomb", 1, 180, 12, 0,
                1.6, 1.6, .2, 0, 0, 0,
                .035, 2.0 * 12.0 * 10.0 / (1.225 * .035 * 115.0 * 115.0), 2.0, .2, .1, .06, .22, .05,
                0, 0, 100, new double[0], new double[0], new double[0]);
    }

    /**
     * Unpowered coefficients copied from {@link #prototypeBomb()}. The HE 7 warhead stays in
     * MediumBombexplodeProcedure; this is not a retune of that explosion.
     */
    public static MunitionProfile prototypeMediumBomb() {
        return new MunitionProfile("radaraddon:prototype_medium_bomb", 1, 180, 12, 0,
                1.6, 1.6, .2, 0, 0, 0,
                .035, 2.0 * 12.0 * 10.0 / (1.225 * .035 * 115.0 * 115.0), 2.0, .2, .1, .06, .22, .05,
                0, 0, 100, new double[0], new double[0], new double[0]);
    }

    /**
     * Kind 3 IR close missile, profile version 2. Version 1 reused the unguided rocket lift
     * (area 0.02, ClMax 0.15), about 2.7 blocks/s² at 132 blocks/s. Version 2 keeps that
     * zero-lift drag force and the 38.42 N sustain thrust, and raises lift area so a full
     * coefficient is about 200 blocks/s². Saved version 1 loads onto this profile without
     * resetting fuel or attitude. The warhead stays in CloseMissileexplodeProcedure.
     */
    public static MunitionProfile prototypeCloseMissile() {
        return closeMissile(2, .16, .0225, .1625, 4.5, 1.40, .012);
    }

    /** Version 1 coefficients. Kept so a save can be recognized; new flights use version 2. */
    public static MunitionProfile prototypeCloseMissileV1() {
        return closeMissile(1, .02, .18, 1.3, .3, .15, .03);
    }

    private static MunitionProfile closeMissile(int version, double area, double drag, double crossflow,
                                                double liftSlope, double liftMax, double induced) {
        ControlSurfaceProfile surfaces = new ControlSurfaceProfile(
                ControlSurfaceProfile.X | ControlSurfaceProfile.Y,
                Math.toRadians(20), Math.toRadians(160), 1, .2, 0);
        return new MunitionProfile("radaraddon:prototype_close_missile", version, 24, 10, 2,
                1.5, 1.5, .12, .4, .4, .08,
                area, drag, crossflow, liftSlope, liftMax, induced, .18, .03,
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

