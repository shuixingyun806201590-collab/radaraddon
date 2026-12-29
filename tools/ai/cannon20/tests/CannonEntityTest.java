package com.yourname.radaraddon.cannon;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.Vec3;
import static com.yourname.radaraddon.cannon.CannonSoundRules.*;

public final class CannonEntityTest {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) throws ReflectiveOperationException {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        // Vanilla bootstrap has no Forge fluid registry. Supply the empty-fluid marker and initial capacity
        // in this isolated test JVM so the actual Entity constructor and discard method can run.
        if (net.minecraftforge.registries.ForgeRegistries.FLUID_TYPES.get() == null) {
            var size = net.minecraftforge.fluids.FluidType.SIZE;
            var supplier = size.getClass().getDeclaredField("supplier");
            supplier.setAccessible(true);
            supplier.set(size, (java.util.function.Supplier<Integer>)() -> 4);
            var value = net.minecraftforge.registries.RegistryObject.class.getDeclaredField("value");
            value.setAccessible(true);
            value.set(net.minecraftforge.common.ForgeMod.EMPTY_TYPE,
                    new net.minecraftforge.fluids.FluidType(net.minecraftforge.fluids.FluidType.Properties.create()));
        }
        // Stand-in registered type. Only the shape metadata is used in this worldless lifecycle test.
        @SuppressWarnings("unchecked")
        var type = (EntityType<AutocannonShellEntity>)(EntityType<?>)EntityType.ARROW;
        Vec3 muzzle = new Vec3(91.4,123,-183);
        int checks=0;
        for (var gun : AircraftCannonProfile.values()) {
            check(gun.penetration(CannonAmmo.HEI)==.8);
            for (var ammo : CannonAmmo.values()) if (gun.accepts(ammo)) {
                var shell = new AutocannonShellEntity(type, null);
                var copy = new AutocannonShellEntity(type, null);
                var speed = new Vec3(gun.speed(ammo), 0, 0);
                shell.launch(muzzle, speed, 0, gun, ammo, true);
                shell.tickCount=12;
                var buf = new FriendlyByteBuf(Unpooled.buffer());
                shell.writeSpawnData(buf);
                copy.setPos(muzzle);
                copy.readSpawnData(buf);
                check(buf.readableBytes()==0);
                buf.release();
                check(copy.tickCount==12 && copy.getDeltaMovement().equals(speed) && copy.ammoType()==ammo);
                check(copy.xo==muzzle.x && copy.yo==muzzle.y && copy.zo==muzzle.z);
                check(copy.caliberMm()==gun.caliberMm && copy.baseDamage()==gun.direct(ammo,false));
                check(copy.armorMult()==gun.penetration(ammo) && copy.splashRadiusOuter()==gun.radius(ammo));
                check(copy.splashRadiusFull()==gun.fullRadius(ammo) && copy.armingDistance()==(ammo==CannonAmmo.VT?12:0));
                check(copy.maxAge()==(gun.rapid()?40:60));
                copy.tickCount=copy.maxAge()-1;
                check(!copy.retireExpired() && !copy.isRemoved());
                ++copy.tickCount;
                check(copy.retireExpired() && copy.isRemoved()
                        && copy.getRemovalReason()==net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
                checks++;
            }
            for (int d=0;d<=range(gun);d++) {
                double w=0;
                for (int layer=0;layer<=FAR;layer++) {
                    float factor=weight(layer,false,d);
                    w+=factor*factor;
                    check(weight(layer,true,d)==(layer==CAB?1:0));
                }
                check(Math.abs(w-1)<1e-6 && gain(gun,false,d)>=gain(gun,false,d+1));
            }
        }
        check(cabin(1,1,true) && !cabin(1,1,false) && !cabin(1,2,true) && !cabin(0,0,true));
        System.out.println("CannonEntityTest PASS payloads="+checks+" spawn, muzzle, maxAge=40/60, discard, cabin, distance crossfades");
    }
}
