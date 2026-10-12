package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.flight.MunitionProfile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Predicate;

/** Frozen registration: canonical entity registry ID -> profile, factory and legacy adapters.
 * kind is a stable local compatibility key, not a list index or network discriminator.
 */
public record MunitionDefinition(int kind, String id, Class<? extends Entity> entityClass,
        MunitionProfile profile, Function<Level, ? extends Entity> factory,
        Predicate<Entity> blocksDetonation, int eventRadius, MunitionImpactHandler impact,
        MunitionVisualStyle visualStyle, MunitionGuidanceAdapter guidance,
        MunitionProfileSource profileSource,MunitionContactHandler contactHandler) {
    public MunitionDefinition(int kind,String id,Class<? extends Entity> entityClass,MunitionProfile profile,
            Function<Level,? extends Entity> factory,Predicate<Entity> blocksDetonation,int eventRadius,
            MunitionImpactHandler impact,MunitionVisualStyle visualStyle,MunitionGuidanceAdapter guidance) {
        this(kind,id,entityClass,profile,factory,blocksDetonation,eventRadius,impact,visualStyle,guidance,
            MunitionProfileSource.FIXED,MunitionContactHandler.DETONATE);
    }
    /** Source-compatible G0/G1 registration. */
    public MunitionDefinition(int kind, String id, Class<? extends Entity> entityClass,
            MunitionProfile profile, Function<Level, ? extends Entity> factory,
            Predicate<Entity> blocksDetonation, int eventRadius, MunitionImpactHandler impact,
            MunitionVisualStyle visualStyle) {
        this(kind,id,entityClass,profile,factory,blocksDetonation,eventRadius,impact,visualStyle,MunitionGuidanceAdapter.NONE);
    }
    public MunitionDefinition {
        if(kind<0 || id==null || !id.matches("radaraddon:[a-z0-9_./-]+") || id.length()>128 || eventRadius<0)
            throw new IllegalArgumentException("Invalid munition registration");
        Objects.requireNonNull(entityClass); Objects.requireNonNull(profile); Objects.requireNonNull(factory);
        Objects.requireNonNull(blocksDetonation); Objects.requireNonNull(impact); Objects.requireNonNull(visualStyle);
        Objects.requireNonNull(guidance);
        Objects.requireNonNull(profileSource); Objects.requireNonNull(contactHandler);
    }
    public MunitionProfile resolveProfile(net.minecraft.nbt.CompoundTag snapshot) {
        MunitionProfile resolved=profileSource==MunitionProfileSource.FIXED?profile:profileSource.resolve(snapshot.copy());
        if(resolved==null || !profile.id.equals(resolved.id) || profile.version!=resolved.version)
            throw new IllegalArgumentException("Incompatible assembly profile for "+id);
        return resolved;
    }
    public Entity create(Level level) {
        Entity entity=factory.apply(Objects.requireNonNull(level));
        if(entity==null || entity.getClass()!=entityClass)
            throw new IllegalStateException("Wrong entity factory for "+id);
        return entity;
    }
}
