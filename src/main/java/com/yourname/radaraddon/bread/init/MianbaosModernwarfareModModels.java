package com.yourname.radaraddon.bread.init;

import com.yourname.radaraddon.bread.client.model.ModelLmur305;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.api.distmarker.Dist;
import com.yourname.radaraddon.bread.client.model.Model凝固汽油弹实体;
import com.yourname.radaraddon.bread.client.model.Model白磷弹炸弹实体;
import com.yourname.radaraddon.bread.client.model.Model陆基垂发高爆导弹实体;
import com.yourname.radaraddon.bread.client.model.Model陆基垂发集束导弹实体;
import com.yourname.radaraddon.bread.client.model.Model陆基垂发巡航导弹实体;
import com.yourname.radaraddon.bread.client.model.Model反导导弹实体;
import com.yourname.radaraddon.bread.client.model.Model地基导弹1_Converted;
import com.yourname.radaraddon.bread.client.model.Model复合制导炸弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model导弹2_Converted;
import com.yourname.radaraddon.bread.client.model.Model小炸弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model巡航导弹实体;
import com.yourname.radaraddon.bread.client.model.Model巡航核导弹实体;
import com.yourname.radaraddon.bread.client.model.Model战斗机座椅2;
import com.yourname.radaraddon.bread.client.model.Model核炸弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model激光制导导弹实体;
import com.yourname.radaraddon.bread.client.model.Model激光制导导弹二型实体;
import com.yourname.radaraddon.bread.client.model.Model激光制导炸弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model火箭弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹1_Converted;
import com.yourname.radaraddon.bread.client.model.ModelTvGuidedMissile;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹2_Converted;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹实体;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹二型实体;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹攻顶实体;
import com.yourname.radaraddon.bread.client.model.Model空对地导弹攻顶二型实体;
import com.yourname.radaraddon.bread.client.model.Model航空炸弹1_Converted;
import com.yourname.radaraddon.bread.client.model.Model近距离格斗导弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model近距离格斗导弹实体;
import com.yourname.radaraddon.bread.client.model.Model近距离格斗导弹二型实体;
import com.yourname.radaraddon.bread.client.model.Model远程空空导弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model远程空空导弹实体;
import com.yourname.radaraddon.bread.client.model.Model远距离空空导弹二型实体;
import com.yourname.radaraddon.bread.client.model.Model中距离空空导弹实体;
import com.yourname.radaraddon.bread.client.model.Model中距离空空导弹二型实体;
import com.yourname.radaraddon.bread.client.model.ModelArmMissile;
import com.yourname.radaraddon.bread.client.model.Model钻地弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model陆基巡航导弹实体;
import com.yourname.radaraddon.bread.client.model.Model陆基巡航核导弹实体;
import com.yourname.radaraddon.bread.client.model.Model陆基高爆导弹实体;
import com.yourname.radaraddon.bread.client.model.Model集束炸弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model高爆火箭弹实体;
import com.yourname.radaraddon.bread.client.model.ModelGaoBaoYuLei;

import com.yourname.radaraddon.bread.client.model.Model反坦克导弹普通实体;
import com.yourname.radaraddon.bread.client.model.Model中等航空炸弹实体;
import com.yourname.radaraddon.bread.client.model.Model高阻炸弹实体;
import com.yourname.radaraddon.bread.client.model.Model单兵防空导弹实体;
import com.yourname.radaraddon.bread.client.model.Model滑翔炸弹实体;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹_Converted;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹燃烧实体;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹毒气实体;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹烟雾实体;
import com.yourname.radaraddon.bread.client.model.Model迫击炮弹制导实体;
@Mod.EventBusSubscriber(bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public class MianbaosModernwarfareModModels {
    @SubscribeEvent
    public static void registerLmurModels(ModelEvent.RegisterAdditional event) {
        ModelLmur305.register(event);
    }

	@SubscribeEvent
	public static void registerLayerDefinitions(EntityRenderersEvent.RegisterLayerDefinitions event) {
		event.registerLayerDefinition(Model凝固汽油弹实体.LAYER_LOCATION, Model凝固汽油弹实体::createBodyLayer);
		event.registerLayerDefinition(Model白磷弹炸弹实体.LAYER_LOCATION, Model白磷弹炸弹实体::createBodyLayer);
		event.registerLayerDefinition(Model陆基垂发高爆导弹实体.LAYER_LOCATION, Model陆基垂发高爆导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model陆基垂发集束导弹实体.LAYER_LOCATION, Model陆基垂发集束导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model陆基垂发巡航导弹实体.LAYER_LOCATION, Model陆基垂发巡航导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model反导导弹实体.LAYER_LOCATION, Model反导导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model地基导弹1_Converted.LAYER_LOCATION, Model地基导弹1_Converted::createBodyLayer);
		event.registerLayerDefinition(Model复合制导炸弹_Converted.LAYER_LOCATION, Model复合制导炸弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model导弹2_Converted.LAYER_LOCATION, Model导弹2_Converted::createBodyLayer);
		event.registerLayerDefinition(Model小炸弹_Converted.LAYER_LOCATION, Model小炸弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model巡航导弹实体.LAYER_LOCATION, Model巡航导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model巡航核导弹实体.LAYER_LOCATION, Model巡航核导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model战斗机座椅2.LAYER_LOCATION, Model战斗机座椅2::createBodyLayer);
		event.registerLayerDefinition(Model核炸弹_Converted.LAYER_LOCATION, Model核炸弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model激光制导导弹实体.LAYER_LOCATION, Model激光制导导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model激光制导导弹二型实体.LAYER_LOCATION, Model激光制导导弹二型实体::createBodyLayer);
		event.registerLayerDefinition(Model激光制导炸弹_Converted.LAYER_LOCATION, Model激光制导炸弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model火箭弹_Converted.LAYER_LOCATION, Model火箭弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹1_Converted.LAYER_LOCATION, Model空对地导弹1_Converted::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹2_Converted.LAYER_LOCATION, Model空对地导弹2_Converted::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹实体.LAYER_LOCATION, Model空对地导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹二型实体.LAYER_LOCATION, Model空对地导弹二型实体::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹攻顶实体.LAYER_LOCATION, Model空对地导弹攻顶实体::createBodyLayer);
		event.registerLayerDefinition(Model空对地导弹攻顶二型实体.LAYER_LOCATION, Model空对地导弹攻顶二型实体::createBodyLayer);
		event.registerLayerDefinition(Model航空炸弹1_Converted.LAYER_LOCATION, Model航空炸弹1_Converted::createBodyLayer);
		event.registerLayerDefinition(Model近距离格斗导弹_Converted.LAYER_LOCATION, Model近距离格斗导弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model近距离格斗导弹实体.LAYER_LOCATION, Model近距离格斗导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model近距离格斗导弹二型实体.LAYER_LOCATION, Model近距离格斗导弹二型实体::createBodyLayer);
		event.registerLayerDefinition(Model远程空空导弹_Converted.LAYER_LOCATION, Model远程空空导弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model远程空空导弹实体.LAYER_LOCATION, Model远程空空导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model远距离空空导弹二型实体.LAYER_LOCATION, Model远距离空空导弹二型实体::createBodyLayer);
		event.registerLayerDefinition(Model中距离空空导弹实体.LAYER_LOCATION, Model中距离空空导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model中距离空空导弹二型实体.LAYER_LOCATION, Model中距离空空导弹二型实体::createBodyLayer);
		event.registerLayerDefinition(ModelArmMissile.LAYER_LOCATION, ModelArmMissile::createBodyLayer);
		event.registerLayerDefinition(Model钻地弹_Converted.LAYER_LOCATION, Model钻地弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model陆基巡航导弹实体.LAYER_LOCATION, Model陆基巡航导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model陆基巡航核导弹实体.LAYER_LOCATION, Model陆基巡航核导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model陆基高爆导弹实体.LAYER_LOCATION, Model陆基高爆导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model集束炸弹_Converted.LAYER_LOCATION, Model集束炸弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model高爆火箭弹实体.LAYER_LOCATION, Model高爆火箭弹实体::createBodyLayer);
		event.registerLayerDefinition(ModelGaoBaoYuLei.LAYER_LOCATION, ModelGaoBaoYuLei::createBodyLayer);
		event.registerLayerDefinition(Model反坦克导弹普通实体.LAYER_LOCATION, Model反坦克导弹普通实体::createBodyLayer);
		event.registerLayerDefinition(Model中等航空炸弹实体.LAYER_LOCATION, Model中等航空炸弹实体::createBodyLayer);
		event.registerLayerDefinition(Model高阻炸弹实体.LAYER_LOCATION, Model高阻炸弹实体::createBodyLayer);
		event.registerLayerDefinition(Model单兵防空导弹实体.LAYER_LOCATION, Model单兵防空导弹实体::createBodyLayer);
		event.registerLayerDefinition(Model滑翔炸弹实体.LAYER_LOCATION, Model滑翔炸弹实体::createBodyLayer);
		event.registerLayerDefinition(ModelTvGuidedMissile.LAYER_LOCATION, ModelTvGuidedMissile::createBodyLayer);
		event.registerLayerDefinition(Model迫击炮弹_Converted.LAYER_LOCATION, Model迫击炮弹_Converted::createBodyLayer);
		event.registerLayerDefinition(Model迫击炮弹燃烧实体.LAYER_LOCATION, Model迫击炮弹燃烧实体::createBodyLayer);
		event.registerLayerDefinition(Model迫击炮弹毒气实体.LAYER_LOCATION, Model迫击炮弹毒气实体::createBodyLayer);
		event.registerLayerDefinition(Model迫击炮弹烟雾实体.LAYER_LOCATION, Model迫击炮弹烟雾实体::createBodyLayer);
		event.registerLayerDefinition(Model迫击炮弹制导实体.LAYER_LOCATION, Model迫击炮弹制导实体::createBodyLayer);
		event.registerLayerDefinition(com.yourname.radaraddon.bread.client.model.ModelBreadHmgBullet.LAYER_LOCATION, com.yourname.radaraddon.bread.client.model.ModelBreadHmgBullet::createBodyLayer);
		event.registerLayerDefinition(com.yourname.radaraddon.bread.client.model.Model单兵反坦克火箭弹实体.LAYER_LOCATION, com.yourname.radaraddon.bread.client.model.Model单兵反坦克火箭弹实体::createBodyLayer);
	}
}
