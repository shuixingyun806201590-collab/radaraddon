package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

public class TaovTeamVaultData {
   public static final Serializer<TaovTeamVaultData> SER = SerializeUtils.of(TaovTeamVaultData::serialize, TaovTeamVaultData::deserialize);
   public int vault;
   @NotNull
   public List<ItemStack> stacks = new ArrayList<>();
   @NotNull
   public Map<String, Integer> loots = new HashMap<>();
   @NotNull
   public Map<String, Integer> resources = new HashMap<>();

   public TaovTeamVaultData(int vault, @NotNull Map<String, Integer> loots, @NotNull List<ItemStack> stacks, @NotNull Map<String, Integer> resources) {
      this.vault = vault;
      this.loots = loots;
      this.stacks = stacks;
      this.resources = resources;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("vault", SerializeUtils.INT.serialize(this.vault))
         .withCompound("stacks", SerializeUtils.ofList(TaovSerializers.ITEM_STACK).serialize(this.stacks))
         .withCompound("loots", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).serialize(this.loots))
         .withCompound("resources", SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).serialize(this.resources))
         .build();
   }

   public static TaovTeamVaultData deserialize(CompoundTag tag) {
      return new TaovTeamVaultData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("vault")),
         (Map<String, Integer>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).deserialize(tag.m_128469_("loots")),
         (List<ItemStack>)SerializeUtils.ofList(TaovSerializers.ITEM_STACK).deserialize(tag.m_128469_("stacks")),
         (Map<String, Integer>)SerializeUtils.ofMap(SerializeUtils.STRING, SerializeUtils.INT).deserialize(tag.m_128469_("resources"))
      );
   }

   public static TaovTeamVaultData getDefault() {
      return new TaovTeamVaultData(0, new HashMap<>(), new ArrayList<>(), new HashMap<>());
   }
}
