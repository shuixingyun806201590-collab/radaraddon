package com.verr1.taov.network.packets.worldmap;

import com.verr1.taov.foundation.data.battles.BattleType;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import net.minecraft.network.FriendlyByteBuf;

public record BattleRenderEntry(long key, int posX, int posZ, int range, BattleType battleType, int strength) {
   public static BattleRenderEntry of(long key, int posX, int posZ, int range, BattleType battleType, int strength) {
      return new BattleRenderEntry(key, posX, posZ, range, battleType, strength);
   }

   public static BattleRenderEntry fromBattle(TaovBattleData battle) {
      return new BattleRenderEntry(battle.pos.m_121878_(), battle.pos.m_123341_(), battle.pos.m_123343_(), battle.range, battle.battleType, battle.strength);
   }

   public static void encode(BattleRenderEntry e, FriendlyByteBuf buf) {
      buf.writeLong(e.key());
      buf.writeInt(e.posX());
      buf.writeInt(e.posZ());
      buf.writeInt(e.range());
      buf.m_130068_(e.battleType());
      buf.writeInt(e.strength());
   }

   public static BattleRenderEntry decode(FriendlyByteBuf buf) {
      long key = buf.readLong();
      int posX = buf.readInt();
      int posZ = buf.readInt();
      int range = buf.readInt();
      BattleType battleType = (BattleType)buf.m_130066_(BattleType.class);
      int strength = buf.readInt();
      return new BattleRenderEntry(key, posX, posZ, range, battleType, strength);
   }
}
