package com.verr1.taov.foundation.ai.pathing.astart;

import com.verr1.taov.foundation.ai.pathing.ICoroutine;
import com.verr1.taov.foundation.ai.pathing.data.AstarResultV1;

public interface IAstarCoroutine extends ICoroutine<AstarResultV1> {
   AstarResultV1 resume(int var1);

   @Override
   int count();
}
