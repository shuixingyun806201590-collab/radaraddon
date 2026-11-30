package com.yourname.radaraddon.gps;

import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.*;

/** Share identical named subexpressions while the detached GPS column is binding its noise tree. */
final class GpsSeedNoisePlan {
    private final ArrayList<GpsSeedNoiseNode> nodes = new ArrayList<>();

    NoiseGeneratorSettings prepare(NoiseGeneratorSettings settings) {
        if (!GpsSeedNoiseInputs.known(settings.noiseRouter())) return settings;
        var distinct = new HashMap<DensityFunction, GpsSeedNoiseNode>();
        var router = settings.noiseRouter().mapAll(node -> {
            if (!(node instanceof DensityFunctions.HolderHolder)) return node;
            return distinct.computeIfAbsent(node, key -> new GpsSeedNoiseNode(key, this, true));
        });
        return new NoiseGeneratorSettings(settings.noiseSettings(), settings.defaultBlock(),
                settings.defaultFluid(), router, settings.surfaceRule(), settings.spawnTarget(),
                settings.seaLevel(), settings.disableMobGeneration(), settings.isAquifersEnabled(),
                settings.oreVeinsEnabled(), settings.useLegacyRandomSource());
    }

    RandomState seed(GpsSeedBlueprint blueprint) {
        NoiseGeneratorSettings original=blueprint.settings().value();
        try {
            NoiseGeneratorSettings prepared=prepare(original);
            if (prepared!=original) {
                RandomState result=RandomState.create(prepared,blueprint.noises(),blueprint.seed());
                clearColumn();
                return result;
            }
        } catch (RuntimeException | LinkageError incompatible) {
            discard(incompatible);
        }
        return RandomState.create(original,blueprint.noises(),blueprint.seed());
    }

    boolean active() { return !nodes.isEmpty(); }
    void discard(Throwable incompatible) {
        nodes.clear();
        com.mojang.logging.LogUtils.getLogger().warn("[GpsMap] Using original seed columns for this sampler", incompatible);
    }
    void remember(GpsSeedNoiseNode node) { nodes.add(node); }
    void clearColumn() { for (int i=0; i<nodes.size(); i++) nodes.get(i).clear(); }
}

final class GpsSeedNoiseNode implements DensityFunction {
    private final DensityFunction source;
    private final GpsSeedNoisePlan plan;
    private final boolean beforeSeeding;
    private Visitor lastVisitor;
    private DensityFunction mapped;

    GpsSeedNoiseNode(DensityFunction source, GpsSeedNoisePlan plan, boolean beforeSeeding) {
        this.source=source; this.plan=plan; this.beforeSeeding=beforeSeeding;
    }

    @Override public DensityFunction mapAll(Visitor visitor) {
        if (lastVisitor == visitor && mapped != null) return mapped;
        Class<?> actual = visitor.getClass();
        boolean owned = beforeSeeding
                ? actual.getNestHost() == RandomState.class && actual.getName().endsWith("$1NoiseWiringHelper")
                : actual.isHidden() && actual.getNestHost() == NoiseChunk.class;
        if (!owned) return source.mapAll(visitor);
        DensityFunction result=source.mapAll(visitor);
        if (beforeSeeding) {
            var seeded = new GpsSeedNoiseNode(result,plan,false);
            plan.remember(seeded);
            result=seeded;
        }
        mapped=result;
        lastVisitor=visitor;
        return result;
    }

    void clear() { mapped=null; lastVisitor=null; }
    @Override public double compute(FunctionContext context) { return source.compute(context); }
    @Override public void fillArray(double[] values, ContextProvider ctx) { source.fillArray(values,ctx); }
    @Override public double minValue() { return source.minValue(); }
    @Override public double maxValue() { return source.maxValue(); }
    @Override public KeyDispatchDataCodec<? extends DensityFunction> codec() { return source.codec(); }
}
