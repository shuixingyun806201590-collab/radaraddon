package hsebench;
import java.util.*;
import java.net.*;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.ChunkPos;
/** In-process packet collector for a second real ServerPlayer. This is not a second rendered Minecraft client. */
public final class GroundConnection extends Connection {
    final Set<Long> chunks=new HashSet<>();
    final ArrayDeque<Packet<ServerGamePacketListener>> replies=new ArrayDeque<>();
    long deliveries,forgets;
    boolean connected=true;
    final io.netty.channel.embedded.EmbeddedChannel embedded;
    public GroundConnection(){super(PacketFlow.SERVERBOUND);embedded=new io.netty.channel.embedded.EmbeddedChannel(this);}
    @Override public boolean m_129536_(){return connected;}
    @Override public boolean m_129531_(){return true;}
    @Override public SocketAddress m_129523_(){return new InetSocketAddress(InetAddress.getLoopbackAddress(),0);}
    @Override public void m_129507_(net.minecraft.network.chat.Component reason){connected=false;}
    @Override public void m_129512_(Packet<?> packet){capture(packet);}
    @Override public void m_243124_(Packet<?> packet,PacketSendListener callback){capture(packet);}
    public void acknowledge(){
        if(m_129538_() instanceof ServerGamePacketListener listener)while(!replies.isEmpty())replies.remove().m_5797_(listener);
    }
    private void capture(Packet<?> packet){
        if(packet instanceof ClientboundLevelChunkWithLightPacket c){deliveries++;chunks.add(ChunkPos.m_45589_(c.m_195717_(),c.m_195718_()));}
        else if(packet instanceof ClientboundForgetLevelChunkPacket c){forgets++;chunks.remove(ChunkPos.m_45589_(c.m_132149_(),c.m_132152_()));}
        else if(packet instanceof ClientboundKeepAlivePacket c)replies.add(new ServerboundKeepAlivePacket(c.m_132219_()));
        else if(packet instanceof ClientboundPlayerPositionPacket c)replies.add(new ServerboundAcceptTeleportationPacket(c.m_132825_()));
    }
}
