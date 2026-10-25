package com.verr1.controlcraft.content.cctweaked.delegation;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.config.BlockPropertyConfig;
import dan200.computercraft.shared.computer.core.ServerContext;
import dan200.computercraft.shared.peripheral.monitor.MonitorWatcher;
import dan200.computercraft.shared.util.TickScheduler;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.server.MinecraftServer;

public class ComputerCraftDelegation {
   private static MinecraftServer server = null;
   private static Thread ComputerCraftDelegateThread = null;
   private static final Object lock = new Object();
   private static boolean isLocked = true;
   private static final ConcurrentLinkedQueue<Runnable> mainThreadTasks = new ConcurrentLinkedQueue<>();

   public static void issueMainThreadTask(Runnable r) {
      if (mainThreadTasks.size() < 512) {
         mainThreadTasks.add(r);
      }
   }

   private static void executeAllMainThreadTask() {
      while (!mainThreadTasks.isEmpty()) {
         mainThreadTasks.poll().run();
      }
   }

   public static void tick() {
      executeAllMainThreadTask();
   }

   private static void delegateRun() {
      if (BlockPropertyConfig._CC_OVERCLOCKING) {
         while (true) {
            synchronized (lock) {
               while (isLocked) {
                  try {
                     lock.wait();
                  } catch (InterruptedException var3) {
                     Thread.currentThread().interrupt();
                     return;
                  }
               }

               try {
                  ServerContext.get(server).tick();
                  TickScheduler.tick();
                  MonitorWatcher.onTick();
                  isLocked = true;
               } catch (IllegalStateException var4) {
                  ControlCraft.LOGGER.info("IllegalStateException caught: " + var4.getMessage());
               }
            }
         }
      }
   }

   public static synchronized void delegateThreadStart() {
      if (ComputerCraftDelegateThread == null || !ComputerCraftDelegateThread.isAlive()) {
         ComputerCraftDelegateThread = new Thread(ComputerCraftDelegation::delegateRun);
         ComputerCraftDelegateThread.start();
      }
   }

   public static synchronized void delegateThreadKill() {
      if (ComputerCraftDelegateThread != null && ComputerCraftDelegateThread.isAlive()) {
         ComputerCraftDelegateThread.interrupt();

         try {
            ComputerCraftDelegateThread.join();
         } catch (InterruptedException var1) {
            Thread.currentThread().interrupt();
         }

         ComputerCraftDelegateThread = null;
      }
   }

   public static void freeDelegateThread() {
      synchronized (lock) {
         isLocked = false;
         lock.notify();
      }
   }

   public static void lockDelegateThread() {
      synchronized (lock) {
         isLocked = true;
      }
   }

   public static void setServer(MinecraftServer server) {
      ComputerCraftDelegation.server = server;
   }
}
