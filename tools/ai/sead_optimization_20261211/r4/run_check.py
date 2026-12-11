#!/usr/bin/env python3
"""Compile actual R4 grouping and particle budget helpers, verify boundary anchors."""
from pathlib import Path
import subprocess, tempfile
HERE=Path(__file__).resolve().parent
ROOT=HERE.parents[3]
SRC=ROOT/"src/main/java/com/yourname/radaraddon/destruction"
index=(SRC/"DestructionFrameIndex.java").read_text()
particles=(SRC/"DestructionParticleBudget.java").read_text()
service=(SRC/"WeaponDestructionService.java").read_text()
breaker=(SRC/"DestructionBreaker.java").read_text()
job=(SRC/"DestructionJob.java").read_text()
assert "job.domains.size() > 1 ? new DestructionFrameIndex<>() : null" in service
assert "frameCells==null?job.commits:frameCells.at(frame.dimension,frame.shipId)" in service
assert "new ExplosionEvent.Detonate(level,explosion,new ArrayList<>())" in service
assert "AirshipCombatHooks.onExplosionAffect(level,cell.ref.pos(),0.28f)" in service
assert "BlockPos.MutableBlockPos q=new BlockPos.MutableBlockPos()" in service
assert "DestructionBreaker.settle(level,pos,cell.state)" in service
assert "DestructionParticleBudget.exhausted(server)" in breaker
assert "if(event!=2001||DEPTH.get()==0)return false;" in particles
assert "sent++>=32" in particles and "sent >= 32" in particles
assert "DestructionBreaker.breakBlock(l,p,drop)" in service
assert "PHASE_CELLS=64" in job and "RAY_CELLS=256" in job
assert "return settle(service,level)" in job
print("PASS R4 source safety guards: event, break, VS, 64-cell settle, old budgets",flush=True)
files=[SRC/"DestructionFrameIndex.java",SRC/"DestructionParticleBudget.java",HERE/"R4ProductionCheck.java"]
files+=list((HERE/"stubs").rglob("*.java"))
with tempfile.TemporaryDirectory(prefix="radar-r4-") as tmp:
    subprocess.run(["javac","--release","17","-encoding","UTF-8","-d",tmp]+list(map(str,files)),check=True)
    subprocess.run(["java","-ea","-cp",tmp,
        "com.yourname.radaraddon.destruction.R4ProductionCheck"],check=True)
print("PASS R4 isolated Java; full Forge/CBC/VS/real tick FPS NOT_RUN",flush=True)
