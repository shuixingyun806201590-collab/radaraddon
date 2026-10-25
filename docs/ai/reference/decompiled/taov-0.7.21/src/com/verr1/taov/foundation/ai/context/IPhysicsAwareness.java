package com.verr1.taov.foundation.ai.context;

import com.verr1.controlcraft.utils.MathUtils;
import com.verr1.taov.foundation.debug.TaovDebugUtils;
import java.awt.Color;
import java.util.Objects;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public interface IPhysicsAwareness {
   Vector3dc currentVelocity();

   Vector3dc currentPosition();

   Vector3dc currentGeometryPosition();

   Vector3dc currentAngularVelocity();

   Vector3dc currentFront();

   Quaterniondc currentQuaternion();

   default int hashToken(int index) {
      return this.hashCode() ^ Objects.hash(index);
   }

   default void renderDirection(Vector3dc direction, double length, double size, int token, Color color) {
      Vector3dc start = this.currentPosition();
      Vector3dc end = MathUtils.nonNan(direction.normalize(new Vector3d())).mul(length).add(start);
      TaovDebugUtils.safeRenderLine(start, end, size, this.hashToken(token), color);
   }

   default void renderDirectionBox(Vector3dc direction, double length, double size, int token, Color color) {
      Vector3dc start = this.currentPosition();
      Vector3dc end = MathUtils.nonNan(direction.normalize(new Vector3d())).mul(length).add(start);
      TaovDebugUtils.safeRenderBox(end, this.hashToken(token), color, 1);
   }

   default void renderDirection(Vector3dc direction, int token, Color color) {
      this.renderDirection(direction, 12.0, 0.5, token, color);
   }

   default void renderDirectionBox(Vector3dc direction, int token, Color color) {
      this.renderDirectionBox(direction, 12.0, 0.5, token, color);
   }
}
