package com.verr1.controlcraft.foundation.input;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.util.Arrays;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

public final class ControlChairGamepadManager {
   private static final GLFWGamepadState GLFW_STATE = GLFWGamepadState.create();
   private static volatile ControlChairGamepadManager.Snapshot snapshot = ControlChairGamepadManager.Snapshot.disconnected();

   private ControlChairGamepadManager() {
   }

   public static void poll() {
      for (int joystick = 0; joystick <= 15; joystick++) {
         if (GLFW.glfwJoystickPresent(joystick)) {
            if (GLFW.glfwJoystickIsGamepad(joystick) && GLFW.glfwGetGamepadState(joystick, GLFW_STATE)) {
               boolean[] buttons = new boolean[15];
               float[] axes = new float[6];

               for (int button = 0; button < buttons.length; button++) {
                  buttons[button] = GLFW_STATE.buttons(button) == 1;
               }

               for (int axis = 0; axis < axes.length; axis++) {
                  axes[axis] = GLFW_STATE.axes(axis);
               }

               snapshot = new ControlChairGamepadManager.Snapshot(true, true, joystick, GLFW.glfwGetGamepadName(joystick), buttons, axes);
               return;
            }

            ByteBuffer rawButtons = GLFW.glfwGetJoystickButtons(joystick);
            FloatBuffer rawAxes = GLFW.glfwGetJoystickAxes(joystick);
            if (rawButtons != null || rawAxes != null) {
               boolean[] buttons = new boolean[rawButtons == null ? 0 : rawButtons.remaining()];
               float[] axes = new float[rawAxes == null ? 0 : rawAxes.remaining()];

               for (int button = 0; button < buttons.length; button++) {
                  buttons[button] = rawButtons.get(button) == 1;
               }

               for (int axis = 0; axis < axes.length; axis++) {
                  axes[axis] = rawAxes.get(axis);
               }

               snapshot = new ControlChairGamepadManager.Snapshot(true, false, joystick, GLFW.glfwGetJoystickName(joystick), buttons, axes);
               return;
            }
         }
      }

      snapshot = ControlChairGamepadManager.Snapshot.disconnected();
   }

   public static ControlChairGamepadManager.Snapshot snapshot() {
      return snapshot;
   }

   public static String buttonLabel(int button) {
      return switch (button) {
         case 0 -> "Pad A";
         case 1 -> "Pad B";
         case 2 -> "Pad X";
         case 3 -> "Pad Y";
         case 4 -> "Pad LB";
         case 5 -> "Pad RB";
         case 6 -> "Pad Back";
         case 7 -> "Pad Start";
         case 8 -> "Pad Guide";
         case 9 -> "Pad LS";
         case 10 -> "Pad RS";
         case 11 -> "Pad Up";
         case 12 -> "Pad Right";
         case 13 -> "Pad Down";
         case 14 -> "Pad Left";
         default -> "Pad Button " + button;
      };
   }

   public static String axisLabel(int axis) {
      return switch (axis) {
         case 0 -> "Pad LX";
         case 1 -> "Pad LY";
         case 2 -> "Pad RX";
         case 3 -> "Pad RY";
         case 4 -> "Pad LT";
         case 5 -> "Pad RT";
         default -> "Pad Axis " + axis;
      };
   }

   public static record Snapshot(boolean connected, boolean mappedGamepad, int joystickId, @Nullable String name, boolean[] buttons, float[] axes) {
      public static ControlChairGamepadManager.Snapshot disconnected() {
         return new ControlChairGamepadManager.Snapshot(false, false, -1, null, new boolean[0], new float[0]);
      }

      public boolean buttonDown(int button) {
         return button >= 0 && button < this.buttons.length && this.buttons[button];
      }

      public float axisValue(int axis) {
         return axis >= 0 && axis < this.axes.length ? this.axes[axis] : 0.0F;
      }

      public ControlChairGamepadManager.Snapshot copy() {
         return new ControlChairGamepadManager.Snapshot(
            this.connected,
            this.mappedGamepad,
            this.joystickId,
            this.name,
            Arrays.copyOf(this.buttons, this.buttons.length),
            Arrays.copyOf(this.axes, this.axes.length)
         );
      }
   }
}
