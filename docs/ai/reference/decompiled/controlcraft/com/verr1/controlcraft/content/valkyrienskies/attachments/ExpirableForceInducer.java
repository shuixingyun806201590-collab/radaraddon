/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.fasterxml.jackson.annotation.JsonAutoDetect
 *  com.fasterxml.jackson.annotation.JsonAutoDetect$Visibility
 *  com.fasterxml.jackson.annotation.JsonIgnore
 *  com.fasterxml.jackson.annotation.JsonIgnoreProperties
 *  kotlin.jvm.functions.Function1
 *  org.jetbrains.annotations.NotNull
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.ShipForcesInducer
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.verr1.controlcraft.content.valkyrienskies.attachments.ExpirableControlContext;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

@JsonAutoDetect(fieldVisibility=JsonAutoDetect.Visibility.ANY, getterVisibility=JsonAutoDetect.Visibility.NONE, isGetterVisibility=JsonAutoDetect.Visibility.NONE, setterVisibility=JsonAutoDetect.Visibility.NONE)
@JsonIgnoreProperties(ignoreUnknown=true)
public abstract class ExpirableForceInducer<T>
implements ShipForcesInducer {
    @JsonIgnore
    private final ConcurrentHashMap<WorldBlockPos, ExpirableControlContext<T>> lives = new ConcurrentHashMap();
    @JsonIgnore
    private final int lazyTickRate = 30;
    @JsonIgnore
    private int lazyTickCount = 30;

    public final void applyForces(@NotNull PhysShip physShip) {
        this.lazyTickLives();
        this.applyControl(physShip);
    }

    public final void applyForcesAndLookupPhysShips(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip) {
        this.applyControlWithOther(physShip, lookupPhysShip);
    }

    public void replace(WorldBlockPos pos, Supplier<T> provider) {
        this.lives.put(pos, new ExpirableControlContext<T>(provider));
    }

    protected void applyControl(@NotNull PhysShip physShip) {
    }

    protected void applyControlWithOther(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip) {
        this.lives.values().stream().map(ExpirableControlContext::context).filter(Objects::nonNull).forEach(context -> this.consume(physShip, (Function1<Long, PhysShip>)lookupPhysShip, context));
    }

    protected abstract void consume(@NotNull PhysShip var1, @NotNull Function1<? super Long, ? extends PhysShip> var2, @NotNull T var3);

    public void tickActivated() {
        this.lives.values().forEach(ExpirableControlContext::tick);
        this.lives.entrySet().removeIf(e -> ((ExpirableControlContext)e.getValue()).expired());
    }

    protected void lazyTickLives() {
        if (--this.lazyTickCount > 0) {
            return;
        }
        this.lazyTickCount = 30;
        this.tickActivated();
    }
}

