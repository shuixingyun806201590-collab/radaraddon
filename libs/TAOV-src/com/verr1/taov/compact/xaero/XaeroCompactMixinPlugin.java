package com.verr1.taov.compact.xaero;

import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public class XaeroCompactMixinPlugin implements IMixinConfigPlugin {
   private static final String WORLDMAP_MODID = "xaeroworldmap";
   private static final String MINIMAP_MODID = "xaerominimap";

   public void onLoad(String mixinPackage) {
   }

   public String getRefMapperConfig() {
      return null;
   }

   public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
      LoadingModList list = LoadingModList.get();
      if (list == null) {
         return false;
      } else {
         return mixinClassName.contains("Minimap") ? list.getModFileById("xaerominimap") != null : list.getModFileById("xaeroworldmap") != null;
      }
   }

   public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
   }

   public List<String> getMixins() {
      return null;
   }

   public void preApply(String targetClassName, ClassNode classNode, String mixinClassName, IMixinInfo mixinInfo) {
   }

   public void postApply(String targetClassName, ClassNode classNode, String mixinClassName, IMixinInfo mixinInfo) {
   }
}
