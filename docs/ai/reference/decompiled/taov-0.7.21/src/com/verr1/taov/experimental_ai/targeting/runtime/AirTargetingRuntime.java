package com.verr1.taov.experimental_ai.targeting.runtime;

import com.verr1.taov.experimental_ai.AiAirBlockEntity;
import com.verr1.taov.experimental_ai.config.AIConfigScope;
import com.verr1.taov.experimental_ai.config.AIModule;
import com.verr1.taov.experimental_ai.config.AIParam;
import com.verr1.taov.experimental_ai.debug.render.AIDebugRenderViews;
import com.verr1.taov.experimental_ai.perception.AirPerception;
import com.verr1.taov.experimental_ai.sense.AirSenseFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetAssessment;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetCandidate;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetFrame;
import com.verr1.taov.experimental_ai.targeting.model.AirTargetProfile;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetScoreModifier;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetSelectionPolicy;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetThreatPolicy;
import com.verr1.taov.experimental_ai.targeting.policy.AirTargetThreatScoreModifier;
import com.verr1.taov.experimental_ai.targeting.policy.BasicAirTargetSelectionPolicy;
import com.verr1.taov.experimental_ai.targeting.policy.BasicAirTargetThreatPolicy;
import com.verr1.taov.experimental_ai.targeting.provider.AirTargetCandidateProvider;
import com.verr1.taov.foundation.ai.context.INonNullAITarget;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.Nullable;

@AIConfigScope("targeting")
public final class AirTargetingRuntime {
   private static final double DEBUG_LOCK_SCORE = 4096.0;
   @AIParam(
      key = "enabled",
      description = "Enable attack target selection."
   )
   private boolean enabled = true;
   @AIParam(
      key = "refreshIntervalTicks",
      description = "Periodic refresh interval for target reselection.",
      min = 1.0
   )
   private int refreshIntervalTicks = 20;
   @AIParam(
      key = "lostDistance",
      description = "Drop the current target when it is farther than this distance.",
      min = 1.0
   )
   private double lostDistance = 1000.0;
   @AIParam(
      key = "minScore",
      description = "Minimum score required to keep a selected target."
   )
   private double minScore = -1000.0;
   @AIParam(
      key = "minThreatScore",
      description = "Minimum score required to keep a selected threat."
   )
   private double minThreatScore = 0.0;
   @AIModule("policy")
   private final BasicAirTargetSelectionPolicy defaultSelectionPolicy = new BasicAirTargetSelectionPolicy();
   @AIModule("threat")
   private final BasicAirTargetThreatPolicy defaultThreatPolicy = new BasicAirTargetThreatPolicy();
   private AiAirBlockEntity entity;
   private AirSenseFrame sense = AirSenseFrame.empty();
   private AirPerception perception = AirPerception.empty();
   @AIModule("provider")
   private AirTargetCandidateProvider candidateProvider = AirTargetCandidateProvider.NONE;
   private AirTargetScoreModifier scoreModifier = AirTargetScoreModifier.IDENTITY;
   private AirTargetThreatScoreModifier threatScoreModifier = AirTargetThreatScoreModifier.IDENTITY;
   private AirTargetCandidate currentSelection;
   private AirTargetCandidate currentThreat;
   private List<AirTargetCandidate> lastCandidates = List.of();
   private AirTargetFrame frame = AirTargetFrame.empty();
   private long lastRefreshTick = Long.MIN_VALUE;
   private boolean refreshRequested = true;
   private String status = "idle";

   public void beginTick(AiAirBlockEntity entity, AirSenseFrame sense, AirPerception perception) {
      this.entity = entity;
      this.sense = sense == null ? AirSenseFrame.empty() : sense;
      this.perception = perception == null ? AirPerception.empty() : perception;
      String previousSelectionKey = this.currentSelection == null ? "" : this.currentSelection.key();
      String previousThreatKey = this.currentThreat == null ? "" : this.currentThreat.key();
      String reason = "hold";
      if (!this.enabled) {
         this.currentSelection = null;
         this.currentThreat = null;
         this.lastCandidates = List.of();
         this.status = "disabled";
         this.rebuildFrame(List.of(), Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY);
         this.observeFrame("disabled", previousSelectionKey, previousThreatKey, 0, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY);
      } else {
         if (this.currentSelection != null && !this.isCandidateStillValid(this.currentSelection)) {
            this.currentSelection = null;
            this.refreshRequested = true;
            this.status = "selection_lost";
            reason = "selection_lost";
         }

         if (this.currentThreat != null && !this.isCandidateStillValid(this.currentThreat)) {
            this.currentThreat = null;
            this.refreshRequested = true;
            if ("hold".equals(reason)) {
               this.status = "threat_lost";
               reason = "threat_lost";
            }
         }

         double selectedScore = Double.NEGATIVE_INFINITY;
         double threatScore = Double.NEGATIVE_INFINITY;
         List<AirTargetCandidate> candidates = this.lastCandidates;
         if (this.shouldRefresh()) {
            reason = this.refreshRequested ? "requested_refresh" : (this.currentSelection == null ? "acquire_target" : "periodic_refresh");
            candidates = this.candidateProvider.candidates(entity, this.sense, this.perception);
            this.lastCandidates = List.copyOf(candidates);
            AirTargetingRuntime.Selection selection = this.selectForcedCandidate(candidates, "debug_attack_target");
            if (selection.candidate() == null) {
               selection = this.selectBest(candidates);
            }

            this.currentSelection = selection.candidate();
            selectedScore = selection.score();
            AirTargetingRuntime.Selection threat = this.selectForcedCandidate(candidates, "debug_threat_target");
            if (threat.candidate() == null) {
               threat = this.selectBestThreat(candidates);
            }

            this.currentThreat = threat.candidate();
            threatScore = threat.score();
            this.lastRefreshTick = this.sense.gameTick();
            this.refreshRequested = false;
            this.status = this.currentSelection == null ? "no_target" : "selected";
         } else if (this.currentSelection != null) {
            selectedScore = this.scoreHeldSelection();
            threatScore = this.scoreHeldThreat();
            this.status = "holding_target";
         } else {
            threatScore = this.scoreHeldThreat();
            this.status = "no_target";
         }

         this.rebuildFrame(candidates, selectedScore, threatScore);
         this.observeFrame(reason, previousSelectionKey, previousThreatKey, candidates == null ? 0 : candidates.size(), selectedScore, threatScore);
         this.renderFrame();
      }
   }

   public void setCandidateProvider(AirTargetCandidateProvider candidateProvider) {
      this.candidateProvider = candidateProvider == null ? AirTargetCandidateProvider.NONE : candidateProvider;
      this.refreshRequested = true;
   }

   public void setScoreModifier(@Nullable AirTargetScoreModifier scoreModifier) {
      AirTargetScoreModifier next = scoreModifier == null ? AirTargetScoreModifier.IDENTITY : scoreModifier;
      if (this.scoreModifier != next) {
         this.scoreModifier = next;
         this.refreshRequested = true;
      }
   }

   public void setThreatScoreModifier(@Nullable AirTargetThreatScoreModifier threatScoreModifier) {
      AirTargetThreatScoreModifier next = threatScoreModifier == null ? AirTargetThreatScoreModifier.IDENTITY : threatScoreModifier;
      if (this.threatScoreModifier != next) {
         this.threatScoreModifier = next;
         this.refreshRequested = true;
      }
   }

   public AirTargetSelectionPolicy defaultSelectionPolicy() {
      return this.defaultSelectionPolicy;
   }

   public AirTargetThreatPolicy defaultThreatPolicy() {
      return this.defaultThreatPolicy;
   }

   public AirTargetFrame frame() {
      return this.frame;
   }

   @Nullable
   public INonNullAITarget selectedTarget() {
      return this.currentSelection == null ? null : this.currentSelection.target();
   }

   public AirTargetProfile selectedProfile() {
      return this.currentSelection == null ? AirTargetProfile.empty() : this.currentSelection.profile();
   }

   @Nullable
   public INonNullAITarget threatTarget() {
      return this.currentThreat == null ? null : this.currentThreat.target();
   }

   public AirTargetProfile threatProfile() {
      return this.currentThreat == null ? AirTargetProfile.empty() : this.currentThreat.profile();
   }

   public boolean hasTarget() {
      return this.currentSelection != null;
   }

   public boolean hasThreat() {
      return this.currentThreat != null;
   }

   public boolean needsRefresh() {
      return this.shouldRefresh();
   }

   public void requestRefresh() {
      this.refreshRequested = true;
   }

   public List<AirTargetCandidate> debugCandidates() {
      return this.lastCandidates;
   }

   private boolean shouldRefresh() {
      if (!this.enabled) {
         return false;
      } else {
         return !this.refreshRequested && this.currentSelection != null
            ? this.lastRefreshTick == Long.MIN_VALUE || this.sense.gameTick() - this.lastRefreshTick >= (long)this.refreshIntervalTicks
            : true;
      }
   }

   private boolean isCandidateStillValid(AirTargetCandidate candidate) {
      return candidate != null && candidate.target() != null && !candidate.target().isRemoved()
         ? candidate.target().position().distance(this.sense.position()) <= this.lostDistance
         : false;
   }

   private AirTargetingRuntime.Selection selectBest(List<AirTargetCandidate> candidates) {
      return candidates != null && !candidates.isEmpty()
         ? candidates.stream()
            .filter(candidate -> candidate.target() != null && !candidate.target().isRemoved())
            .map(candidate -> new AirTargetingRuntime.Selection(candidate, this.score(candidate, this.currentSelection)))
            .filter(selection -> selection.score() >= this.minScore)
            .max(Comparator.comparingDouble(AirTargetingRuntime.Selection::score))
            .orElse(new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY))
         : new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY);
   }

   private AirTargetingRuntime.Selection selectForcedCandidate(List<AirTargetCandidate> candidates, String sourceId) {
      return candidates != null && !candidates.isEmpty()
         ? candidates.stream()
            .filter(candidate -> candidate.target() != null && !candidate.target().isRemoved())
            .filter(candidate -> sourceId.equals(candidate.sourceId()))
            .findFirst()
            .map(candidate -> new AirTargetingRuntime.Selection(candidate, 4096.0))
            .orElse(new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY))
         : new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY);
   }

   private AirTargetingRuntime.Selection selectBestThreat(List<AirTargetCandidate> candidates) {
      return candidates != null && !candidates.isEmpty()
         ? candidates.stream()
            .filter(candidate -> candidate.target() != null && !candidate.target().isRemoved())
            .map(candidate -> new AirTargetingRuntime.Selection(candidate, this.scoreThreat(candidate, this.currentThreat)))
            .filter(selection -> selection.score() >= this.minThreatScore)
            .max(Comparator.comparingDouble(AirTargetingRuntime.Selection::score))
            .orElse(new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY))
         : new AirTargetingRuntime.Selection(null, Double.NEGATIVE_INFINITY);
   }

   private double score(AirTargetCandidate candidate, AirTargetCandidate currentSelection) {
      double baseScore = this.defaultSelectionPolicy.score(candidate, currentSelection, this.entity, this.sense, this.perception);
      return this.scoreModifier.modify(baseScore, candidate, currentSelection, this.entity, this.sense, this.perception);
   }

   private double scoreThreat(AirTargetCandidate candidate, AirTargetCandidate currentThreat) {
      double baseScore = this.defaultThreatPolicy.scoreThreat(candidate, currentThreat, this.entity, this.sense, this.perception);
      return this.threatScoreModifier.modify(baseScore, candidate, currentThreat, this.entity, this.sense, this.perception);
   }

   private double scoreHeldSelection() {
      if (this.currentSelection == null) {
         return Double.NEGATIVE_INFINITY;
      } else {
         return "debug_attack_target".equals(this.currentSelection.sourceId()) ? 4096.0 : this.score(this.currentSelection, this.currentSelection);
      }
   }

   private double scoreHeldThreat() {
      if (this.currentThreat == null) {
         return Double.NEGATIVE_INFINITY;
      } else if ("debug_threat_target".equals(this.currentThreat.sourceId())) {
         return 4096.0;
      } else {
         double threatScore = this.scoreThreat(this.currentThreat, this.currentThreat);
         if (threatScore < this.minThreatScore) {
            this.currentThreat = null;
            this.refreshRequested = true;
            return Double.NEGATIVE_INFINITY;
         } else {
            return threatScore;
         }
      }
   }

   private void rebuildFrame(List<AirTargetCandidate> candidates, double selectedScore, double threatScore) {
      this.frame = new AirTargetFrame(
         AirTargetAssessment.of(this.currentSelection, selectedScore),
         AirTargetAssessment.of(this.currentThreat, threatScore),
         this.shouldRefresh(),
         candidates == null ? 0 : candidates.size(),
         this.lastRefreshTick,
         this.status
      );
   }

   private void observeFrame(String reason, String previousSelectionKey, String previousThreatKey, int candidateCount, double selectedScore, double threatScore) {
      if (this.entity != null) {
         this.entity
            .debugTrace()
            .scope("targeting")
            .observe(
               2,
               "selectedKey",
               this.currentSelection == null ? "" : this.currentSelection.key(),
               "reason=" + reason,
               "status=" + this.status,
               "previous=" + (previousSelectionKey != null && !previousSelectionKey.isBlank() ? previousSelectionKey : "<none>"),
               "candidates=" + candidateCount,
               "score=" + selectedScore
            );
         this.entity
            .debugTrace()
            .scope("targeting")
            .observe(
               2,
               "threatKey",
               this.currentThreat == null ? "" : this.currentThreat.key(),
               "reason=" + reason,
               "previous=" + (previousThreatKey != null && !previousThreatKey.isBlank() ? previousThreatKey : "<none>"),
               "score=" + threatScore
            );
         this.entity
            .debugTrace()
            .scope("targeting")
            .observe(
               1,
               "status",
               this.status,
               "reason=" + reason,
               "selected=" + (this.currentSelection != null && !this.currentSelection.key().isBlank() ? this.currentSelection.key() : "<none>"),
               "threat=" + (this.currentThreat != null && !this.currentThreat.key().isBlank() ? this.currentThreat.key() : "<none>")
            );
         this.entity.debugTrace().scope("targeting").observe(1, "needsRefresh", this.shouldRefresh(), "reason=" + reason);
      }
   }

   private void renderFrame() {
      if (this.entity != null) {
         AIDebugRenderViews.targetLock(this.entity.debugRender(), "selectedTarget", this.sense.position(), this.frame.selectedTarget());
         AIDebugRenderViews.threatLock(this.entity.debugRender(), "threatTarget", this.sense.position(), this.frame.threatTarget());
      }
   }

   private static record Selection(AirTargetCandidate candidate, double score) {
   }
}
