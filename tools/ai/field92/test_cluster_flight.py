"""Source-level regression checks for independent flight. No Java, game or save access."""
from weapon_audit import code, tags


def ordered(source, *fragments):
    cursor = 0
    for fragment in fragments:
        cursor = source.index(fragment, cursor) + len(fragment)


def check():
    ids = {"cluster_sub", "agm154a", "pbk500", "spbe_k"}
    for group in ("chunk_free_weapons", "chunkload_weapons", "far_visible_weapons"):
        assert ids <= tags(group, set()), group
        assert "soldier_grenade" not in tags(group, set()), group
    assert "soldier_grenade" in tags("far_visible_exempt", set())
    assert "quad_modular_missile" in tags("chunk_free_weapons", set()) & tags("far_visible_weapons", set())

    native = code("ChunkFreeWeapons")
    ordered(native, "independentSweep(Entity e)", "pbk.PbkBombEntity", "big_cannon.ClusterSubProjectile",
            "if (independentSweep(e)) continue;", "entry.hull.poll(")
    guard = code("ClusterFlight")
    ordered(guard, "VS2ShipOps.looksLikeShipyardCoord", "++waiting > 3600", "!terminal && RiderChunkGate.chunkFree()",
            "getChunkNow(", "peekChunkFree(", "offerChunkFree(", "complete = false;", "AmmoChunkLeases.request(",
            "LeasePurpose.COLLISION", "return complete;")
    assert ".getChunk(" not in guard and "addRegionTicket(" not in guard
    ordered(code("AmmoChunkLeases"), "chunkRegionTouchesShipyard(", "MAX_PENDING")
    ordered(code("PbkTrace"), "VsPhysics.rayShips(", "WorldShipRayClip.clipMunition(")
    pbk = code("PbkBombEntity")
    ordered(pbk, "flight.ready(", "life--;return;", "PbkTrace.contact(sl,old,next,skip)", "!ray.complete()",
            "life--;return;", "!below.complete()", "life--;return;", "flight.advanced()", "setDeltaMovement(velocity)",
            "finished=true;PbkBlast.apply(", "if(split)open(sl,false)", "if(opening>0||finished)return;",
            "opening=1;", "PbkRules.SUBMUNITIONS", "sl.addFreshEntity(sub)")
    assert pbk.count("PbkBlast.apply(") == 1
    split = code("ClusterMunitionProjectile").split("private void split()", 1)[1].split("private Vec3 rotateToAxis", 1)[0]
    ordered(split, 'putBoolean("did_split", true)', "worldPosForFlightTicket(", "CbcMsApSpawn.spawnApShot(",
            "continue;", "new ClusterSubProjectile(", "CampaignCbcHits.SHOOTER", "addFreshEntity(sub)")
    assert ".explode(" not in split
    sub = code("ClusterSubProjectile")
    ordered(sub, "flight.ready(", "age + 1 >= MAX_FUSE", "PbkTrace.contact(", "!ray.complete()",
            "flight.advanced();", "MAX_FUSE - ++age", "setDeltaMovement(vel)", "setPos(ray.hit().miss()",
            "fuse == 0) explode();", "if (exploded || !isAlive()) return;", "exploded = true;",
            "WeaponDestruction.atStorage(", "this.entityData.set(FUSE, MAX_FUSE - age)")
    assert "move(MoverType" not in sub and sub.count("WeaponDestruction.atStorage(") == 1
    assert "instanceof com.yourname.radaraddon.destruction.DestructionExplosion" in code("CampaignProtection")
    ordered(code("WeaponDestruction"), "if(submitted)", "CampaignCollision.blast(")
    print("PASS: source checks for four independent projectile IDs, terrain waits, child ownership and single impact routes")


if __name__ == "__main__":
    check()
