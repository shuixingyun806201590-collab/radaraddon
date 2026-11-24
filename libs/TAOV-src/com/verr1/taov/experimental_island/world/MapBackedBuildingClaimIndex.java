package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingClaim;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.ClaimId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public final class MapBackedBuildingClaimIndex implements BuildingClaimIndex {
   private final Map<ClaimId, BuildingClaim> byClaim = new LinkedHashMap<>();
   private final Map<BuildingId, ClaimId> byBuilding = new LinkedHashMap<>();
   private final Map<Long, Set<ClaimId>> byChunk = new LinkedHashMap<>();
   private final Map<ClaimId, Set<Long>> chunksByClaim = new LinkedHashMap<>();

   @Override
   public Optional<BuildingClaim> findClaim(ClaimId claimId) {
      return Optional.ofNullable(this.byClaim.get(claimId));
   }

   @Override
   public Optional<BuildingClaim> findClaimByBuilding(BuildingId buildingId) {
      ClaimId claimId = this.byBuilding.get(buildingId);
      return claimId == null ? Optional.empty() : this.findClaim(claimId);
   }

   @Override
   public Collection<BuildingClaim> findClaimsInChunk(long chunkLong) {
      Set<ClaimId> claimIds = this.byChunk.get(chunkLong);
      if (claimIds != null && !claimIds.isEmpty()) {
         ArrayList<BuildingClaim> claims = new ArrayList<>(claimIds.size());

         for (ClaimId claimId : claimIds) {
            BuildingClaim claim = this.byClaim.get(claimId);
            if (claim != null && !claim.isReleased()) {
               claims.add(claim);
            }
         }

         return Collections.unmodifiableList(claims);
      } else {
         return List.of();
      }
   }

   @Override
   public boolean conflicts(BuildingClaim candidate) {
      if (candidate != null && !candidate.isReleased()) {
         LinkedHashSet<ClaimId> seen = new LinkedHashSet<>();

         for (Long chunkLong : candidate.clearanceBounds().coveringChunks()) {
            for (BuildingClaim claim : this.findClaimsInChunk(chunkLong)) {
               if (seen.add(claim.id())
                  && !claim.id().equals(candidate.id())
                  && !claim.buildingId().equals(candidate.buildingId())
                  && candidate.clearanceBounds().intersects(claim.clearanceBounds())) {
                  return true;
               }
            }
         }

         return false;
      } else {
         return false;
      }
   }

   @Override
   public void record(BuildingClaim claim) {
      this.remove(claim.id());
      this.byClaim.put(claim.id(), claim);
      this.byBuilding.put(claim.buildingId(), claim.id());
      LinkedHashSet<Long> chunkCoverage = new LinkedHashSet<>(claim.clearanceBounds().coveringChunks());
      this.chunksByClaim.put(claim.id(), chunkCoverage);

      for (Long chunkLong : chunkCoverage) {
         this.byChunk.computeIfAbsent(chunkLong, ignored -> new LinkedHashSet<>()).add(claim.id());
      }
   }

   @Override
   public void remove(ClaimId claimId) {
      BuildingClaim removed = this.byClaim.remove(claimId);
      if (removed != null) {
         this.byBuilding.remove(removed.buildingId());
         Set<Long> chunkCoverage = this.chunksByClaim.remove(claimId);
         if (chunkCoverage != null) {
            for (Long chunkLong : chunkCoverage) {
               Set<ClaimId> claimIds = this.byChunk.get(chunkLong);
               if (claimIds != null) {
                  claimIds.remove(claimId);
                  if (claimIds.isEmpty()) {
                     this.byChunk.remove(chunkLong);
                  }
               }
            }
         }
      }
   }

   @Override
   public void clear() {
      this.byClaim.clear();
      this.byBuilding.clear();
      this.byChunk.clear();
      this.chunksByClaim.clear();
   }
}
