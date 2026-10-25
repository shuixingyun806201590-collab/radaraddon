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
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.ShipForcesInducer
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.verr1.controlcraft.foundation.data.ExpirableListener;
import com.verr1.controlcraft.foundation.data.ShipPhysics;
import com.verr1.controlcraft.foundation.data.SynchronizedField;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import kotlin.jvm.functions.Function1;
import org.jetbrains.annotations.NotNull;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

@JsonAutoDetect(fieldVisibility=JsonAutoDetect.Visibility.ANY, getterVisibility=JsonAutoDetect.Visibility.NONE, isGetterVisibility=JsonAutoDetect.Visibility.NONE, setterVisibility=JsonAutoDetect.Visibility.NONE)
@JsonIgnoreProperties(ignoreUnknown=true)
public final class Observer
implements ShipForcesInducer {
    @JsonIgnore
    private final ConcurrentHashMap<WorldBlockPos, ExpirableListener<ShipPhysics>> Listener = new ConcurrentHashMap();
    @JsonIgnore
    private final SynchronizedField<ShipPhysics> Observation = new SynchronizedField<ShipPhysics>(ShipPhysics.EMPTY);

    public void applyForces(@NotNull PhysShip physShip) {
        ShipPhysics tickPhysics = ShipPhysics.of(physShip);
        this.Observation.write(tickPhysics);
        this.Listener.values().forEach(listener -> listener.accept(tickPhysics));
        this.Listener.values().forEach(ExpirableListener::tick);
        this.Listener.entrySet().removeIf(entry -> ((ExpirableListener)entry.getValue()).isExpired());
    }

    public void applyForcesAndLookupPhysShips(@NotNull PhysShip physShip, @NotNull Function1<? super Long, ? extends PhysShip> lookupPhysShip) {
    }

    public static Observer getOrCreate(ServerShip ship) {
        Observer obj = (Observer)ship.getAttachment(Observer.class);
        if (obj == null) {
            obj = new Observer();
            ship.saveAttachment(Observer.class, (Object)obj);
        }
        return obj;
    }

    public void replace(WorldBlockPos pos, ExpirableListener<ShipPhysics> listener) {
        this.Listener.put(pos, listener);
        this.alive(pos);
    }

    private void alive(WorldBlockPos pos) {
        Optional.ofNullable(this.Listener.get(pos)).ifPresent(ExpirableListener::reset);
    }

    public ShipPhysics read() {
        return this.Observation.read();
    }
}

