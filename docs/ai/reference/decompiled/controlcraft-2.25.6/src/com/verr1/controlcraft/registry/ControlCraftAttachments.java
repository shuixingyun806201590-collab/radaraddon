package com.verr1.controlcraft.registry;

import com.verr1.controlcraft.content.valkyrienskies.attachments.AnchorForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.DynamicMotorForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.DynamicSliderForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.FlapForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.JetForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.Observer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.PropellerForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.QueueForceInducer;
import com.verr1.controlcraft.content.valkyrienskies.attachments.SpatialForceInducer;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.impl.hooks.VSEvents.ShipLoadEvent;

public enum ControlCraftAttachments {
   OBSERVER(Observer.class),
   QUEUE_FORCE_INDUCER(QueueForceInducer.class),
   ANCHOR(AnchorForceInducer.class),
   DYNAMIC_MOTOR(DynamicMotorForceInducer.class),
   SLIDER(DynamicSliderForceInducer.class),
   SPATIAL(SpatialForceInducer.class),
   JET(JetForceInducer.class),
   PROPELLER(PropellerForceInducer.class),
   FLAP(FlapForceInducer.class);

   public static boolean isRegistered = false;
   private final Class<?> clazz;

   public Class<?> getClazz() {
      return this.clazz;
   }

   private <T extends ShipForcesInducer> ControlCraftAttachments(Class<T> clazz) {
      this.clazz = clazz;
   }

   public static void register() {
      if (!isRegistered) {
         isRegistered = true;
      }
   }

   public static void onShipLoad(ShipLoadEvent shipLoadEvent) {
      Observer.getOrCreate(shipLoadEvent.getShip());
   }
}
