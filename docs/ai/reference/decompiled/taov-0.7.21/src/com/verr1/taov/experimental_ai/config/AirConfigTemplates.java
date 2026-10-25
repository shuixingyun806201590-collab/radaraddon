package com.verr1.taov.experimental_ai.config;

import com.verr1.taov.experimental_ai.act.AirFinalAvoidanceProcessor;
import com.verr1.taov.experimental_ai.decision.nodes.AirDecisionRuntime;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeFactory;
import com.verr1.taov.experimental_ai.decision.tree.AirBehaviorTreeRegistry;
import com.verr1.taov.experimental_ai.decision.tree.AirTreeDefinition;
import com.verr1.taov.experimental_ai.navigation.runtime.AirNavigationRuntime;
import com.verr1.taov.experimental_ai.perception.avoidance.AirAvoidancePerceptor;
import com.verr1.taov.experimental_ai.targeting.runtime.AirTargetingRuntime;
import java.util.ArrayList;
import java.util.List;

public class AirConfigTemplates {
   private AirConfigTemplates() {
   }

   public static AirTreeConfigSchema defaultSchema(String treeTypeId) {
      AirDecisionRuntime decisionRuntime = new AirDecisionRuntime();
      AirTargetingRuntime targetingRuntime = new AirTargetingRuntime();
      AirNavigationRuntime navigationRuntime = new AirNavigationRuntime();
      AirAvoidancePerceptor avoidancePerceptor = new AirAvoidancePerceptor();
      AirFinalAvoidanceProcessor finalAvoidanceProcessor = new AirFinalAvoidanceProcessor();
      AirBehaviorTreeFactory factory = AirBehaviorTreeRegistry.resolve(treeTypeId);
      AirTreeDefinition definition = factory.build(decisionRuntime);
      List<AirConfigScope> scopes = new ArrayList<>();
      scopes.addAll(AirConfigScopeCollector.collect(avoidancePerceptor));
      scopes.addAll(AirConfigScopeCollector.collect(finalAvoidanceProcessor));
      scopes.addAll(AirConfigScopeCollector.collect(targetingRuntime));
      scopes.addAll(AirConfigScopeCollector.collect(navigationRuntime));
      AirTreeConfigSchema treeSchema = AirTreeConfigSchemaExporter.export(definition);
      List<AirTreeConfigField> mergedFields = new ArrayList<>(treeSchema.fields());
      mergedFields.addAll(AirConfigScopeSchemaExporter.export(scopes));
      return new AirTreeConfigSchema(treeSchema.typeId(), mergedFields);
   }

   public static AirPersistedConfig defaultProfile(String treeTypeId) {
      AirTreeConfigSchema schema = defaultSchema(treeTypeId);
      return new AirPersistedConfig(schema.typeId(), schema.toDefaultConfig());
   }
}
