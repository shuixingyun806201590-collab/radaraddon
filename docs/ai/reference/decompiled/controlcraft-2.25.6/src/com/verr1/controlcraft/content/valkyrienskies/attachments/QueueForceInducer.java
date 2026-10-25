package com.verr1.controlcraft.content.valkyrienskies.attachments;

import com.google.common.collect.Queues;
import java.util.Queue;
import java.util.function.Consumer;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;

public final class QueueForceInducer implements ShipForcesInducer {
   private final Queue<Vector3dc> invForces = Queues.newConcurrentLinkedQueue();
   private final Queue<Vector3dc> invTorques = Queues.newConcurrentLinkedQueue();
   private final Queue<Vector3dc> rotForces = Queues.newConcurrentLinkedQueue();
   private final Queue<Vector3dc> rotTorques = Queues.newConcurrentLinkedQueue();
   private final Queue<QueueForceInducer.ForcePos> invPosForces = Queues.newConcurrentLinkedQueue();
   private final Queue<QueueForceInducer.ForcePos> rotPosForces = Queues.newConcurrentLinkedQueue();

   public static QueueForceInducer getOrCreate(@NotNull ServerShip ship) {
      QueueForceInducer obj = (QueueForceInducer)ship.getAttachment(QueueForceInducer.class);
      if (obj == null) {
         obj = new QueueForceInducer();
         ship.saveAttachment(QueueForceInducer.class, obj);
      }

      return obj;
   }

   public void applyForces(@NotNull PhysShip physShip) {
      this.pollUntilEmpty(this.invForces, physShip::applyInvariantForce);
      this.pollUntilEmpty(this.invTorques, physShip::applyInvariantTorque);
      this.pollUntilEmpty(this.invPosForces, pos -> physShip.applyInvariantForceToPos(pos.force, pos.pos));
      this.pollUntilEmpty(this.rotPosForces, pos -> physShip.applyRotDependentForceToPos(pos.force, pos.pos));
      this.pollUntilEmpty(this.rotForces, physShip::applyRotDependentForce);
      this.pollUntilEmpty(this.rotTorques, physShip::applyRotDependentTorque);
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
      this.invPosForces.add(new QueueForceInducer.ForcePos(force, pos));
   }

   public void applyRotDependentForce(Vector3dc force) {
      this.rotForces.add(force);
   }

   public void applyRotDependentTorque(Vector3dc torque) {
      this.rotTorques.add(torque);
   }

   public void applyRotDependentForceToPos(Vector3dc force, Vector3dc pos) {
      this.rotPosForces.add(new QueueForceInducer.ForcePos(force, pos));
   }

   private static record ForcePos(Vector3dc force, Vector3dc pos) {
   }
}
