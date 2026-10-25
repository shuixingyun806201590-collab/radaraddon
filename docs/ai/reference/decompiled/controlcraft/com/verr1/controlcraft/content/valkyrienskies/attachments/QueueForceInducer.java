/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.google.common.collect.Queues
 *  org.jetbrains.annotations.NotNull
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.api.ships.PhysShip
 *  org.valkyrienskies.core.api.ships.ServerShip
 *  org.valkyrienskies.core.api.ships.ShipForcesInducer
 */
package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.google.common.collect.Queues;
import java.util.Queue;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

public final class QueueForceInducer
implements ShipForcesInducer {
    private final Queue<Vector3dc> invForces = Queues.newConcurrentLinkedQueue();
    private final Queue<Vector3dc> invTorques = Queues.newConcurrentLinkedQueue();
    private final Queue<Vector3dc> rotForces = Queues.newConcurrentLinkedQueue();
    private final Queue<Vector3dc> rotTorques = Queues.newConcurrentLinkedQueue();
    private final Queue<ForcePos> invPosForces = Queues.newConcurrentLinkedQueue();
    private final Queue<ForcePos> rotPosForces = Queues.newConcurrentLinkedQueue();

    public static QueueForceInducer getOrCreate(@NotNull ServerShip ship) {
        QueueForceInducer obj = (QueueForceInducer)ship.getAttachment(QueueForceInducer.class);
        if (obj == null) {
            obj = new QueueForceInducer();
            ship.saveAttachment(QueueForceInducer.class, (Object)obj);
        }
        return obj;
    }

    public void applyForces(@NotNull PhysShip physShip) {
        this.pollUntilEmpty(this.invForces, arg_0 -> ((PhysShip)physShip).applyInvariantForce(arg_0));
        this.pollUntilEmpty(this.invTorques, arg_0 -> ((PhysShip)physShip).applyInvariantTorque(arg_0));
        this.pollUntilEmpty(this.invPosForces, pos -> physShip.applyInvariantForceToPos(pos.force, pos.pos));
        this.pollUntilEmpty(this.rotPosForces, pos -> physShip.applyRotDependentForceToPos(pos.force, pos.pos));
        this.pollUntilEmpty(this.rotForces, arg_0 -> ((PhysShip)physShip).applyRotDependentForce(arg_0));
        this.pollUntilEmpty(this.rotTorques, arg_0 -> ((PhysShip)physShip).applyRotDependentTorque(arg_0));
    }

    private <T> void pollUntilEmpty(Queue<T> queue, Consumer<T> consumer) {
        while (!queue.isEmpty()) {
            T elem = queue.poll();
            consumer.accept(elem);
        }
    }

    public void applyInvariantForce(Vector3dc force) {
        this.invForces.add(force);
    }

    public void applyInvariantTorque(Vector3dc torque) {
        this.invTorques.add(torque);
    }

    public void applyInvariantForceToPos(Vector3dc force, Vector3dc pos) {
        this.invPosForces.add(new ForcePos(force, pos));
    }

    public void applyRotDependentForce(Vector3dc force) {
        this.rotForces.add(force);
    }

    public void applyRotDependentTorque(Vector3dc torque) {
        this.rotTorques.add(torque);
    }

    public void applyRotDependentForceToPos(Vector3dc force, Vector3dc pos) {
        this.rotPosForces.add(new ForcePos(force, pos));
    }

    private record ForcePos(Vector3dc force, Vector3dc pos) {
    }
}

