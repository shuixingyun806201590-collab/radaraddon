package com.verr1.taov.foundation.ai.pathing.data;

import com.verr1.taov.foundation.ai.pathing.astart.AstarCoroutineV1;
import com.verr1.taov.foundation.ai.pathing.astart.Status;
import com.verr1.taov.unstable.pathing.path.IPath;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record AstarResultV1<N extends GraphNode>(Status status, boolean found, @Nullable List<GridNode> path) {
   @Nullable
   public IPath toPath(int gs, int yLevel) {
      return AstarCoroutineV1.toPath(this.path, gs, yLevel);
   }

   @NotNull
   public IPath toPathOrThrow(int gs, int yLevel) {
      return Optional.ofNullable(this.toPath(gs, yLevel)).orElseThrow();
   }

   @Override
   public String toString() {
      return "AstarResult[status=" + this.status + ", found=" + this.found + ", path=" + this.path + "]";
   }
}
