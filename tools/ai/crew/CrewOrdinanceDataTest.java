import com.yourname.radaraddon.ordnance.*;
import com.yourname.radaraddon.crew.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;

/** Actual production NBT helpers and persistent weapon identities on the project classpath; no world launched. */
public final class CrewOrdinanceDataTest {
    static int checks;
    static void ok(boolean value,String why) { checks++;if(!value) throw new AssertionError(why); }
    public static void main(String[] args) throws Exception {
        var copy=OrdinanceLaunch.class.getDeclaredMethod("copyGps",CompoundTag.class,CompoundTag.class,ServerLevel.class);
        copy.setAccessible(true);
        for(boolean explicit:new boolean[]{false,true}) {
            var from=new CompoundTag();from.putDouble("target_x",0);from.putDouble("target_y",0);from.putDouble("target_z",0);
            from.putBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT,explicit);var to=new CompoundTag();
            copy.invoke(null,from,to,null);
            ok(to.contains("target_x")==explicit,"only explicitly programmed origin is inherited by native launch");
            ok(to.getBoolean(OrdinanceBallisticFlight.NBT_FIXED_POINT)==explicit,"origin marker travels with its point");
        }
        for(boolean legacy:new boolean[]{false,true}) for(int i=1;i<=64;i++) {
            var from=new CompoundTag();from.putDouble(legacy?"x_target":"target_x",i*10);
            from.putDouble(legacy?"y_target":"target_y",80);from.putDouble(legacy?"z_target":"target_z",-i*20);
            from.putString("频道","channel-4");var to=new CompoundTag();copy.invoke(null,from,to,null);
            ok(to.getDouble("target_x")==i*10&&to.getDouble("x_target")==i*10&&to.getDouble("target_z")==-i*20,"native old and current coordinate keys preserved");
            ok(to.getString("频道").equals("channel-4"),"native laser channel preserved");
        }
        var bad=new CompoundTag();bad.putDouble("target_x",Double.NaN);bad.putDouble("target_y",10);bad.putDouble("target_z",20);
        var rejected=new CompoundTag();copy.invoke(null,bad,rejected,null);ok(!rejected.contains("target_x"),"non-finite native programming rejected");
        byte[] kinds={0,1,13,10,7};
        var build=new OrdinanceBuild(kinds,7300,8000,2700,8760,2,3,false,OrdinanceKind.NOSE_CLUSTER,OrdinanceKind.GUIDE_ARH,true);
        var data=new CompoundTag();build.stamp(data);
        ok(data.getInt(OrdinanceBallisticFlight.NBT_FUEL_LEFT)==7300&&data.getInt(OrdinanceBallisticFlight.NBT_FUEL_Q)==8000,"actual loaded fuel stays distinct from quota");
        ok(data.getByte(OrdinanceBallisticFlight.NBT_NOSE)==7&&data.getByte(OrdinanceBallisticFlight.NBT_GUIDE)==10&&data.getBoolean(OrdinanceBallisticFlight.NBT_ECM),"original warhead/guidance/ECM codes preserved");
        ok(Math.abs(build.hePower()-(14+8*2700f/5000+6))<.0001,"original blast formula remains in effect");
        for(Direction direction:Direction.Plane.HORIZONTAL) {
            var frame=new CrewWeaponFrame(new BlockPos(100,80,200),direction);
            var moved=new CrewWeaponFrame(new BlockPos(-200,90,500),direction.getOpposite());
            for(int i=0;i<64;i++) {
                var pos=new BlockPos(100+i,81,203);
                var mount=new CrewWeaponMount(CrewWeaponMount.id("modular_missile",pos),Component.literal("missile"),pos,CrewGunBackend.NONE);
                var ref=CrewWeaponRef.read(CrewWeaponRef.of(mount,frame).save());
                ok(ref!=null&&ref.resolve(frame).equals(mount.id()),"engine identity survives actual NBT");
                ok(ref.rebase(frame,moved).resolve(moved).equals(mount.id()),"seat-frame change keeps selected engine address");
            }
        }
        ok(CrewGunRules.R_FUEL==16&&CrewGunRules.R_INCOMPLETE==15,"new reason appended without renumbering");
        System.out.println("PASS "+checks+" actual production modular NBT/coordinate/identity checks");
    }
}
