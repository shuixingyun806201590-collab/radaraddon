package com.verr1.taov.experimental_island.domain;

public final class IslandRuntimeFlags {
   private boolean allowExpansion = true;
   private boolean allowRepair = true;
   private boolean allowProjection = true;
   private boolean instantProjectionJobs = false;
   private boolean allowJobChunkLoading = true;

   public boolean allowExpansion() {
      return this.allowExpansion;
   }

   public void setAllowExpansion(boolean allowExpansion) {
      this.allowExpansion = allowExpansion;
   }

   public boolean allowRepair() {
      return this.allowRepair;
   }

   public void setAllowRepair(boolean allowRepair) {
      this.allowRepair = allowRepair;
   }

   public boolean allowProjection() {
      return this.allowProjection;
   }

   public void setAllowProjection(boolean allowProjection) {
      this.allowProjection = allowProjection;
   }

   public boolean instantProjectionJobs() {
      return this.instantProjectionJobs;
   }

   public void setInstantProjectionJobs(boolean instantProjectionJobs) {
      this.instantProjectionJobs = instantProjectionJobs;
   }

   public boolean allowJobChunkLoading() {
      return this.allowJobChunkLoading;
   }

   public void setAllowJobChunkLoading(boolean allowJobChunkLoading) {
      this.allowJobChunkLoading = allowJobChunkLoading;
   }
}
