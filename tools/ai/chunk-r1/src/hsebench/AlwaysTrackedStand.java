package hsebench;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
/** Server-only fixture; the client receives the ordinary vanilla ghast type (large enough to render at 144 m). */
public final class AlwaysTrackedStand extends Ghast {
    public AlwaysTrackedStand(Level level){super(EntityType.f_20453_,level);m_21557_(true);m_20242_(true);m_20331_(true);}
    @Override public boolean m_142389_(){return true;}
    @Override protected boolean m_8028_(){return false;} // private peaceful world: do not remove the witness
    @Override public boolean m_6785_(double distance){return false;}
}
