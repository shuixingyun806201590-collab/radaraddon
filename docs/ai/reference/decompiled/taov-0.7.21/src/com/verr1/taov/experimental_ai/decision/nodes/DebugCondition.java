package com.verr1.taov.experimental_ai.decision.nodes;

import com.verr1.taov.experimental_ai.debug.AirDebugTraceService;
import com.verr1.taov.unstable.ai.core.Blackboard;
import com.verr1.taov.unstable.ai.core.nodes.Condition;
import org.jetbrains.annotations.Nullable;

public abstract class DebugCondition extends Condition {
   protected final AirDecisionRuntime runtime;

   protected DebugCondition(AirDecisionRuntime runtime) {
      this.runtime = runtime;
   }

   @Override
   public final boolean check(Blackboard blackboard) {
      boolean result = this.checkDebug(blackboard);
      this.traceResult(result, blackboard);
      return result;
   }

   protected abstract boolean checkDebug(Blackboard var1);

   protected String debugKey() {
      return this.getClass().getSimpleName();
   }

   protected int resultLevel() {
      return 1;
   }

   protected String[] resultMessages(boolean result, Blackboard blackboard) {
      return new String[0];
   }

   protected final void traceDetail(String key, @Nullable Object value, String... messages) {
      AirDebugTraceService trace = this.trace();
      if (trace != null) {
         trace.scope("decision.condition").observe(0, this.debugKey() + "." + key, value, messages);
      }
   }

   private void traceResult(boolean result, Blackboard blackboard) {
      AirDebugTraceService trace = this.trace();
      if (trace != null) {
         trace.scope("decision.condition").observe(this.resultLevel(), this.debugKey() + ".result", result, this.resultMessages(result, blackboard));
      }
   }

   @Nullable
   private AirDebugTraceService trace() {
      return this.runtime.entity() == null ? null : this.runtime.entity().debugTrace();
   }
}
