package com.verr1.taov.experimental_island.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;

public final class IslandState {
   private final IslandId id;
   private final String archetypeId;
   private final BlockPos corePos;
   private IslandLifecycleStatus status;
   private int statusTicksRemaining;
   private double aggressiveness;
   private double attractiveness;
   private double foodResource;
   private double oreResource;
   private int maxIslandTier;
   private int islandTier;
   private double development;
   private double friendliness;
   private double productivity;
   private double tierProgress;
   private double treasury;
   private double food;
   private final Map<String, Double> stockpiles;
   private final Map<BuildingId, BuildingInstance> buildings;
   private final Map<PlotSlotId, PlotSlot> plotSlots;
   private final Map<ClaimId, BuildingClaim> claims;
   private final List<ConstructionJob> constructionJobs;
   private final List<ProjectionJob> projectionJobs;
   private final IslandRuntimeFlags runtimeFlags;

   public IslandState(
      IslandId id,
      String archetypeId,
      BlockPos corePos,
      IslandLifecycleStatus status,
      int statusTicksRemaining,
      double aggressiveness,
      double attractiveness,
      double foodResource,
      double oreResource,
      int maxIslandTier,
      int islandTier,
      double development,
      double friendliness,
      double productivity,
      double tierProgress,
      double treasury,
      double food,
      Map<String, Double> stockpiles,
      IslandRuntimeFlags runtimeFlags
   ) {
      this.id = Objects.requireNonNull(id);
      if (archetypeId != null && !archetypeId.isBlank()) {
         this.archetypeId = archetypeId;
         this.corePos = Objects.requireNonNull(corePos);
         this.status = status == null ? IslandLifecycleStatus.NORMAL : status;
         this.statusTicksRemaining = Math.max(0, statusTicksRemaining);
         this.aggressiveness = Math.max(0.0, aggressiveness);
         this.attractiveness = Math.max(0.0, attractiveness);
         this.foodResource = Math.max(0.0, foodResource);
         this.oreResource = Math.max(0.0, oreResource);
         this.maxIslandTier = Math.max(1, maxIslandTier);
         this.islandTier = Math.max(1, islandTier);
         this.development = Math.max(0.0, development);
         this.friendliness = Math.max(0.0, friendliness);
         this.productivity = Math.max(0.0, productivity);
         this.tierProgress = Math.max(0.0, tierProgress);
         this.treasury = treasury;
         this.food = food;
         this.stockpiles = new LinkedHashMap<>(stockpiles == null ? Map.of() : stockpiles);
         this.buildings = new LinkedHashMap<>();
         this.plotSlots = new LinkedHashMap<>();
         this.claims = new LinkedHashMap<>();
         this.constructionJobs = new ArrayList<>();
         this.projectionJobs = new ArrayList<>();
         this.runtimeFlags = runtimeFlags == null ? new IslandRuntimeFlags() : runtimeFlags;
      } else {
         throw new IllegalArgumentException("archetypeId must not be blank");
      }
   }

   public IslandId id() {
      return this.id;
   }

   public String archetypeId() {
      return this.archetypeId;
   }

   public BlockPos corePos() {
      return this.corePos;
   }

   public IslandLifecycleStatus status() {
      return this.status;
   }

   public void setStatus(IslandLifecycleStatus status) {
      this.status = status == null ? IslandLifecycleStatus.NORMAL : status;
   }

   public int statusTicksRemaining() {
      return this.statusTicksRemaining;
   }

   public void setStatusTicksRemaining(int statusTicksRemaining) {
      this.statusTicksRemaining = Math.max(0, statusTicksRemaining);
   }

   public double aggressiveness() {
      return this.aggressiveness;
   }

   public void setAggressiveness(double aggressiveness) {
      this.aggressiveness = Math.max(0.0, aggressiveness);
   }

   public double attractiveness() {
      return this.attractiveness;
   }

   public void setAttractiveness(double attractiveness) {
      this.attractiveness = Math.max(0.0, attractiveness);
   }

   public double foodResource() {
      return this.foodResource;
   }

   public void setFoodResource(double foodResource) {
      this.foodResource = Math.max(0.0, foodResource);
   }

   public double oreResource() {
      return this.oreResource;
   }

   public void setOreResource(double oreResource) {
      this.oreResource = Math.max(0.0, oreResource);
   }

   public int maxIslandTier() {
      return this.maxIslandTier;
   }

   public void setMaxIslandTier(int maxIslandTier) {
      this.maxIslandTier = Math.max(1, maxIslandTier);
   }

   public int islandTier() {
      return this.islandTier;
   }

   public void setIslandTier(int islandTier) {
      this.islandTier = Math.max(1, islandTier);
   }

   public double development() {
      return this.development;
   }

   public void setDevelopment(double development) {
      this.development = Math.max(0.0, development);
   }

   public double friendliness() {
      return this.friendliness;
   }

   public void setFriendliness(double friendliness) {
      this.friendliness = Math.max(0.0, friendliness);
   }

   public double productivity() {
      return this.productivity;
   }

   public void setProductivity(double productivity) {
      this.productivity = Math.max(0.0, productivity);
   }

   public double tierProgress() {
      return this.tierProgress;
   }

   public void setTierProgress(double tierProgress) {
      this.tierProgress = Math.max(0.0, tierProgress);
   }

   public double treasury() {
      return this.treasury;
   }

   public void setTreasury(double treasury) {
      this.treasury = treasury;
   }

   public double food() {
      return this.food;
   }

   public void setFood(double food) {
      this.food = food;
   }

   public Map<String, Double> stockpiles() {
      return Collections.unmodifiableMap(this.stockpiles);
   }

   public double stockpile(String key) {
      return this.stockpiles.getOrDefault(key, 0.0);
   }

   public void setStockpile(String key, double value) {
      this.stockpiles.put(Objects.requireNonNull(key), value);
   }

   public void addStockpile(String key, double delta) {
      this.stockpiles.put(Objects.requireNonNull(key), this.stockpile(key) + delta);
   }

   public Map<BuildingId, BuildingInstance> buildings() {
      return Collections.unmodifiableMap(this.buildings);
   }

   public Collection<BuildingInstance> buildingValues() {
      return Collections.unmodifiableCollection(this.buildings.values());
   }

   public Optional<BuildingInstance> findBuilding(BuildingId buildingId) {
      return Optional.ofNullable(this.buildings.get(buildingId));
   }

   public void addBuilding(BuildingInstance building) {
      this.buildings.put(Objects.requireNonNull(building).id(), building);
   }

   public Optional<BuildingInstance> removeBuilding(BuildingId buildingId) {
      return Optional.ofNullable(this.buildings.remove(buildingId));
   }

   public int buildingCount() {
      return this.buildings.size();
   }

   public Map<PlotSlotId, PlotSlot> plotSlots() {
      return Collections.unmodifiableMap(this.plotSlots);
   }

   public Optional<PlotSlot> findPlotSlot(PlotSlotId slotId) {
      return Optional.ofNullable(this.plotSlots.get(slotId));
   }

   public void addPlotSlot(PlotSlot slot) {
      this.plotSlots.put(Objects.requireNonNull(slot).id(), slot);
   }

   public int slotCount() {
      return this.plotSlots.size();
   }

   public Map<ClaimId, BuildingClaim> claims() {
      return Collections.unmodifiableMap(this.claims);
   }

   public Optional<BuildingClaim> findClaim(ClaimId claimId) {
      return Optional.ofNullable(this.claims.get(claimId));
   }

   public Optional<BuildingClaim> findClaimByBuilding(BuildingId buildingId) {
      return this.claims.values().stream().filter(claim -> claim.buildingId().equals(buildingId) && !claim.isReleased()).findFirst();
   }

   public void putClaim(BuildingClaim claim) {
      this.claims.put(Objects.requireNonNull(claim).id(), claim);
   }

   public void removeClaim(ClaimId claimId) {
      this.claims.remove(claimId);
   }

   public Collection<ConstructionJob> constructionJobs() {
      return Collections.unmodifiableCollection(this.constructionJobs);
   }

   public Optional<ConstructionJob> findConstructionJob(JobId jobId) {
      return this.constructionJobs.stream().filter(job -> job.id().equals(jobId)).findFirst();
   }

   public Optional<ConstructionJob> findConstructionJobByBuilding(BuildingId buildingId) {
      return this.constructionJobs.stream().filter(job -> job.buildingId().equals(buildingId)).findFirst();
   }

   public Optional<ConstructionJob> findConstructionJobBySlot(PlotSlotId slotId) {
      return this.constructionJobs.stream().filter(job -> job.targetSlotId().equals(slotId)).findFirst();
   }

   public void queueConstructionJob(ConstructionJob job) {
      this.constructionJobs.add(Objects.requireNonNull(job));
   }

   public void removeConstructionJob(JobId jobId) {
      this.constructionJobs.removeIf(job -> job.id().equals(jobId));
   }

   public void removeConstructionJobsForBuilding(BuildingId buildingId) {
      this.constructionJobs.removeIf(job -> job.buildingId().equals(buildingId));
   }

   public void removeConstructionJobsForSlot(PlotSlotId slotId) {
      this.constructionJobs.removeIf(job -> job.targetSlotId().equals(slotId));
   }

   public List<ProjectionJob> projectionJobs() {
      return Collections.unmodifiableList(this.projectionJobs);
   }

   public List<ProjectionJob> repairJobs() {
      return this.projectionJobs.stream().filter(ProjectionJob::countsAsRepair).toList();
   }

   public void queueProjectionJob(ProjectionJob job) {
      this.projectionJobs.add(Objects.requireNonNull(job));
   }

   public void removeProjectionJob(JobId jobId) {
      this.projectionJobs.removeIf(job -> job.id().equals(jobId));
   }

   public void removeProjectionJobsForBuilding(BuildingId buildingId) {
      this.projectionJobs.removeIf(job -> job.buildingId().equals(buildingId));
   }

   public void removeProjectionConstructionJobsForBuilding(BuildingId buildingId) {
      this.projectionJobs.removeIf(job -> job.buildingId().equals(buildingId) && job.countsAsConstruction());
   }

   public Optional<ProjectionJob> findRepairJob(BuildingId buildingId) {
      return this.projectionJobs.stream().filter(job -> job.countsAsRepair() && job.buildingId().equals(buildingId)).findFirst();
   }

   public long countProjectionJobs(ProjectionJobKind kind) {
      return this.projectionJobs.stream().filter(job -> job.kind() == kind).count();
   }

   public long constructionJobCount() {
      return (long)this.constructionJobs.size();
   }

   public long repairJobCount() {
      return this.projectionJobs.stream().filter(ProjectionJob::countsAsRepair).count();
   }

   public IslandRuntimeFlags runtimeFlags() {
      return this.runtimeFlags;
   }
}
