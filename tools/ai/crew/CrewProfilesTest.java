import com.yourname.radaraddon.crew.*;
import com.yourname.radaraddon.ordnance.*;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Actual compiled packet/choice/group code on the project classpath. No game or network transport. */
public final class CrewProfilesTest {
    static int checks;
    static void ok(boolean value,String why) { checks++;if(!value) throw new AssertionError(why); }
    static final class Weapon implements CrewGunBackend {
        int mode,writes;
        public boolean present(ServerLevel l,Object s) { return true; }
        public int owner(ServerLevel l,Object s) { return 0; }
        public Vec3 sightLocal(ServerLevel l,Object s) { return Vec3.ZERO; }
        public void aim(ServerLevel l,Object s,Vec3 p,long t) {}
        public boolean fire(ServerLevel l,Object s,long t) { return false; }
        public void he(ServerLevel l,Object s,boolean he) {}
        public CrewGunReadout readout(ServerLevel l,Object s) { return CrewGunReadout.NONE; }
        public void release(ServerLevel l,Object s,long t,boolean stop) {}
        public CrewWeaponProfile profile(ServerLevel l,Object s) { return new CrewWeaponProfile(31,mode); }
        public void profile(ServerLevel l,Object s,int choice) { mode=choice;writes++; }
    }
    public static void main(String[] args) {
        ok(CrewWeaponProfile.AUTO==OrdinanceFirePlan.PROF_AUTO && CrewWeaponProfile.LOW==OrdinanceFirePlan.PROF_LOW
            && CrewWeaponProfile.HIGH==OrdinanceFirePlan.PROF_HIGH && CrewWeaponProfile.SAM==OrdinanceFirePlan.PROF_SAM
            && CrewWeaponProfile.ALBM==OrdinanceFirePlan.PROF_ALBM,"wire ids agree with native plan ids");
        for(int mask=0;mask<256;mask++) for(int choice=-2;choice<8;choice++) {
            var state=new CrewWeaponProfile(mask,choice);
            ok(state.supported()==(mask&31),"unknown capabilities masked");
            boolean supported=choice>=0&&choice<=4&&(mask&(1<<choice))!=0;
            ok(state.supports(choice)==supported,"invalid shift counts never alias a valid profile");
            ok(state.selected()==(supported?choice:(mask&1)!=0?0:-1),"invalid selected value canonicalized");
            var buf=new FriendlyByteBuf(Unpooled.buffer());
            var packet=new CrewWeaponProfileStatePacket(17,Long.MAX_VALUE-13,state);
            CrewWeaponProfileStatePacket.encode(packet,buf);
            ok(CrewWeaponProfileStatePacket.decode(buf).equals(packet)&&!buf.isReadable(),"actual S2C round trip / no trailing fields");buf.release();
        }
        for(int choice=0;choice<256;choice++) for(int action=0;action<3;action++) {
            var buf=new FriendlyByteBuf(Unpooled.buffer());var packet=new CrewWeaponProfilePacket(1234567890123L,9876543210123L,action,choice);
            CrewWeaponProfilePacket.encode(packet,buf);
            ok(CrewWeaponProfilePacket.decode(buf).equals(packet)&&!buf.isReadable(),"C2S carries intent unchanged for server validation");buf.release();
        }
        var first=new Weapon();var second=new Weapon();var group=new CrewWeaponGroup(List.of(first,second),true);
        group.profile(null,null,CrewWeaponProfile.HIGH);
        ok(first.mode==2&&first.writes==1&&second.writes==0&&group.profile(null,null).selected()==2,"group changes only physical primary");
        ok(CrewGunBackend.NONE.profile(null,null).equals(CrewWeaponProfile.NONE),"other weapon families expose no invented modes");
        ok(new CrewWeaponTools(-1,-1).supported()==255&&new CrewWeaponTools(32,0).supports(32),"profile capability survives optical list mask");
        for(var guide:OrdinanceKind.values()) for(int choice=0;choice<5;choice++) {
            boolean allowed=choice!=3||guide==OrdinanceKind.GUIDE_ARH||guide==OrdinanceKind.GUIDE_SARH;
            ok(((OrdinanceFirePlan.profiles(guide)&(1<<choice))!=0)==allowed,"SAM requires physical radar guidance");
            ok(OrdinanceFirePlan.needsGps(choice)==(choice==1||choice==2||choice==4),"explicit ground / air-drop modes need coordinates");
        }
        System.out.println("PASS "+checks+" actual production flight-choice / packet / primary dispatch checks");
    }
}
