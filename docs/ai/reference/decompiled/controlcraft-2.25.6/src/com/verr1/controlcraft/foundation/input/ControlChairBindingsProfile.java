package com.verr1.controlcraft.foundation.input;

import com.google.gson.JsonObject;
import java.util.EnumMap;

public final class ControlChairBindingsProfile {
   public static final double MIN_SENSITIVITY = 0.1;
   public static final double MAX_SENSITIVITY = 5.0;
   public static final double DEFAULT_SENSITIVITY = 1.0;
   private final EnumMap<ControlChairAxis, ControlChairBindingsProfile.AxisBindings> axisBindings = new EnumMap<>(ControlChairAxis.class);
   private final EnumMap<ControlChairButton, ControlChairBindingsProfile.ButtonBindings> buttonBindings = new EnumMap<>(ControlChairButton.class);

   public ControlChairBindingsProfile() {
      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         this.axisBindings.put(axis, ControlChairBindingsProfile.AxisBindings.unbound());
      }

      for (ControlChairButton button : ControlChairButton.VALUES) {
         this.buttonBindings.put(button, ControlChairBindingsProfile.ButtonBindings.unbound());
      }
   }

   public static ControlChairBindingsProfile defaults() {
      ControlChairBindingsProfile profile = new ControlChairBindingsProfile();
      profile.setDirectionAnalogBinding(ControlChairBindingsProfile.AxisDirection.YAW_POS, ControlChairBindingsProfile.AnalogBinding.mouseYawPositive());
      profile.setDirectionAnalogBinding(ControlChairBindingsProfile.AxisDirection.YAW_NEG, ControlChairBindingsProfile.AnalogBinding.mouseYawNegative());
      profile.setDirectionAnalogBinding(ControlChairBindingsProfile.AxisDirection.PITCH_POS, ControlChairBindingsProfile.AnalogBinding.mousePitchPositive());
      profile.setDirectionAnalogBinding(ControlChairBindingsProfile.AxisDirection.PITCH_NEG, ControlChairBindingsProfile.AnalogBinding.mousePitchNegative());
      profile.setDirectionButtonBinding(ControlChairBindingsProfile.AxisDirection.ROLL_POS, ControlChairBindingsProfile.DigitalBinding.key(69));
      profile.setDirectionButtonBinding(ControlChairBindingsProfile.AxisDirection.ROLL_NEG, ControlChairBindingsProfile.DigitalBinding.key(81));
      profile.setDirectionButtonBinding(ControlChairBindingsProfile.AxisDirection.THRUST_POS, ControlChairBindingsProfile.DigitalBinding.key(87));
      profile.setDirectionButtonBinding(ControlChairBindingsProfile.AxisDirection.THRUST_NEG, ControlChairBindingsProfile.DigitalBinding.key(83));
      profile.setButtonBindings(
         ControlChairButton.B0,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.mouse(0), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B1,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.mouse(1), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B2,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(32), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B3,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(340), ControlChairBindingsProfile.DigitalBinding.key(344)
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B4,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(341), ControlChairBindingsProfile.DigitalBinding.key(345)
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B5,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.mouse(2), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B6,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(87), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B7,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(83), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B8,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(65), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B9,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(68), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B10,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(81), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      profile.setButtonBindings(
         ControlChairButton.B11,
         new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.key(69), ControlChairBindingsProfile.DigitalBinding.unbound()
         )
      );
      return profile;
   }

   public ControlChairBindingsProfile copy() {
      ControlChairBindingsProfile copy = new ControlChairBindingsProfile();

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         copy.axisBindings.put(axis, this.axisBindings.get(axis).copy());
      }

      for (ControlChairButton button : ControlChairButton.VALUES) {
         copy.buttonBindings.put(button, this.buttonBindings.get(button).copy());
      }

      return copy;
   }

   public ControlChairBindingsProfile.AxisBindings axisBindings(ControlChairAxis axis) {
      return this.axisBindings.get(axis);
   }

   public ControlChairBindingsProfile.DirectionBinding directionBinding(ControlChairBindingsProfile.AxisDirection direction) {
      ControlChairBindingsProfile.AxisBindings axis = this.axisBindings(direction.axis());
      return direction.positive() ? axis.positive() : axis.negative();
   }

   public double axisSensitivity(ControlChairAxis axis) {
      return this.axisBindings(axis).sensitivity();
   }

   public ControlChairBindingsProfile.ButtonBindings buttonBindings(ControlChairButton button) {
      return this.buttonBindings.get(button);
   }

   public void setDirectionAnalogBinding(ControlChairBindingsProfile.AxisDirection direction, ControlChairBindingsProfile.AnalogBinding binding) {
      ControlChairBindingsProfile.AxisBindings current = this.axisBindings(direction.axis());
      ControlChairBindingsProfile.DirectionBinding nextDirection = this.directionBinding(direction).withAnalogBinding(binding);
      this.axisBindings.put(direction.axis(), direction.positive() ? current.withPositive(nextDirection) : current.withNegative(nextDirection));
   }

   public void setDirectionButtonBinding(ControlChairBindingsProfile.AxisDirection direction, ControlChairBindingsProfile.DigitalBinding binding) {
      ControlChairBindingsProfile.AxisBindings current = this.axisBindings(direction.axis());
      ControlChairBindingsProfile.DirectionBinding nextDirection = this.directionBinding(direction).withButtonBinding(binding);
      this.axisBindings.put(direction.axis(), direction.positive() ? current.withPositive(nextDirection) : current.withNegative(nextDirection));
   }

   public void setAxisSensitivity(ControlChairAxis axis, double sensitivity) {
      this.axisBindings.put(axis, this.axisBindings(axis).withSensitivity(sensitivity));
   }

   public void setButtonPrimaryBinding(ControlChairButton button, ControlChairBindingsProfile.DigitalBinding binding) {
      ControlChairBindingsProfile.ButtonBindings current = this.buttonBindings(button);
      this.buttonBindings.put(button, new ControlChairBindingsProfile.ButtonBindings(binding, current.secondary()));
   }

   public void setButtonSecondaryBinding(ControlChairButton button, ControlChairBindingsProfile.DigitalBinding binding) {
      ControlChairBindingsProfile.ButtonBindings current = this.buttonBindings(button);
      this.buttonBindings.put(button, new ControlChairBindingsProfile.ButtonBindings(current.primary(), binding));
   }

   public void setButtonBindings(ControlChairButton button, ControlChairBindingsProfile.ButtonBindings bindings) {
      this.buttonBindings.put(button, bindings);
   }

   public JsonObject toJson() {
      JsonObject root = new JsonObject();
      JsonObject axes = new JsonObject();
      JsonObject buttons = new JsonObject();

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         axes.add(axis.serializedName(), this.axisBindings(axis).toJson());
      }

      for (ControlChairButton button : ControlChairButton.VALUES) {
         buttons.add(button.serializedName(), this.buttonBindings(button).toJson());
      }

      root.add("axes", axes);
      root.add("buttons", buttons);
      return root;
   }

   public static ControlChairBindingsProfile fromJson(JsonObject root) {
      ControlChairBindingsProfile profile = defaults();
      if (root == null) {
         return profile;
      } else {
         if (root.has("axes") && root.get("axes").isJsonObject()) {
            JsonObject axes = root.getAsJsonObject("axes");

            for (ControlChairAxis axis : ControlChairAxis.VALUES) {
               if (axes.has(axis.serializedName()) && axes.get(axis.serializedName()).isJsonObject()) {
                  profile.axisBindings.put(axis, ControlChairBindingsProfile.AxisBindings.fromJson(axes.getAsJsonObject(axis.serializedName())));
               } else {
                  ControlChairBindingsProfile.AxisBindings legacy = legacyAxisBindings(axes, axis);
                  if (legacy != null) {
                     profile.axisBindings.put(axis, legacy);
                  }
               }
            }
         }

         if (root.has("buttons") && root.get("buttons").isJsonObject()) {
            JsonObject buttons = root.getAsJsonObject("buttons");

            for (ControlChairButton button : ControlChairButton.VALUES) {
               if (buttons.has(button.serializedName()) && buttons.get(button.serializedName()).isJsonObject()) {
                  profile.buttonBindings.put(button, ControlChairBindingsProfile.ButtonBindings.fromJson(buttons.getAsJsonObject(button.serializedName())));
               }
            }
         }

         return profile;
      }
   }

   private static ControlChairBindingsProfile.AxisBindings legacyAxisBindings(JsonObject legacyAxes, ControlChairAxis axis) {
      String positiveKey;
      String negativeKey;
      switch (axis) {
         case YAW:
            positiveKey = "yaw_pos";
            negativeKey = "yaw_neg";
            break;
         case PITCH:
            positiveKey = "pitch_pos";
            negativeKey = "pitch_neg";
            break;
         case ROLL:
            positiveKey = "roll_pos";
            negativeKey = "roll_neg";
            break;
         case THRUST:
            positiveKey = "throttle";
            negativeKey = "brake";
            break;
         default:
            throw new IllegalStateException("Unexpected value: " + axis);
      }

      JsonObject positive = legacyDirectionObject(legacyAxes, positiveKey);
      JsonObject negative = legacyDirectionObject(legacyAxes, negativeKey);
      return positive == null && negative == null
         ? null
         : new ControlChairBindingsProfile.AxisBindings(
            positive == null ? ControlChairBindingsProfile.DirectionBinding.unbound() : ControlChairBindingsProfile.DirectionBinding.fromLegacyJson(positive),
            negative == null ? ControlChairBindingsProfile.DirectionBinding.unbound() : ControlChairBindingsProfile.DirectionBinding.fromLegacyJson(negative),
            1.0
         );
   }

   private static JsonObject legacyDirectionObject(JsonObject axes, String key) {
      return axes.has(key) && axes.get(key).isJsonObject() ? axes.getAsJsonObject(key) : null;
   }

   public static double clampSensitivity(double sensitivity) {
      return Math.max(0.1, Math.min(5.0, sensitivity));
   }

   private static <T extends Enum<T>> T safeEnum(Class<T> clazz, String name, T fallback) {
      try {
         return Enum.valueOf(clazz, name);
      } catch (IllegalArgumentException var4) {
         return fallback;
      }
   }

   public static record AnalogBinding(ControlChairBindingsProfile.AnalogBindingType type, int code) {
      public static ControlChairBindingsProfile.AnalogBinding unbound() {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.NONE, -1);
      }

      public static ControlChairBindingsProfile.AnalogBinding gamepadAxisPositive(int axis) {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.GAMEPAD_AXIS_POSITIVE, axis);
      }

      public static ControlChairBindingsProfile.AnalogBinding gamepadAxisNegative(int axis) {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.GAMEPAD_AXIS_NEGATIVE, axis);
      }

      public static ControlChairBindingsProfile.AnalogBinding mouseYawPositive() {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.MOUSE_YAW_POSITIVE, -1);
      }

      public static ControlChairBindingsProfile.AnalogBinding mouseYawNegative() {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.MOUSE_YAW_NEGATIVE, -1);
      }

      public static ControlChairBindingsProfile.AnalogBinding mousePitchPositive() {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.MOUSE_PITCH_POSITIVE, -1);
      }

      public static ControlChairBindingsProfile.AnalogBinding mousePitchNegative() {
         return new ControlChairBindingsProfile.AnalogBinding(ControlChairBindingsProfile.AnalogBindingType.MOUSE_PITCH_NEGATIVE, -1);
      }

      public boolean isBound() {
         return this.type != ControlChairBindingsProfile.AnalogBindingType.NONE;
      }

      public JsonObject toJson() {
         JsonObject object = new JsonObject();
         object.addProperty("type", this.type.name());
         object.addProperty("code", this.code);
         return object;
      }

      public static ControlChairBindingsProfile.AnalogBinding fromJson(JsonObject object) {
         ControlChairBindingsProfile.AnalogBindingType type = object.has("type")
            ? ControlChairBindingsProfile.safeEnum(
               ControlChairBindingsProfile.AnalogBindingType.class, object.get("type").getAsString(), ControlChairBindingsProfile.AnalogBindingType.NONE
            )
            : ControlChairBindingsProfile.AnalogBindingType.NONE;
         int code = object.has("code") ? object.get("code").getAsInt() : -1;
         return new ControlChairBindingsProfile.AnalogBinding(type, code);
      }
   }

   public static enum AnalogBindingType {
      NONE,
      GAMEPAD_AXIS_POSITIVE,
      GAMEPAD_AXIS_NEGATIVE,
      MOUSE_YAW_POSITIVE,
      MOUSE_YAW_NEGATIVE,
      MOUSE_PITCH_POSITIVE,
      MOUSE_PITCH_NEGATIVE;
   }

   public static record AxisBindings(
      ControlChairBindingsProfile.DirectionBinding positive, ControlChairBindingsProfile.DirectionBinding negative, double sensitivity
   ) {
      public AxisBindings(ControlChairBindingsProfile.DirectionBinding positive, ControlChairBindingsProfile.DirectionBinding negative, double sensitivity) {
         sensitivity = ControlChairBindingsProfile.clampSensitivity(sensitivity);
         this.positive = positive;
         this.negative = negative;
         this.sensitivity = sensitivity;
      }

      public static ControlChairBindingsProfile.AxisBindings unbound() {
         return new ControlChairBindingsProfile.AxisBindings(
            ControlChairBindingsProfile.DirectionBinding.unbound(), ControlChairBindingsProfile.DirectionBinding.unbound(), 1.0
         );
      }

      public ControlChairBindingsProfile.AxisBindings copy() {
         return new ControlChairBindingsProfile.AxisBindings(this.positive.copy(), this.negative.copy(), this.sensitivity);
      }

      public ControlChairBindingsProfile.AxisBindings withPositive(ControlChairBindingsProfile.DirectionBinding binding) {
         return new ControlChairBindingsProfile.AxisBindings(binding, this.negative, this.sensitivity);
      }

      public ControlChairBindingsProfile.AxisBindings withNegative(ControlChairBindingsProfile.DirectionBinding binding) {
         return new ControlChairBindingsProfile.AxisBindings(this.positive, binding, this.sensitivity);
      }

      public ControlChairBindingsProfile.AxisBindings withSensitivity(double sensitivity) {
         return new ControlChairBindingsProfile.AxisBindings(this.positive, this.negative, sensitivity);
      }

      public JsonObject toJson() {
         JsonObject object = new JsonObject();
         object.add("positive", this.positive.toJson());
         object.add("negative", this.negative.toJson());
         object.addProperty("sensitivity", this.sensitivity);
         return object;
      }

      public static ControlChairBindingsProfile.AxisBindings fromJson(JsonObject object) {
         ControlChairBindingsProfile.DirectionBinding positive = object.has("positive") && object.get("positive").isJsonObject()
            ? ControlChairBindingsProfile.DirectionBinding.fromJson(object.getAsJsonObject("positive"))
            : ControlChairBindingsProfile.DirectionBinding.unbound();
         ControlChairBindingsProfile.DirectionBinding negative = object.has("negative") && object.get("negative").isJsonObject()
            ? ControlChairBindingsProfile.DirectionBinding.fromJson(object.getAsJsonObject("negative"))
            : ControlChairBindingsProfile.DirectionBinding.unbound();
         double sensitivity = object.has("sensitivity") ? object.get("sensitivity").getAsDouble() : 1.0;
         return new ControlChairBindingsProfile.AxisBindings(positive, negative, sensitivity);
      }
   }

   public static enum AxisDirection {
      YAW_POS(ControlChairAxis.YAW, true, "yaw_pos", "Yaw +"),
      YAW_NEG(ControlChairAxis.YAW, false, "yaw_neg", "Yaw -"),
      PITCH_POS(ControlChairAxis.PITCH, true, "pitch_pos", "Pitch +"),
      PITCH_NEG(ControlChairAxis.PITCH, false, "pitch_neg", "Pitch -"),
      ROLL_POS(ControlChairAxis.ROLL, true, "roll_pos", "Roll +"),
      ROLL_NEG(ControlChairAxis.ROLL, false, "roll_neg", "Roll -"),
      THRUST_POS(ControlChairAxis.THRUST, true, "thrust_pos", "Thrust +"),
      THRUST_NEG(ControlChairAxis.THRUST, false, "thrust_neg", "Thrust -");

      public static final ControlChairBindingsProfile.AxisDirection[] VALUES = values();
      private final ControlChairAxis axis;
      private final boolean positive;
      private final String serializedName;
      private final String displayName;

      private AxisDirection(ControlChairAxis axis, boolean positive, String serializedName, String displayName) {
         this.axis = axis;
         this.positive = positive;
         this.serializedName = serializedName;
         this.displayName = displayName;
      }

      public ControlChairAxis axis() {
         return this.axis;
      }

      public boolean positive() {
         return this.positive;
      }

      public String serializedName() {
         return this.serializedName;
      }

      public String displayName() {
         return this.displayName;
      }
   }

   public static record ButtonBindings(ControlChairBindingsProfile.DigitalBinding primary, ControlChairBindingsProfile.DigitalBinding secondary) {
      public static ControlChairBindingsProfile.ButtonBindings unbound() {
         return new ControlChairBindingsProfile.ButtonBindings(
            ControlChairBindingsProfile.DigitalBinding.unbound(), ControlChairBindingsProfile.DigitalBinding.unbound()
         );
      }

      public ControlChairBindingsProfile.ButtonBindings copy() {
         return new ControlChairBindingsProfile.ButtonBindings(this.primary, this.secondary);
      }

      public JsonObject toJson() {
         JsonObject object = new JsonObject();
         object.add("primary", this.primary.toJson());
         object.add("secondary", this.secondary.toJson());
         return object;
      }

      public static ControlChairBindingsProfile.ButtonBindings fromJson(JsonObject object) {
         ControlChairBindingsProfile.DigitalBinding primary = object.has("primary") && object.get("primary").isJsonObject()
            ? ControlChairBindingsProfile.DigitalBinding.fromJson(object.getAsJsonObject("primary"))
            : ControlChairBindingsProfile.DigitalBinding.unbound();
         ControlChairBindingsProfile.DigitalBinding secondary = object.has("secondary") && object.get("secondary").isJsonObject()
            ? ControlChairBindingsProfile.DigitalBinding.fromJson(object.getAsJsonObject("secondary"))
            : ControlChairBindingsProfile.DigitalBinding.unbound();
         return new ControlChairBindingsProfile.ButtonBindings(primary, secondary);
      }
   }

   public static record DigitalBinding(ControlChairBindingsProfile.DigitalBindingType type, int code) {
      public static ControlChairBindingsProfile.DigitalBinding unbound() {
         return new ControlChairBindingsProfile.DigitalBinding(ControlChairBindingsProfile.DigitalBindingType.NONE, -1);
      }

      public static ControlChairBindingsProfile.DigitalBinding key(int key) {
         return new ControlChairBindingsProfile.DigitalBinding(ControlChairBindingsProfile.DigitalBindingType.KEYBOARD_KEY, key);
      }

      public static ControlChairBindingsProfile.DigitalBinding mouse(int button) {
         return new ControlChairBindingsProfile.DigitalBinding(ControlChairBindingsProfile.DigitalBindingType.MOUSE_BUTTON, button);
      }

      public static ControlChairBindingsProfile.DigitalBinding gamepad(int button) {
         return new ControlChairBindingsProfile.DigitalBinding(ControlChairBindingsProfile.DigitalBindingType.GAMEPAD_BUTTON, button);
      }

      public boolean isBound() {
         return this.type != ControlChairBindingsProfile.DigitalBindingType.NONE;
      }

      public JsonObject toJson() {
         JsonObject object = new JsonObject();
         object.addProperty("type", this.type.name());
         object.addProperty("code", this.code);
         return object;
      }

      public static ControlChairBindingsProfile.DigitalBinding fromJson(JsonObject object) {
         ControlChairBindingsProfile.DigitalBindingType type = object.has("type")
            ? ControlChairBindingsProfile.safeEnum(
               ControlChairBindingsProfile.DigitalBindingType.class, object.get("type").getAsString(), ControlChairBindingsProfile.DigitalBindingType.NONE
            )
            : ControlChairBindingsProfile.DigitalBindingType.NONE;
         int code = object.has("code") ? object.get("code").getAsInt() : -1;
         return new ControlChairBindingsProfile.DigitalBinding(type, code);
      }
   }

   public static enum DigitalBindingType {
      NONE,
      KEYBOARD_KEY,
      MOUSE_BUTTON,
      GAMEPAD_BUTTON;
   }

   public static record DirectionBinding(ControlChairBindingsProfile.AnalogBinding analogBinding, ControlChairBindingsProfile.DigitalBinding buttonBinding) {
      public static ControlChairBindingsProfile.DirectionBinding unbound() {
         return new ControlChairBindingsProfile.DirectionBinding(
            ControlChairBindingsProfile.AnalogBinding.unbound(), ControlChairBindingsProfile.DigitalBinding.unbound()
         );
      }

      public ControlChairBindingsProfile.DirectionBinding copy() {
         return new ControlChairBindingsProfile.DirectionBinding(this.analogBinding, this.buttonBinding);
      }

      public ControlChairBindingsProfile.DirectionBinding withAnalogBinding(ControlChairBindingsProfile.AnalogBinding binding) {
         return new ControlChairBindingsProfile.DirectionBinding(binding, this.buttonBinding);
      }

      public ControlChairBindingsProfile.DirectionBinding withButtonBinding(ControlChairBindingsProfile.DigitalBinding binding) {
         return new ControlChairBindingsProfile.DirectionBinding(this.analogBinding, binding);
      }

      public JsonObject toJson() {
         JsonObject object = new JsonObject();
         object.add("analog", this.analogBinding.toJson());
         object.add("button", this.buttonBinding.toJson());
         return object;
      }

      public static ControlChairBindingsProfile.DirectionBinding fromJson(JsonObject object) {
         ControlChairBindingsProfile.AnalogBinding analog = object.has("analog") && object.get("analog").isJsonObject()
            ? ControlChairBindingsProfile.AnalogBinding.fromJson(object.getAsJsonObject("analog"))
            : ControlChairBindingsProfile.AnalogBinding.unbound();
         ControlChairBindingsProfile.DigitalBinding button = object.has("button") && object.get("button").isJsonObject()
            ? ControlChairBindingsProfile.DigitalBinding.fromJson(object.getAsJsonObject("button"))
            : ControlChairBindingsProfile.DigitalBinding.unbound();
         return new ControlChairBindingsProfile.DirectionBinding(analog, button);
      }

      public static ControlChairBindingsProfile.DirectionBinding fromLegacyJson(JsonObject object) {
         return fromJson(object);
      }
   }
}
