import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
public final class PacketRoundTrip {
  static int checks;
  static void check(boolean b, String why) { ++checks; if(!b) throw new AssertionError(why); }
  public static void main(String[] args) {
    SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
    SoundEvent sound = SoundEvent.createVariableRangeEvent(new ResourceLocation("radaraddon", "aps_fire"));
    check(sound.getRange(3.0f)==48.0f, "native volume range");
    var original = new ClientboundSoundPacket(Holder.direct(sound),SoundSource.BLOCKS,128.25,64.5,-900.125,3.0f,0.95f,123456L);
    FriendlyByteBuf out = new FriendlyByteBuf(Unpooled.buffer()); original.write(out);
    var copy = new ClientboundSoundPacket(out);
    check(copy.getSound().value().getLocation().equals(sound.getLocation()), "direct sound resource roundtrip");
    check(copy.getSound().value().getRange(3.0f)==48.0f, "direct sound range roundtrip");
    check(copy.getSource()==SoundSource.BLOCKS, "sound category");
    check(copy.getX()==128.25 && copy.getY()==64.5 && copy.getZ()==-900.125, "world sound position");
    check(copy.getVolume()==3.0f && copy.getPitch()==0.95f && copy.getSeed()==123456L, "sound properties");
    out.release();
    var particles = new ClientboundLevelParticlesPacket(ParticleTypes.FLASH,true,128.25,64.5,-900.125,0.0f,0.0f,0.0f,0.0f,1);
    out = new FriendlyByteBuf(Unpooled.buffer()); particles.write(out);
    var pcopy = new ClientboundLevelParticlesPacket(out);
    check(pcopy.isOverrideLimiter(), "long-range client override survives wire");
    check(pcopy.getParticle().getType()==ParticleTypes.FLASH, "flash type survives wire");
    check(pcopy.getCount()==1, "flash count");
    check(pcopy.getX()==128.25 && pcopy.getY()==64.5 && pcopy.getZ()==-900.125, "world particle position");
    out.release();
    System.out.println("PASS actual MC 1.20.1 packet roundtrips: " + checks + " assertions");
  }
}
