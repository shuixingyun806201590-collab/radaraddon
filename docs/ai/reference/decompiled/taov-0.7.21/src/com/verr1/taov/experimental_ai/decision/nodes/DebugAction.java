package com.verr1.taov.experimental_ai.decision.nodes;

import com.verr1.taov.experimental_ai.debug.AirDebugTraceService;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.Status;
import com.verr1.taov.unstable.ai.core.nodes.Action;
import org.jetbrains.annotations.Nullable;

public abstract class DebugAction extends Action {
   protected final AirDecisionRuntime runtime;

   protected DebugAction(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   public final Status execute(Blackboard blackboard) {
      Status status = this.performDebug(blackboard);
      this.traceStatus(status, blackboard);
      return status;
   }

   @Override
   protected final Status perform(Blackboard blackboard) {
      return this.performDebug(blackboard);
   }

   protected abstract Status performDebug(Blackboard var1);

   protected String debugKey() {
      return this.getClass().getSimpleName();
   }

   protected int statusLevel() {
      return 2;
   }

   protected String[] statusMessages(Status status, Blackboard blackboard) {
      return new String[0];
   }

   protected final void traceDetail(String key, @Nullable Object value, String... messages) {
      AirDebugTraceService trace = this.trace();
      if (trace != null) {
         trace.scope("decision.action").observe(1, this.debugKey() + "." + key, value, messages);
      }
   }

   protected final void traceEvent(String key, String... messages) {
      AirDebugTraceService trace = this.trace();
      if (trace != null) {
         trace.scope("decision.action").event(3, this.debugKey() + "." + key, messages);
      }
   }

   private void traceStatus(Status status, Blackboard blackboard) {
      AirDebugTraceService trace = this.trace();
      if (trace != null) {
         trace.scope("decision.action").observe(this.statusLevel(), this.debugKey() + ".status", status, this.statusMessages(status, blackboard));
      }
   }

   @Nullable
   private AirDebugTraceService trace() {
      return this.runtime.entity() == null ? null : this.runtime.entity().debugTrace();
   }
}
