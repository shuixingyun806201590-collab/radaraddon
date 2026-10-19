package com.yourname.radaraddon.campaign;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.api.distmarker.Dist;
import java.util.function.Supplier;
public record CampaignSnapshotPacket(CompoundTag data,boolean open){
    /** 战役停用：让客户端清掉地图/控制区/目标点。 */
    public static CampaignSnapshotPacket cleared(){CompoundTag t=new CompoundTag();t.putBoolean("cleared",true);return new CampaignSnapshotPacket(t,false);}
    public static void encode(CampaignSnapshotPacket p,FriendlyByteBuf b){b.writeNbt(p.data);b.writeBoolean(p.open);}
    public static CampaignSnapshotPacket decode(FriendlyByteBuf b){CompoundTag t=b.readNbt();return new CampaignSnapshotPacket(t==null?new CompoundTag():t,b.readBoolean());}
    public static void handle(CampaignSnapshotPacket p,Supplier<NetworkEvent.Context> s){var c=s.get();c.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,()->()->com.yourname.radaraddon.campaign.client.CampaignClient.accept(p)));c.setPacketHandled(true);}
}
