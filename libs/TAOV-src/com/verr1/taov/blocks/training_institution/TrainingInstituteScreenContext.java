package com.verr1.taov.blocks.training_institution;

import com.verr1.taov.entities.npcs.crew.CrewProfession;
import com.verr1.taov.entities.npcs.crew.CrewProperties;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;

public class TrainingInstituteScreenContext {
   public final BlockPos pos;
   public List<CrewProperties> crews;
   public int instituteLevel;
   public CrewProfession crewProfession;
   public int maxCrew;

   public TrainingInstituteScreenContext(BlockPos pos, List<CrewProperties> crews, int instituteLevel, CrewProfession crewProfession, int maxCrew) {
      this.pos = pos;
      this.crews = new ArrayList<>(crews);
      this.instituteLevel = instituteLevel;
      this.crewProfession = crewProfession;
      this.maxCrew = maxCrew;
   }

   public void update(List<CrewProperties> crews, int instituteLevel, CrewProfession crewProfession) {
      this.crews = new ArrayList<>(crews);
      this.instituteLevel = instituteLevel;
      this.crewProfession = crewProfession;
   }

   public int upgradeCost() {
      return TrainingInstituteBlockEntity.getPriceForUpgrade(this.instituteLevel, this.crewProfession);
   }
}
