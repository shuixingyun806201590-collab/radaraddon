package com.yourname.radaraddon.cannon.lance;

/** A transient loss of the pose hides the effect, without synthesizing a key release. */
public final class LimbBeamCycle {
    private int missed;
    public static final int MAX_PAUSE=12, LIMIT=100;

    public boolean holding() { return missed>0; }
    public void reset() { missed=0; }

    public LanceStep tick(LanceCore core, boolean requested, boolean clear, int radiators, LanceCore.Energy energy) {
        boolean live=core.phase()==LancePhase.FIRING;
        boolean capped=live && core.fireTicks()>=LIMIT;
        boolean engaged=live || core.phase()==LancePhase.CHARGING;
        if (requested && !clear && !capped && engaged && missed<MAX_PAUSE) {
            // Send the visual stop on the first missed tick. No beam, damage or power draw while paused.
            LanceStep hidden=new LanceStep();
            hidden.phaseChanged=missed++==0;
            return hidden;
        }
        boolean resume=missed!=0;
        missed=0;
        LanceStep out=core.tick(requested && clear && !capped,radiators,energy);
        if (resume) out.phaseChanged=true;
        return out;
    }
}
