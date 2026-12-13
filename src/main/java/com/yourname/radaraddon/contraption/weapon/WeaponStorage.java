package com.yourname.radaraddon.contraption.weapon;

import java.lang.reflect.Field;
import java.util.Map;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.MountedStorage;
import com.simibubi.create.content.contraptions.MountedStorageManager;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandlerModifiable;

/** A previous mounted-storage entry wins over a stale block NBT inventory, then is removed. */
final class WeaponStorage {
    private static final Field MANAGER=field(Contraption.class,"storage");
    private static final Field ENTRIES=field(MountedStorageManager.class,"storage");
    private WeaponStorage() {}
    private static Field field(Class<?> owner,String name) {
        try { Field f=owner.getDeclaredField(name); f.setAccessible(true); return f; }
        catch (ReflectiveOperationException failure) { throw new ExceptionInInitializerError(failure); }
    }
    @SuppressWarnings("unchecked")
    static void claim(Contraption contraption,BlockPos local,BlockEntity entity) throws IllegalAccessException {
        MountedStorageManager manager=(MountedStorageManager)MANAGER.get(contraption);
        Map<BlockPos,MountedStorage> entries=(Map<BlockPos,MountedStorage>)ENTRIES.get(manager);
        MountedStorage storage=entries.get(local);
        if (storage==null) return;
        CompoundTag before=entity.saveWithFullMetadata();
        try {
          if (storage.isValid()) {
            IItemHandlerModifiable source=storage.getItemHandler();
            IItemHandlerModifiable target=entity.getCapability(ForgeCapabilities.ITEM_HANDLER).orElse(null) instanceof IItemHandlerModifiable h ? h : null;
            Container container=entity instanceof Container c ? c : null;
            int slots=container != null ? container.getContainerSize() : target != null ? target.getSlots() : -1;
            if (slots != source.getSlots()) throw new IllegalStateException("Cannot reconcile mounted weapon inventory at "+local);
            // Validate and copy before changing either owner.
            ItemStack[] copy=new ItemStack[slots];
            for(int i=0;i<slots;i++) copy[i]=source.getStackInSlot(i).copy();
            for(int i=0;i<slots;i++) { if(container!=null) container.setItem(i,copy[i]); else target.setStackInSlot(i,copy[i]); }
            for(int i=0;i<slots;i++) {
                ItemStack accepted=container!=null?container.getItem(i):target.getStackInSlot(i);
                if(!ItemStack.matches(source.getStackInSlot(i),accepted))
                    throw new IllegalStateException("Mounted weapon inventory rejected slot "+i+" at "+local);
            }
          }
          entries.remove(local);
          manager.createHandlers();
        } catch(RuntimeException failure) {
            // No source stack was removed. Restore the target before leaving the old owner authoritative.
            try {entity.load(before);}catch(RuntimeException rollback){failure.addSuppressed(rollback);}
            entries.put(local,storage);
            try {manager.createHandlers();}catch(RuntimeException rollback){failure.addSuppressed(rollback);}
            throw failure;
        }
    }
}

