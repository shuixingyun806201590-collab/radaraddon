package com.verr1.taov.experimental_ai.navigation;

import com.verr1.taov.experimental_ai.navigation.intent.api.AirIntentContext;
import com.verr1.taov.experimental_ai.navigation.intent.cycle.flat.FlatCommonIntentConfig;
import com.verr1.taov.experimental_ai.navigation.request.RequestBombRelease;
import com.verr1.taov.experimental_ai.navigation.request.RequestWeaponRelease;
import com.verr1.taov.experimental_ai.navigation.weapon.AirWeaponLeadSolution;
import com.verr1.taov.experimental_ai.util.VecMath;
import com.verr1.taov.experimental_ai.weapon.AirWeaponRole;
import com.verr1.taov.experimental_ai.weapon.AirWeaponView;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import com.verr1.taov.foundation.ai.context.air.IAirParamsContext;
import com.verr1.taov.foundation.vs.attachments.AIAirForceInducer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class AbstractWeaponTargetIntent extends AbstractFlatTargetIntent {
   protected AbstractWeaponTargetIntent(String targetKey, @Nullable FlatCommonIntentConfig commonConfig) {
      super(targetKey, commonConfig);
   }

   @Nullable
   protected AirWeaponView resolveWeapon(@NotNull AirIntentContext context, @NotNull AirWeaponRole role) {
      return context.entity().selectWeapon(role);
   }

   @NotNull
   protected Vector3d leadAimPoint(@NotNull INonNullAITarget target, @NotNull AirWeaponLeadSolution lead) {
      return new Vector3d(lead.leadReferencePoint());
   }

   @NotNull
   protected RequestWeaponRelease buildWeaponReleaseRequest(
      @NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead
   ) {
      return new RequestWeaponRelease(
         this.intentKey() + ":release:" + context.sense().gameTick(),
         context.sense().gameTick(),
         weapon.id(),
         weapon.role(),
         this.targetKey,
         lead.leadReferencePoint(),
         lead.timeToReference(),
         lead.axisError(),
         lead.lateralError(),
         this.guidanceDirectionInShip(weapon, lead.selfToLeadDirection()),
         lead.reason()
      );
   }

   @NotNull
   protected RequestBombRelease buildBombReleaseRequest(@NotNull AirIntentContext context, @NotNull AirWeaponView weapon, @NotNull AirWeaponLeadSolution lead) {
      return new RequestBombRelease(
         this.intentKey() + ":release:" + context.sense().gameTick(),
         context.sense().gameTick(),
         weapon.id(),
         this.targetKey,
         lead.projectileImpact(),
         lead.timeToReference(),
         lead.axisError(),
         lead.lateralError(),
         this.guidanceDirectionInShip(weapon, lead.selfToLeadDirection()),
         lead.reason()
      );
   }

   @NotNull
   protected Vector3d guidanceDirectionInShip(@NotNull AirWeaponView weapon, @NotNull Vector3dc worldDirection) {
      Vector3d inShip = new Matrix4d(weapon.mount().shipToWorld()).invert().transformDirection(worldDirection, new Vector3d());
      return VecMath.normalizeOrDefault(inShip, weapon.mount().headingInShip());
   }

   protected boolean isWeaponTurnDeadZone(
      @NotNull AirIntentContext context,
      @NotNull AirWeaponLeadSolution lead,
      double turnDeadZoneRadiusScale,
      double turnDeadZoneRearDotThreshold,
      boolean passReleaseWindowCheck
   ) {
      if (!lead.authoritativeReference()) {
         return false;
      } else {
         IAirParamsContext params = context.entity().controlParams().orElse(null);
         if (params != null && context.sense().quaternionToWorld() != null) {
            Vector3d selfPosition = new Vector3d(context.sense().position());
            Vector3d frontHorizontal = VecMath.horizontalizeOrDefault(context.sense().front(), context.sense().velocity());
            Vector3d velocityHorizontal = new Vector3d(context.sense().velocity().x(), 0.0, context.sense().velocity().z());
            if (velocityHorizontal.lengthSquared() < 1.0E-6) {
               velocityHorizontal = new Vector3d(frontHorizontal);
            } else {
               velocityHorizontal.normalize();
            }

            double leadDistance = VecMath.horizontalDistance(selfPosition, lead.leadReferencePoint());
            double impactDistance = VecMath.horizontalDistance(selfPosition, lead.projectileImpact());
            boolean passedReleaseDistance = !lead.releaseWindow() && leadDistance + 1.0E-6 < impactDistance;
            if (passedReleaseDistance && passReleaseWindowCheck) {
               return true;
            } else {
               Vector3d selfToLead = this.horizontalToward(selfPosition, lead.leadReferencePoint(), frontHorizontal);
               double rearDot = velocityHorizontal.dot(selfToLead);
               if (rearDot > turnDeadZoneRearDotThreshold) {
                  return false;
               } else {
                  double maxTurnRate = AIAirForceInducer.wm(
                     context.sense().velocity(), context.sense().angularVelocity(), context.sense().quaternionToWorld(), params
                  );
                  double speed = Math.max(new Vector3d(context.sense().velocity().x(), 0.0, context.sense().velocity().z()).length(), 0.001);
                  double turnRadius = speed / Math.max(maxTurnRate, 0.001);
                  double coneRadius = turnRadius * Math.max(0.0, turnDeadZoneRadiusScale);
                  return this.isInHorizontalLossCone(selfPosition, lead.leadReferencePoint(), frontHorizontal, coneRadius);
               }
            }
         } else {
            return false;
         }
      }
   }

   protected boolean isInHorizontalLossCone(@NotNull Vector3dc referencePoint, @NotNull Vector3dc point, @NotNull Vector3dc front, double coneRadius) {
      Vector3d relative = new Vector3d(point).sub(referencePoint).setComponent(1, 0.0);
      double distance = relative.length();
      double beta = distance > coneRadius ? Math.asin(coneRadius / (distance + 1.0E-8)) : Math.PI / 2;
      double gamma = relative.lengthSquared() < 1.0E-8 ? 0.0 : relative.angle(VecMath.horizontalizeOrDefault(front, front));
      return gamma > Math.PI - beta;
   }
}
