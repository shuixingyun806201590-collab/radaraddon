package com.yourname.radaraddon.munitions.kg;

import com.yourname.radaraddon.bread.entity.BombtansheEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Falling KG bomb. A BombtansheEntity so every existing free-fall rule applies unchanged: BombexplodeProcedure's heavy
 * branch, BombAero NORMAL drag, BombDropSafe, fall audio. The class name keeps "bombtanshe" for TaovHeBlast.bombHe.
 * Only the look (KgBombRenderer) and, above 110KG, the blast power ({@link KgBombType#power}) differ.
 * Not in MunitionTypes.CATALOG (exact-class match): like the fire / cluster / PBK bombs it stays an ordinary entity.
 */
public class KgBombtansheEntity extends BombtansheEntity {
    public KgBombtansheEntity(EntityType<? extends BombtansheEntity> type, Level level) {
        super(type, level);
    }

    public KgBombType kind() {
        return KgBombRegistry.typeOf(getType());
    }

    /** Dropped from the compact bay: drawn at the bay's 0.5 scale. */
    public boolean compact() {
        return KgBombRegistry.isCompact(getType());
    }

    @Override
    @net.minecraftforge.api.distmarker.OnlyIn(net.minecraftforge.api.distmarker.Dist.CLIENT)
    public ItemStack getItem() {
        return new ItemStack(KgBombRegistry.BOMBS.get(kind()).get());
    }

    @Override
    protected ItemStack getPickupItem() {
        return new ItemStack(KgBombRegistry.BOMBS.get(kind()).get());
    }
}
