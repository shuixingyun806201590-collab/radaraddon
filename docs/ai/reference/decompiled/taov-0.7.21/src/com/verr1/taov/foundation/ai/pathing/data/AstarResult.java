package com.verr1.taov.foundation.ai.pathing.data;

import com.verr1.taov.foundation.ai.pathing.astart.Status;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record AstarResult<N extends GraphNode>(Status status, boolean found, @Nullable List<N> path) {
   @NotNull
   @Override
   public String toString() {
      return "AstarResult[status=" + this.status + ", found=" + this.found + ", path=" + this.path + "]";
   }
}
