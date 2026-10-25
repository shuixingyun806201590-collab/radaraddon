package com.verr1.taov.experimental_island.world;

import com.verr1.taov.experimental_island.domain.BuildingClaim;
import com.verr1.taov.experimental_island.domain.BuildingId;
import com.verr1.taov.experimental_island.domain.ClaimId;
import java.util.Collection;
import java.util.Optional;

public interface BuildingClaimIndex {
   Optional<BuildingClaim> findClaim(ClaimId var1);

   Optional<BuildingClaim> findClaimByBuilding(BuildingId var1);

   Collection<BuildingClaim> findClaimsInChunk(long var1);

   boolean conflicts(BuildingClaim var1);

   void record(BuildingClaim var1);

   void remove(ClaimId var1);

   void clear();
}
