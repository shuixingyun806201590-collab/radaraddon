package com.verr1.controlcraft.foundation.input;

import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.foundation.managers.ClientControlChairManager;
import com.verr1.controlcraft.foundation.network.packets.specific.ControlChairInputPacket;
import com.verr1.controlcraft.registry.ControlCraftPackets;
import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

@OnlyIn(Dist.CLIENT)
public final class ControlChairClientInput {
   private static final long SEND_INTERVAL_NANOS = 16666667L;
   private static final long HEARTBEAT_NANOS = 100000000L;
   private static final long FULL_SNAPSHOT_NANOS = 1000000000L;
   private static final double AXIS_EPSILON = 1.0E-4;
   private static final double ANGLE_EPSILON = 0.001;
   private static final double MAX_MOUSE_RATE = 2000.0;
   private static final DoubleAdder MOUSE_X = new DoubleAdder();
   private static final DoubleAdder MOUSE_Y = new DoubleAdder();
   private static final Set<Integer> PRESSED_KEYS = ConcurrentHashMap.newKeySet();
   private static final Set<Integer> PRESSED_MOUSE_BUTTONS = ConcurrentHashMap.newKeySet();
   private static final AtomicBoolean STARTED = new AtomicBoolean(false);
   private static volatile boolean hasLockedMouseBaseline = false;
   private static volatile double lastLockedMouseX = 0.0;
   private static volatile double lastLockedMouseY = 0.0;
   private static volatile boolean running = false;
   @Nullable
   private static Thread senderThread = null;
   private static volatile ControlChairClientInput.RenderState renderState = ControlChairClientInput.RenderState.inactive();

   private ControlChairClientInput() {
   }

   public static void init() {
      if (STARTED.compareAndSet(false, true)) {
         running = true;
         Thread thread = new Thread(ControlChairClientInput::runSenderLoop, "ControlCraft-ControlChairClientInput");
         thread.setDaemon(true);
         thread.start();
         senderThread = thread;
      }
   }

   public static void stop() {
      running = false;
      Thread thread = senderThread;
      if (thread != null) {
         thread.interrupt();
      }

      senderThread = null;
      renderState = ControlChairClientInput.RenderState.inactive();
      clearTransientClientState();
   }

   public static ControlChairClientInput.RenderState renderState() {
      return renderState;
   }

   public static boolean onCapturedKeyInput(int key, boolean pressed) {
      updateSet(PRESSED_KEYS, key, pressed);
      return true;
   }

   public static boolean onCapturedMouseButton(int button, boolean pressed) {
      updateSet(PRESSED_MOUSE_BUTTONS, button, pressed);
      return true;
   }

   public static void captureMouseTurn(double dx, double dy) {
      resetMouseTurnBaseline();
      MOUSE_X.add(dx);
      MOUSE_Y.add(dy);
   }

   public static void captureLockedMouseTurn(double absoluteX, double absoluteY) {
      if (!hasLockedMouseBaseline) {
         hasLockedMouseBaseline = true;
         lastLockedMouseX = absoluteX;
         lastLockedMouseY = absoluteY;
      } else {
         MOUSE_X.add(absoluteX - lastLockedMouseX);
         MOUSE_Y.add(absoluteY - lastLockedMouseY);
         lastLockedMouseX = absoluteX;
         lastLockedMouseY = absoluteY;
      }
   }

   public static void clearCapturedInputState() {
      PRESSED_KEYS.clear();
      PRESSED_MOUSE_BUTTONS.clear();
      resetMouseTurnBaseline();
      drainMouse();
   }

   public static void resetMouseTurnBaseline() {
      hasLockedMouseBaseline = false;
      lastLockedMouseX = 0.0;
      lastLockedMouseY = 0.0;
   }

   private static void runSenderLoop() {
      long lastSampleAt = System.nanoTime();
      long lastSendAt = 0L;
      long lastFullSnapshotAt = 0L;
      long sequence = 0L;
      ControlChairClientInput.SentState lastSentState = ControlChairClientInput.SentState.empty();
      WorldBlockPos lastChairPos = null;
      boolean wasActive = false;

      while (running) {
         long now = System.nanoTime();
         long sampleDuration = Math.max(1L, now - lastSampleAt);
         lastSampleAt = now;
         ControlChairClientInput.Sample sample = sample(sampleDuration);
         updateRenderState(sample);
         if (!sample.active()) {
            if (wasActive) {
               if (hasConnection()) {
                  ControlChairInputDelta resetDelta = buildResetDelta(++sequence, lastSentState);
                  ControlCraftPackets.getChannel().sendToServer(new ControlChairInputPacket(resetDelta));
               }

               lastSendAt = now;
               lastFullSnapshotAt = now;
            }

            drainMouse();
            clearCapturedInputState();
            lastSentState = ControlChairClientInput.SentState.empty();
            lastChairPos = null;
            wasActive = false;
            parkUntilNextSample(now);
         } else {
            boolean chairChanged = lastChairPos == null || !lastChairPos.equals(sample.chairPos());
            boolean forceFull = !wasActive || chairChanged || now - lastFullSnapshotAt >= 1000000000L;
            ControlChairInputDelta delta = buildDelta(++sequence, sample, lastSentState, forceFull);
            boolean send = forceFull || hasPayload(delta, lastSentState) || now - lastSendAt >= 100000000L;
            if (send && hasConnection()) {
               ControlCraftPackets.getChannel().sendToServer(new ControlChairInputPacket(delta));
               lastSendAt = now;
               if (forceFull) {
                  lastFullSnapshotAt = now;
               }

               lastSentState = ControlChairClientInput.SentState.of(
                  sample.axes(), sample.heldButtonsMask(), sample.acceptingInput(), sample.thirdPersonView(), sample.viewYaw(), sample.viewPitch()
               );
               lastChairPos = sample.chairPos();
               wasActive = true;
            }

            parkUntilNextSample(now);
         }
      }
   }

   private static ControlChairClientInput.Sample sample(long sampleDurationNanos) {
      ClientControlChairManager.Snapshot snapshot = ClientControlChairManager.snapshot();
      double rawMouseX = MOUSE_X.sumThenReset();
      double rawMouseY = MOUSE_Y.sumThenReset();
      if (snapshot.active() && snapshot.chairPos() != null) {
         boolean acceptingInput = snapshot.acceptingInput();
         double[] axes = new double[ControlChairAxis.VALUES.length];
         long heldButtonsMask = 0L;
         if (acceptingInput) {
            ControlChairClientInput.MouseRates mouseRates = snapshot.viewLockActive()
               ? mouseRates(snapshot, sampleDurationNanos, rawMouseX, rawMouseY)
               : ControlChairClientInput.MouseRates.zero();
            ControlChairGamepadManager.Snapshot gamepad = ControlChairGamepadManager.snapshot();
            ControlChairBindingsProfile profile = ControlChairBindingsStore.current();
            axes[ControlChairAxis.YAW.ordinal()] = logicalAxisValue(profile.axisBindings(ControlChairAxis.YAW), gamepad, mouseRates);
            axes[ControlChairAxis.PITCH.ordinal()] = logicalAxisValue(profile.axisBindings(ControlChairAxis.PITCH), gamepad, mouseRates);
            axes[ControlChairAxis.ROLL.ordinal()] = logicalAxisValue(profile.axisBindings(ControlChairAxis.ROLL), gamepad, mouseRates);
            axes[ControlChairAxis.THRUST.ordinal()] = logicalAxisValue(profile.axisBindings(ControlChairAxis.THRUST), gamepad, mouseRates);
            heldButtonsMask = computeHeldButtonsMask(profile, gamepad);
         }

         return new ControlChairClientInput.Sample(
            true, snapshot.chairPos(), acceptingInput, snapshot.viewYaw(), snapshot.viewPitch(), snapshot.thirdPersonView(), axes, heldButtonsMask
         );
      } else {
         return ControlChairClientInput.Sample.inactive();
      }
   }

   private static long computeHeldButtonsMask(ControlChairBindingsProfile profile, ControlChairGamepadManager.Snapshot gamepad) {
      long mask = 0L;

      for (ControlChairButton button : ControlChairButton.VALUES) {
         ControlChairBindingsProfile.ButtonBindings bindings = profile.buttonBindings(button);
         if (isDigitalBindingDown(bindings.primary(), gamepad) || isDigitalBindingDown(bindings.secondary(), gamepad)) {
            mask |= button.mask();
         }
      }

      return mask;
   }

   private static double logicalAxisValue(
      ControlChairBindingsProfile.AxisBindings binding, ControlChairGamepadManager.Snapshot gamepad, ControlChairClientInput.MouseRates mouseRates
   ) {
      double positive = directionValue(binding.positive(), gamepad, mouseRates);
      double negative = directionValue(binding.negative(), gamepad, mouseRates);
      double sensitivity = binding.sensitivity();
      return Mth.m_14008_((positive - negative) * sensitivity, -sensitivity, sensitivity);
   }

   private static double directionValue(
      ControlChairBindingsProfile.DirectionBinding binding, ControlChairGamepadManager.Snapshot gamepad, ControlChairClientInput.MouseRates mouseRates
   ) {
      double analog = analogValue(binding.analogBinding(), gamepad, mouseRates);
      double digital = isDigitalBindingDown(binding.buttonBinding(), gamepad) ? 1.0 : 0.0;
      return clampUnit(Math.max(analog, digital));
   }

   private static double analogValue(
      ControlChairBindingsProfile.AnalogBinding binding, ControlChairGamepadManager.Snapshot gamepad, ControlChairClientInput.MouseRates mouseRates
   ) {
      if (!binding.isBound()) {
         return 0.0;
      } else {
         return switch (binding.type()) {
            case NONE -> 0.0;
            case GAMEPAD_AXIS_POSITIVE -> positiveGamepadAxisValue(gamepad, binding.code());
            case GAMEPAD_AXIS_NEGATIVE -> negativeGamepadAxisValue(gamepad, binding.code());
            case MOUSE_YAW_POSITIVE -> Math.max(mouseRates.yawRate(), 0.0);
            case MOUSE_YAW_NEGATIVE -> Math.max(-mouseRates.yawRate(), 0.0);
            case MOUSE_PITCH_POSITIVE -> Math.max(mouseRates.pitchRate(), 0.0);
            case MOUSE_PITCH_NEGATIVE -> Math.max(-mouseRates.pitchRate(), 0.0);
         };
      }
   }

   private static double positiveGamepadAxisValue(ControlChairGamepadManager.Snapshot gamepad, int axis) {
      double value = normalizedGamepadAxisValue(gamepad, axis);
      return isTriggerAxis(gamepad, axis) ? value : Math.max(value, 0.0);
   }

   private static double negativeGamepadAxisValue(ControlChairGamepadManager.Snapshot gamepad, int axis) {
      return isTriggerAxis(gamepad, axis) ? 0.0 : Math.max(-normalizedGamepadAxisValue(gamepad, axis), 0.0);
   }

   private static double normalizedGamepadAxisValue(ControlChairGamepadManager.Snapshot gamepad, int axis) {
      double raw = (double)gamepad.axisValue(axis);
      if (isTriggerAxis(gamepad, axis)) {
         raw = (raw + 1.0) * 0.5;
         return Mth.m_14008_(raw, 0.0, 1.0);
      } else {
         return Mth.m_14008_(raw, -1.0, 1.0);
      }
   }

   private static boolean isTriggerAxis(ControlChairGamepadManager.Snapshot gamepad, int axis) {
      return gamepad.mappedGamepad() && (axis == 4 || axis == 5);
   }

   private static boolean isDigitalBindingDown(ControlChairBindingsProfile.DigitalBinding binding, ControlChairGamepadManager.Snapshot gamepad) {
      if (!binding.isBound()) {
         return false;
      } else {
         return switch (binding.type()) {
            case NONE -> false;
            case KEYBOARD_KEY -> isKeyDown(binding.code());
            case MOUSE_BUTTON -> PRESSED_MOUSE_BUTTONS.contains(binding.code());
            case GAMEPAD_BUTTON -> gamepad.buttonDown(binding.code());
         };
      }
   }

   private static boolean isKeyDown(int key) {
      return switch (key) {
         case 340, 344 -> PRESSED_KEYS.contains(340) || PRESSED_KEYS.contains(344);
         case 341, 345 -> PRESSED_KEYS.contains(341) || PRESSED_KEYS.contains(345);
         case 342, 346 -> PRESSED_KEYS.contains(342) || PRESSED_KEYS.contains(346);
         default -> PRESSED_KEYS.contains(key);
      };
   }

   private static ControlChairClientInput.MouseRates mouseRates(
      ClientControlChairManager.Snapshot snapshot, long sampleDurationNanos, double rawMouseX, double rawMouseY
   ) {
      double seconds = (double)sampleDurationNanos / 1.0E9;
      if (!(seconds <= 0.0) && !(seconds > 0.25)) {
         double scale = snapshot.mouseSensitivityScale() / seconds;
         double yawRate = Mth.m_14008_(rawMouseX * scale / 2000.0, -1.0, 1.0);
         double pitchRate = Mth.m_14008_(rawMouseY * scale * (snapshot.invertY() ? -1.0 : 1.0) / 2000.0, -1.0, 1.0);
         return new ControlChairClientInput.MouseRates(yawRate, pitchRate);
      } else {
         return ControlChairClientInput.MouseRates.zero();
      }
   }

   private static double clampUnit(double value) {
      return Mth.m_14008_(value, 0.0, 1.0);
   }

   private static void updateSet(Set<Integer> set, int code, boolean pressed) {
      if (pressed) {
         set.add(code);
      } else {
         set.remove(code);
      }
   }

   private static ControlChairInputDelta buildDelta(
      long sequence, ControlChairClientInput.Sample sample, ControlChairClientInput.SentState lastSentState, boolean forceFull
   ) {
      ControlChairInputDelta.Builder builder = ControlChairInputDelta.builder(sequence)
         .acceptingInput(sample.acceptingInput())
         .thirdPersonView(sample.thirdPersonView())
         .viewAngles((double)sample.viewYaw(), (double)sample.viewPitch());
      if (forceFull) {
         builder.fullSnapshot().heldButtonsMask(sample.heldButtonsMask());
      }

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         double next = sample.axes()[axis.ordinal()];
         double previous = lastSentState.axes()[axis.ordinal()];
         if (forceFull || Math.abs(next - previous) > 1.0E-4) {
            builder.axis(axis, next);
         }
      }

      long pressedButtonsMask = sample.heldButtonsMask() & ~lastSentState.heldButtonsMask();
      long releasedButtonsMask = lastSentState.heldButtonsMask() & ~sample.heldButtonsMask();
      builder.pressedButtonsMask(pressedButtonsMask);
      builder.releasedButtonsMask(releasedButtonsMask);
      return builder.build();
   }

   private static ControlChairInputDelta buildResetDelta(long sequence, ControlChairClientInput.SentState lastSentState) {
      ControlChairInputDelta.Builder builder = ControlChairInputDelta.builder(sequence)
         .acceptingInput(false)
         .thirdPersonView(lastSentState.thirdPersonView())
         .viewAngles((double)lastSentState.viewYaw(), (double)lastSentState.viewPitch())
         .fullSnapshot()
         .heldButtonsMask(0L)
         .releasedButtonsMask(lastSentState.heldButtonsMask());

      for (ControlChairAxis axis : ControlChairAxis.VALUES) {
         builder.axis(axis, 0.0);
      }

      return builder.build();
   }

   private static boolean hasPayload(ControlChairInputDelta delta, ControlChairClientInput.SentState lastSentState) {
      return !delta.axisUpdates().isEmpty()
         || delta.pressedButtonsMask() != 0L
         || delta.releasedButtonsMask() != 0L
         || delta.acceptingInput() != lastSentState.acceptingInput()
         || delta.thirdPersonView() != lastSentState.thirdPersonView()
         || Math.abs(delta.viewYaw() - (double)lastSentState.viewYaw()) > 0.001
         || Math.abs(delta.viewPitch() - (double)lastSentState.viewPitch()) > 0.001;
   }

   private static boolean hasConnection() {
      return ClientControlChairManager.snapshot().active() && ControlCraftPackets.getChannel() != null;
   }

   private static void parkUntilNextSample(long sampleStartNanos) {
      long remaining = 16666667L - (System.nanoTime() - sampleStartNanos);
      if (remaining > 0L) {
         LockSupport.parkNanos(remaining);
      }
   }

   private static void clearTransientClientState() {
      drainMouse();
      clearCapturedInputState();
   }

   private static void updateRenderState(ControlChairClientInput.Sample sample) {
      if (sample.active() && sample.chairPos() != null) {
         renderState = new ControlChairClientInput.RenderState(
            true, sample.chairPos(), sample.axes()[ControlChairAxis.ROLL.ordinal()], sample.axes()[ControlChairAxis.PITCH.ordinal()]
         );
      } else {
         renderState = ControlChairClientInput.RenderState.inactive();
      }
   }

   private static void drainMouse() {
      MOUSE_X.sumThenReset();
      MOUSE_Y.sumThenReset();
   }

   private static record MouseRates(double yawRate, double pitchRate) {
      private static ControlChairClientInput.MouseRates zero() {
         return new ControlChairClientInput.MouseRates(0.0, 0.0);
      }
   }

   public static record RenderState(boolean active, @Nullable WorldBlockPos chairPos, double roll, double pitch) {
      private static ControlChairClientInput.RenderState inactive() {
         return new ControlChairClientInput.RenderState(false, null, 0.0, 0.0);
      }
   }

   private static record Sample(
      boolean active,
      @Nullable WorldBlockPos chairPos,
      boolean acceptingInput,
      float viewYaw,
      float viewPitch,
      boolean thirdPersonView,
      double[] axes,
      long heldButtonsMask
   ) {
      private static ControlChairClientInput.Sample inactive() {
         return new ControlChairClientInput.Sample(false, null, false, 0.0F, 0.0F, false, new double[ControlChairAxis.VALUES.length], 0L);
      }
   }

   private static record SentState(double[] axes, long heldButtonsMask, boolean acceptingInput, boolean thirdPersonView, float viewYaw, float viewPitch) {
      private static ControlChairClientInput.SentState empty() {
         return new ControlChairClientInput.SentState(new double[ControlChairAxis.VALUES.length], 0L, false, false, 0.0F, 0.0F);
      }

      private static ControlChairClientInput.SentState of(
         double[] axes, long heldButtonsMask, boolean acceptingInput, boolean thirdPersonView, float viewYaw, float viewPitch
      ) {
         return new ControlChairClientInput.SentState(Arrays.copyOf(axes, axes.length), heldButtonsMask, acceptingInput, thirdPersonView, viewYaw, viewPitch);
      }
   }
}
