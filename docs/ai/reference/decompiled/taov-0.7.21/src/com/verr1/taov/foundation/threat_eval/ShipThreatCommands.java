package com.verr1.taov.foundation.threat_eval;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.verr1.taov.unstable.AIServer;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.api.ships.ServerShip;
import org.valkyrienskies.mod.common.VSGameUtilsKt;

public final class ShipThreatCommands {
   private ShipThreatCommands() {
   }

   public static LiteralArgumentBuilder<CommandSourceStack> register() {
      return (LiteralArgumentBuilder<CommandSourceStack>)((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("threat")
            .then(
               ((LiteralArgumentBuilder)LiteralArgumentBuilder.literal("look").executes(ShipThreatCommands::showLookedShipThreat))
                  .then(LiteralArgumentBuilder.literal("refresh").executes(ShipThreatCommands::refreshLookedShipThreat))
            ))
         .then(
            LiteralArgumentBuilder.literal("ship")
               .then(
                  ((RequiredArgumentBuilder)RequiredArgumentBuilder.argument("shipId", LongArgumentType.longArg(1L))
                        .executes(ShipThreatCommands::showShipThreat))
                     .then(LiteralArgumentBuilder.literal("refresh").executes(ShipThreatCommands::refreshShipThreat))
               )
         );
   }

   private static int showLookedShipThreat(CommandContext<CommandSourceStack> context) {
      ServerPlayer player = ((CommandSourceStack)context.getSource()).m_230896_();
      if (player == null) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerShip ship = resolveLookedShip(player);
         if (ship == null) {
            ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("No ship found in your crosshair"));
            return 0;
         } else {
            return sendThreatReport((CommandSourceStack)context.getSource(), ship, false);
         }
      }
   }

   private static int refreshLookedShipThreat(CommandContext<CommandSourceStack> context) {
      ServerPlayer player = ((CommandSourceStack)context.getSource()).m_230896_();
      if (player == null) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("You must be a player"));
         return 0;
      } else {
         ServerShip ship = resolveLookedShip(player);
         if (ship == null) {
            ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("No ship found in your crosshair"));
            return 0;
         } else {
            return refreshThreat((CommandSourceStack)context.getSource(), ship);
         }
      }
   }

   private static int showShipThreat(CommandContext<CommandSourceStack> context) {
      ServerShip ship = resolveShipArgument(context);
      return ship == null ? 0 : sendThreatReport((CommandSourceStack)context.getSource(), ship, false);
   }

   private static int refreshShipThreat(CommandContext<CommandSourceStack> context) {
      ServerShip ship = resolveShipArgument(context);
      return ship == null ? 0 : refreshThreat((CommandSourceStack)context.getSource(), ship);
   }

   private static int refreshThreat(CommandSourceStack source, ServerShip ship) {
      boolean queuedNow = ShipThreatService.requestRefresh(ship);
      ShipThreatAttachment attachment = ShipThreatService.peekAttachment(ship);
      if (attachment == null) {
         source.m_81352_(Component.m_237113_("Failed to create threat attachment for ship " + ship.getId()));
         return 0;
      } else {
         String state;
         if (queuedNow) {
            state = "queued";
         } else if (attachment.isScanning()) {
            state = "already_scanning";
         } else if (attachment.isScanQueued()) {
            state = "already_queued";
         } else {
            state = "marked_dirty";
         }

         source.m_288197_(
            () -> Component.m_237113_(
                  "Threat refresh ship="
                     + ship.getId()
                     + " state="
                     + state
                     + " dirty="
                     + attachment.isDirty()
                     + " queued="
                     + attachment.isScanQueued()
                     + " scanning="
                     + attachment.isScanning()
                     + " revision="
                     + attachment.revision()
               ),
            false
         );
         return 1;
      }
   }

   private static int sendThreatReport(CommandSourceStack source, ServerShip ship, boolean includeHeaderHint) {
      ShipThreatAttachment attachment = ShipThreatService.peekAttachment(ship);
      if (attachment == null) {
         source.m_288197_(
            () -> Component.m_237113_(
                  "Ship " + ship.getId() + " has no threat attachment yet. Use /taov threat ship " + ship.getId() + " refresh to schedule an initial scan."
               ),
            false
         );
         return 1;
      } else {
         ShipThreatSnapshot snapshot = attachment.snapshot();
         if (includeHeaderHint) {
            source.m_288197_(() -> Component.m_237113_("Threat snapshot does not trigger refresh"), false);
         }

         source.m_288197_(
            () -> Component.m_237113_(
                  "Threat ship="
                     + ship.getId()
                     + " dirty="
                     + attachment.isDirty()
                     + " queued="
                     + attachment.isScanQueued()
                     + " scanning="
                     + attachment.isScanning()
                     + " revision="
                     + attachment.revision()
                     + " lastCompleted="
                     + attachment.lastCompletedGameTime()
                     + " entries="
                     + snapshot.entryCount()
                     + " sections="
                     + snapshot.sectionCount()
               ),
            false
         );
         source.m_288197_(
            () -> Component.m_237113_(
                  "Scores total="
                     + format(snapshot.totalScore())
                     + " offensive="
                     + format(snapshot.offensiveScore())
                     + " resource="
                     + format(snapshot.resourceScore())
                     + " weakness="
                     + format(snapshot.weaknessScore())
               ),
            false
         );
         source.m_288197_(
            () -> Component.m_237113_(
                  "Counts rack="
                     + snapshot.countOf(ThreatCategory.RACK)
                     + " cannon="
                     + snapshot.countOf(ThreatCategory.CANNON)
                     + " autocannon="
                     + snapshot.countOf(ThreatCategory.AUTOCANNON)
                     + " resource="
                     + snapshot.countOf(ThreatCategory.RESOURCE)
                     + " weakness="
                     + snapshot.countOf(ThreatCategory.WEAKNESS)
               ),
            false
         );
         source.m_288197_(
            () -> Component.m_237113_(
                  "Weights rack="
                     + format(snapshot.scoreOf(ThreatCategory.RACK))
                     + " cannon="
                     + format(snapshot.scoreOf(ThreatCategory.CANNON))
                     + " autocannon="
                     + format(snapshot.scoreOf(ThreatCategory.AUTOCANNON))
                     + " resource="
                     + format(snapshot.scoreOf(ThreatCategory.RESOURCE))
                     + " weakness="
                     + format(snapshot.scoreOf(ThreatCategory.WEAKNESS))
               ),
            false
         );
         return 1;
      }
   }

   @Nullable
   private static ServerShip resolveShipArgument(CommandContext<CommandSourceStack> context) {
      long shipId = LongArgumentType.getLong(context, "shipId");
      ServerShip ship = ShipThreatCommands.ShipThreatLookup.findShip(shipId);
      if (ship == null) {
         ((CommandSourceStack)context.getSource()).m_81352_(Component.m_237113_("No ship found with id " + shipId));
      }

      return ship;
   }

   @Nullable
   private static ServerShip resolveLookedShip(ServerPlayer player) {
      return player.m_19907_(64.0, 1.0F, false) instanceof BlockHitResult blockHitResult
         ? VSGameUtilsKt.getShipManagingPos(player.m_284548_(), blockHitResult.m_82425_())
         : null;
   }

   private static String format(double value) {
      return String.format(Locale.ROOT, "%.2f", value);
   }

   private static final class ShipThreatLookup {
      @Nullable
      private static ServerShip findShip(long shipId) {
         return AIServer.MANAGER.getShipOf(shipId).orElse(null);
      }
   }
}
