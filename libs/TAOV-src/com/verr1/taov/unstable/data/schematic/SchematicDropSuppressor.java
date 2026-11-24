package com.verr1.taov.unstable.data.schematic;

public final class SchematicDropSuppressor {
   private static final ThreadLocal<Integer> SUPPRESSION_DEPTH = ThreadLocal.withInitial(() -> 0);

   private SchematicDropSuppressor() {
   }

   public static SchematicDropSuppressor.Scope suppressDrops() {
      SUPPRESSION_DEPTH.set(SUPPRESSION_DEPTH.get() + 1);
      return new SchematicDropSuppressor.Scope();
   }

   public static boolean isSuppressingDrops() {
      return SUPPRESSION_DEPTH.get() > 0;
   }

   public static final class Scope implements AutoCloseable {
      private boolean closed;

      private Scope() {
      }

      @Override
      public void close() {
         if (!this.closed) {
            this.closed = true;
            int next = SchematicDropSuppressor.SUPPRESSION_DEPTH.get() - 1;
            if (next <= 0) {
               SchematicDropSuppressor.SUPPRESSION_DEPTH.remove();
            } else {
               SchematicDropSuppressor.SUPPRESSION_DEPTH.set(next);
            }
         }
      }
   }
}
