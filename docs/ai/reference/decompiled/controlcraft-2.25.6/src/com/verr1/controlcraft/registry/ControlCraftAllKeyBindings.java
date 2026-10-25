package com.verr1.controlcraft.registry;

import com.mojang.blaze3d.platform.InputConstants.Type;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.util.Lazy;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber.Bus;

@EventBusSubscriber(
   value = {Dist.CLIENT},
   bus = Bus.MOD
)
public class ControlCraftAllKeyBindings {
   public static final Lazy<KeyMapping> LINK_LAST_CAMERA = Lazy.of(() -> new KeyMapping("key.controlcraft.link", Type.KEYSYM, 80, "Control Craft"));
   public static final Lazy<KeyMapping> TOGGLE_CONTROL_CHAIR_INPUT = Lazy.of(
      () -> new KeyMapping("key.controlcraft.toggle_control_chair_input", Type.KEYSYM, 82, "Control Craft")
   );
   public static final Lazy<KeyMapping> TOGGLE_CONTROL_CHAIR_VIEW_LOCK = Lazy.of(
      () -> new KeyMapping("key.controlcraft.toggle_control_chair_view_lock", Type.KEYSYM, 86, "Control Craft")
   );
   public static final Lazy<KeyMapping> RESET_CONTROL_CHAIR_VIEW = Lazy.of(
      () -> new KeyMapping("key.controlcraft.reset_control_chair_view", Type.KEYSYM, 66, "Control Craft")
   );
   public static final Lazy<KeyMapping> OPEN_CONTROL_CHAIR_BINDINGS = Lazy.of(
      () -> new KeyMapping("key.controlcraft.open_control_chair_bindings", Type.KEYSYM, 71, "Control Craft")
   );

   @SubscribeEvent
   public static void registerBindings(RegisterKeyMappingsEvent event) {
      event.register((KeyMapping)LINK_LAST_CAMERA.get());
      event.register((KeyMapping)TOGGLE_CONTROL_CHAIR_INPUT.get());
      event.register((KeyMapping)TOGGLE_CONTROL_CHAIR_VIEW_LOCK.get());
      event.register((KeyMapping)RESET_CONTROL_CHAIR_VIEW.get());
      event.register((KeyMapping)OPEN_CONTROL_CHAIR_BINDINGS.get());
   }
}
