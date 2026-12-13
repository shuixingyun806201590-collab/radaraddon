package com.yourname.radaraddon.ai.ground.guards;

import com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.index.TaovEffects;
import com.yourname.radaraddon.mixin.taov.MixinAIManagerGuardCasualty;
import java.lang.reflect.Method;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Executes real mixin callbacks by reflection; the native host method's queue is an explicit deterministic boundary. */
public final class NativeDeathChecks {
    private static int assertions,scenarios,failures;
    private static void check(boolean value,String reason){assertions++;if(!value)throw new AssertionError(reason);}
    private static void scenario(String name,Runnable body){scenarios++;try{body.run();System.out.println("PASS "+name);}
        catch(AssertionError error){failures++;System.out.println("FAIL "+name+": "+error.getMessage());}}

    static final class NativeQueue extends MixinAIManagerGuardCasualty implements GroundGuardCasualties.State {
        final boolean guard;final double mass,buff;boolean dead;int innerDiscard,outerDiscard,lateClear,explosions,latches;
        NativeQueue(boolean g,double m,double b){guard=g;mass=m;buff=b;initialMass=100;}
        public double massDeadline(){return .5;}public boolean guard(){return guard;}public double mass(){return mass;}
        public boolean dead(){return dead;}public void die(){if(!dead){dead=true;latches++;}}
        boolean callback(String name){
            try{Method m=MixinAIManagerGuardCasualty.class.getDeclaredMethod(name,CallbackInfo.class);m.setAccessible(true);
                CallbackInfo ci=new CallbackInfo(name,true);m.invoke(this,ci);return ci.isCancelled();}
            catch(NoSuchMethodException missing){if(name.equals("radarGuard$afterNativeCrash")&&Boolean.getBoolean("review.withoutAfterGate"))return false;throw new AssertionError(missing);}
            catch(ReflectiveOperationException failure){throw new AssertionError(failure);}
        }
        void evaluation(){
            if(callback("radarGuard$beforeEvaluation"))return;
            // TAOV 0.7.21 discardOnCondition line 200, including its buff-dependent threshold.
            if(mass<100*massDeadline()/(.95+.05*buff)){
                if(!callback("radarGuard$fatal")){if(!callback("radarGuard$nativeExplosion"))explosions++;innerDiscard++;}
                if(callback("radarGuard$afterNativeCrash"))return;
                // Native outer NO_MASS branch lines 221-222. These callbacks lack incarnation identity.
                outerDiscard++;lateClear++;
            }
            callback("radarGuard$health");
        }
    }
    private static AIManagerBlockEntity manager(){AIManagerBlockEntity m=new AIManagerBlockEntity();
        m.tag.putBoolean(GroundGuardCasualties.DEAD,true);m.players.add(new ServerPlayer());return m;}
    private static void settle(AIManagerBlockEntity m){GroundGuardNativeDeath.settle(m);}
    public static void main(String[] args){
        scenario("HP-zero guard cancels native evaluation queues",()->{var m=new NativeQueue(true,50,1);m.evaluation();
            check(m.dead&&m.latches==1,"guard must latch");check(m.innerDiscard+m.outerDiscard+m.lateClear+m.explosions==0,"native terminal work escaped HEAD gate");
            m.evaluation();check(m.latches==1,"repeated evaluation replayed death");});
        scenario("native buff fatal path cannot enqueue outer stale discard",()->{var m=new NativeQueue(true,51,0);m.evaluation();
            check(m.dead&&m.latches==1,"native crash must latch before HUD zero");check(m.innerDiscard==0,"native crash queued its own discard");
            check(m.outerDiscard==0&&m.lateClear==0,"outer native NO_MASS branch queued stale discard/clear after crash was canceled");
            check(m.explosions==0,"native generic explosion ran");});
        scenario("healthy guard and unrelated native manager retain native behavior",()->{var live=new NativeQueue(true,100,1);live.evaluation();
            check(!live.dead&&live.outerDiscard+live.innerDiscard==0,"healthy guard became terminal");var other=new NativeQueue(false,49,1);other.evaluation();
            check(!other.dead,"unregistered manager entered guard death");check(other.innerDiscard==1&&other.outerDiscard==1&&other.lateClear==1&&other.explosions==1,"unrelated native terminal flow changed");});
        scenario("external native crash uses same cancellation",()->{var m=new NativeQueue(true,100,1);check(m.callback("radarGuard$fatal"),"external crash not canceled");
            check(m.callback("radarGuard$afterNativeCrash"),"outer callback not canceled after external fatal");check(m.callback("radarGuard$nativeExplosion"),"generic explosion not replaced");});
        scenario("native settlement preserves notification loot protection and passengers once",()->{var m=manager();int before=AIManagerBlockEntity.passengerReleases;settle(m);settle(m);
            check(m.notifications==1&&m.notified==AIDestroyType.NO_MASS,"wrong native destruction notification");check(m.loots==1&&m.suppliedLootBoard==m.board,"native loot context changed");
            check(AIManagerBlockEntity.passengerReleases==before+1,"passenger release replayed");check(m.players.get(0).effects.size()==1,"protection replayed");
            var e=m.players.get(0).effects.get(0);check(e.getEffect()==TaovEffects.SHIP_PROTECTION_EFFECT.get()&&e.getDuration()==200&&e.getAmplifier()==0&&!e.isAmbient()&&!e.isVisible(),"native protection values changed");
            check(m.changed==1,"settlement latch should persist once");});
        scenario("reentrant native notification cannot duplicate settlement",()->{var m=manager();m.notificationCallback=()->settle(m);settle(m);
            check(m.notifications==1&&m.loots==1&&m.players.get(0).effects.size()==1,"native notification re-entered terminal effects");});
        scenario("dropLoots false suppresses native rewards and protection",()->{var m=manager();m.board.dropLoots=false;settle(m);
            check(m.notifications==1&&m.loots==0&&m.players.get(0).effects.isEmpty(),"campaign no-loot board was ignored");});
        scenario("manager loot flags and count preserve native conditions",()->{var disabled=manager();disabled.generate=false;settle(disabled);check(disabled.loots==0,"disabled loot ran");
            var empty=manager();empty.lootCount=0;empty.protect=false;settle(empty);check(empty.loots==0&&empty.players.get(0).effects.isEmpty(),"zero loot/protection flags ignored");});
        scenario("missing blackboard retains native default precedence",()->{var m=manager();m.board=null;m.generate=false;m.lootCount=0;settle(m);
            check(m.loots==1&&m.suppliedLootBoard==null&&m.players.get(0).effects.size()==1,"native null-board defaults changed");
            var absent=manager();absent.networkPresent=false;settle(absent);check(absent.loots==1&&absent.suppliedLootBoard==null,"missing native network mishandled");});
        scenario("live removed off-thread and synthetic manager gates",()->{var live=manager();live.tag.remove(GroundGuardCasualties.DEAD);settle(live);check(live.notifications==0&&live.changed==0,"live manager settled");
            var removed=manager();removed.removed=true;settle(removed);check(removed.notifications==0,"removed manager settled");var thread=manager();thread.level.server.sameThread=false;settle(thread);check(thread.notifications==0,"off-thread settlement");
            var fake=manager();fake.level.live=false;settle(fake);check(fake.notifications==0,"synthetic level settlement");});
        scenario("persistent settlement does not replay after manager reload",()->{var old=manager();settle(old);var loaded=manager();loaded.tag=old.tag.copy();settle(loaded);
            check(loaded.notifications==0&&loaded.loots==0&&loaded.players.get(0).effects.isEmpty(),"saved settlement replayed");var fresh=manager();settle(fresh);check(fresh.notifications==1,"fresh incarnation inherited old settlement");});
        scenario("native notification failure keeps death one-shot and still grants permitted rewards",()->{var m=manager();m.failNotify=true;settle(m);settle(m);
            check(m.notifications==1&&m.loots==1&&m.players.get(0).effects.size()==1,"one native stage prevented remaining settlement or retried");});
        System.out.println("NativeDeathChecks scenarios="+scenarios+" assertions="+assertions+" failures="+failures);
        if(failures!=0)throw new AssertionError("native casualty regressions");
    }
}
