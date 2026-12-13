import com.yourname.radaraddon.radionet.*;
import com.yourname.radaraddon.WeaponFlightChunkSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.Entity;
import rbasamoyai.createbigcannons.munitions.big_cannon.FuzedBigCannonProjectile;
import java.util.UUID;

/** Identical production call and assertion on new and unmodified old source. */
public class CannonRejectedCheck {
    public static void main(String[] args) {
        MinecraftServer server=new MinecraftServer();ServerLevel level=new ServerLevel(server,Level.OVERWORLD);level.accept=false;
        Vec3 from=new Vec3(100,464,0),hit=new Vec3(160,64,0),velocity=new Vec3(1,-2,0);
        MiluStrikeJob job=new MiluStrikeJob(UUID.randomUUID(),Level.OVERWORLD,BlockPos.ZERO,(byte)4,(byte)40,1,true,Vec3.ZERO,hit,0,80,0,600,5,false,0);
        Entity projectile=new FuzedBigCannonProjectile(level);
        boolean accepted=MiluStrikeCannon.launch(level,job,MiluStrikeCatalog.byId((byte)40),projectile,from,hit,(ServerPlayer)null,velocity);
        if(accepted)throw new AssertionError("rejected addFreshEntity must report failure; old implementation falsely reported success");
        if(WeaponFlightChunkSupport.pulses!=0)throw new AssertionError("rejected native shell must not issue flight pulse");
        System.out.println("CannonRejectedCheck PASS: rejected native insertion reports false and zero pulses");
    }
}
