package com.yourname.radaraddon.flight;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import com.yourname.radaraddon.seal.SealLoad;

/** Flight entry. The integral lives in {@link FlightKernelWork}. */
public final class FlightKernel {
    private static final Class<?> WORK = FlightSeal.WORK;
    private static final MethodHandle INTEGRATE = mh();
    private static final MethodHandle STEP = method("step", MethodType.methodType(void.class,
            MunitionProfile.class, MunitionState.class, FlightCommand.class, EnvironmentSnapshot.class,
            FlightStepResult.class, FlightScratch.class));
    private static final MethodHandle ENVIRONMENT = method("sampleEnvironment", MethodType.methodType(void.class,
            long.class, long.class, double.class, EnvironmentSnapshot.class));
    private static final MethodHandle ASSEMBLY=method("assemble",MethodType.methodType(MunitionProfile.class,
            MunitionProfile.class,FlightAssemblyInput.class));

    private FlightKernel() {}
    public static MunitionProfile assemble(MunitionProfile template,FlightAssemblyInput input) {
        try { return (MunitionProfile)ASSEMBLY.invokeExact(template,input); }
        catch(Throwable t) { throw SealLoad.raise(t); }
    }

    public static FlightWrite integrate(FlightSample sample, int substeps) {
        try {
            return (FlightWrite) INTEGRATE.invokeExact(sample, substeps);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static void step(MunitionProfile profile, MunitionState state, FlightCommand command,
                            EnvironmentSnapshot environment, FlightStepResult result, FlightScratch scratch) {
        try {
            STEP.invokeExact(profile, state, command, environment, result, scratch);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    public static void sampleEnvironment(long seed, long gameTick, double altitude, EnvironmentSnapshot out) {
        try {
            ENVIRONMENT.invokeExact(seed, gameTick, altitude, out);
        } catch (Throwable t) {
            throw SealLoad.raise(t);
        }
    }

    private static MethodHandle mh() {
        return method("integrate", MethodType.methodType(FlightWrite.class, FlightSample.class, int.class));
    }

    private static MethodHandle method(String name, MethodType type) {
        try {
            return MethodHandles.lookup().findStatic(WORK, name, type);
        } catch (NoSuchMethodException | IllegalAccessException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
}
