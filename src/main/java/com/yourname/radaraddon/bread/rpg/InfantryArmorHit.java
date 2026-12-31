package com.yourname.radaraddon.bread.rpg;

import com.yourname.radaraddon.ai.ground.guards.GroundGuardCasualties;
import com.yourname.radaraddon.campaign.CampaignCombat;
import com.yourname.radaraddon.campaign.CampaignKind;
import com.yourname.radaraddon.campaign.CampaignRuntime;
import com.yourname.radaraddon.campaign.FriendlyArmor;
import com.yourname.radaraddon.campaign.soldier.RemoteBattle;
import com.yourname.radaraddon.munitions.AiCombatMass;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.phys.BlockHitResult;

import java.util.UUID;

/** Runs inside the RPG's once-only terminal. The launch target is never a damage address. */
public final class InfantryArmorHit {
    private InfantryArmorHit() {}

    public static int apply(ServerLevel level, AbstractArrow rocket, BlockHitResult hit) {
        var data = rocket.getPersistentData();
        int round = data.getInt("InfantryAt92");
        UUID owner = data.hasUUID("InfantryOwner92") ? data.getUUID("InfantryOwner92") : null;
        return BreadRpgBlockBreak.apply(level, hit, BreadRpgTerminal.worldDirection(rocket), true,
                GroundGuardCasualties::criticalBlock, ship -> breach(level, ship, round, owner));
    }

    /** Only the projectile's actual loaded contact is passed to the ordinary hull / running gear resolver. */
    public static int bundle(ServerLevel level,BlockHitResult hit,net.minecraft.world.phys.Vec3 direction,UUID owner){
        return BreadRpgBlockBreak.apply(level,hit,direction,true,
                GroundGuardCasualties::criticalBlock,ship->breach(level,ship,2,owner));
    }

    private static void breach(ServerLevel level, Object ship, int round, UUID owner) {
        long actual = VsPhysics.shipId(ship);
        if (actual <= 0 || !VsPhysics.isShipInDimension(level, ship)
                || VsPhysics.loadedShipById(level, actual) != ship) return;
        // Only linked VS parts may resolve to a different hull. Never fall back to a nearby vehicle.
        long id = AiCombatMass.canonical(level, actual);
        if (id <= 0 || (id != actual && !VsPhysics.isShipInDimension(level, VsPhysics.loadedShipById(level, id)))) return;
        var unit = CampaignRuntime.unit(level, id);
        if (unit != null) {
            if (unit.shipId != id || !unit.live() || !unit.alive() || unit.shell) return;
            if (unit.kind != CampaignKind.ARMOR && unit.kind != CampaignKind.TRUCK) return;
            int type = unit.kind == CampaignKind.ARMOR ? RemoteBattle.TANK : RemoteBattle.TRUCK;
            CampaignCombat.damage(level, unit, RemoteBattle.armorDamage(round, type), owner);
            return;
        }
        // The same exclusive ledger choice as RemoteVehicle.apply. TAOV posts its own damage event.
        if (FriendlyArmor.frontAlly(level, id) || FriendlyArmor.frontEnemy(level, id)
                || FriendlyArmor.campaignToken(level, id) != null) {
            AiCombatMass.remoteLoss(level, id, RemoteBattle.armorDamage(round, RemoteBattle.TANK) / CampaignKind.ARMOR.hp);
        }
    }
}
