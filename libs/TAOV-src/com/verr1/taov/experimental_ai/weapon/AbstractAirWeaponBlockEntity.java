package com.verr1.taov.experimental_ai.weapon;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

public abstract class AbstractAirWeaponBlockEntity extends TaovBlockEntityBase implements AirWeaponHandle, AirWeaponView, AirWeaponController {
   protected AbstractAirWeaponBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   @NotNull
   @Override
   public AirWeaponId id() {
      return AirWeaponIds.fromBlockEntity(this);
   }

   @NotNull
   @Override
   public String displayName() {
      String name = this.deviceName();
      return name != null && !name.isBlank() ? name : this.role().name().toLowerCase(Locale.ROOT);
   }

   @NotNull
   @Override
   public AirWeaponView view() {
      return this;
   }

   @NotNull
   @Override
   public AirWeaponController controller() {
      return this;
   }

   @Override
   public boolean tryFire() {
      return this.tryFireAt(this.mount().headingInShip());
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }
}
