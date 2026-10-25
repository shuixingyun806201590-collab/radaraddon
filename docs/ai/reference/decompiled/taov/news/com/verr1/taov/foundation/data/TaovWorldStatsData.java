/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.verr1.controlcraft.utils.CompoundTagBuilder
 *  com.verr1.controlcraft.utils.SerializeUtils
 *  com.verr1.controlcraft.utils.Serializer
 *  com.verr1.taov.foundation.data.world.WorldPeriodicalProperties
 *  com.verr1.taov.foundation.type.world.WorldStatus
 *  net.minecraft.nbt.CompoundTag
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.world.WorldPeriodicalProperties;
import com.verr1.taov.foundation.type.world.WorldStatus;
import com.verr1.taov.items.economy_daily.NewsEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovWorldStatsData {
    public static final Serializer<TaovWorldStatsData> SER = SerializeUtils.of(TaovWorldStatsData::serialize, TaovWorldStatsData::deserialize);
    public double enemyStrengthModifier;
    public double stockAmplitudeModifier;
    @NotNull
    public WorldStatus currentWorldStatus;
    @NotNull
    public WorldStatus nextWorldStatus;
    public WorldPeriodicalProperties worldPeriodicalProperties;
    public int days;
    public double threateness = 0.0;
    public int factionMaxLevel = 3;
    public List<NewsEntry> news = new ArrayList<NewsEntry>();

    public TaovWorldStatsData(double enemyStrengthModifier, double stockAmplitudeModifier, @NotNull WorldStatus currentWorldStatus, @NotNull WorldStatus nextWorldStatus, WorldPeriodicalProperties worldPeriodicalProperties, int days, double threateness, int factionMaxLevel, List<NewsEntry> news) {
        this.enemyStrengthModifier = enemyStrengthModifier;
        this.stockAmplitudeModifier = Objects.requireNonNull(stockAmplitudeModifier);
        this.currentWorldStatus = Objects.requireNonNull(currentWorldStatus);
        this.nextWorldStatus = Objects.requireNonNull(nextWorldStatus);
        this.worldPeriodicalProperties = Objects.requireNonNull(worldPeriodicalProperties);
        this.days = days;
        this.threateness = threateness;
        this.factionMaxLevel = factionMaxLevel;
        this.news = news;
    }

    public CompoundTag serialize() {
        return CompoundTagBuilder.create().withCompound("enemyStrengthModifier", SerializeUtils.DOUBLE.serialize((Object)this.enemyStrengthModifier)).withCompound("stockAmplitudeModifier", SerializeUtils.DOUBLE.serialize((Object)this.stockAmplitudeModifier)).withCompound("currentWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize((Object)this.currentWorldStatus)).withCompound("nextWorldStatus", SerializeUtils.ofEnum(WorldStatus.class).serialize((Object)this.nextWorldStatus)).withCompound("worldPeriodicalProperties", WorldPeriodicalProperties.SER.serialize((Object)this.worldPeriodicalProperties)).withCompound("days", SerializeUtils.INT.serialize((Object)this.days)).withCompound("threateness", SerializeUtils.DOUBLE.serialize((Object)this.threateness)).withCompound("factionMaxLevel", SerializeUtils.INT.serialize((Object)this.factionMaxLevel)).withCompound("news", SerializeUtils.ofList(NewsEntry.SER).serialize(this.news)).build();
    }

    public static TaovWorldStatsData deserialize(CompoundTag tag) {
        return new TaovWorldStatsData((Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("enemyStrengthModifier")), (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("stockAmplitudeModifier")), (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("currentWorldStatus")), (WorldStatus)SerializeUtils.ofEnum(WorldStatus.class).deserialize(tag.m_128469_("nextWorldStatus")), (WorldPeriodicalProperties)WorldPeriodicalProperties.SER.deserialize(tag.m_128469_("worldPeriodicalProperties")), (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("days")), (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("threateness")), (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("factionMaxLevel")), (List)SerializeUtils.ofList(NewsEntry.SER).deserialize(tag.m_128469_("news")));
    }

    public void limitAllProperties() {
        this.worldPeriodicalProperties.limitAll();
    }

    public boolean addNews(NewsEntry news, double addRate, double adsRate) {
        if (Math.random() > addRate) {
            return false;
        }
        if (Math.random() < adsRate) {
            this.news.add(0, NewsEntry.randomAd());
            this.limitNewsSize(11);
            return true;
        }
        this.news.add(0, news);
        this.limitNewsSize(11);
        return true;
    }

    public void limitNewsSize(int size) {
        if (this.news.size() > size) {
            this.news = this.news.subList(0, size);
        }
    }
}
