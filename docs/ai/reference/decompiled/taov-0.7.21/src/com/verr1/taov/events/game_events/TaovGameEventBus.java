package com.verr1.taov.events.game_events;

import com.mojang.logging.LogUtils;
import com.verr1.taov.workers.TimeCache;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;

public class TaovGameEventBus {
   public static final Logger LOGGER = LogUtils.getLogger();
   private static final long TIMEOUT = 1000L;
   private final Map<Class<? extends GameEvent>, List<TaovGameEventBus.ListenerEntry>> globalListeners = new ConcurrentHashMap<>();
   private final Map<Object, TaovGameEventBus.ListenerEntry> activeListeners = new ConcurrentHashMap<>();

   public void activateListener(Object token, Object listener) {
      if (token != null) {
         long currentTime = TimeCache.time();
         TaovGameEventBus.ListenerEntry entry = this.activeListeners.get(token);
         Class<?> newClass = listener.getClass();
         if (entry != null) {
            if (entry.originClass == newClass) {
               entry.target = listener;
               entry.lastActive = currentTime;
               return;
            }

            this.removeEntry(token, entry);
         }

         this.createAndRegisterEntry(token, listener, currentTime);
      }
   }

   private void createAndRegisterEntry(Object token, Object listener, long currentTime) {
      Class<?> clazz = listener.getClass();
      Map<Class<? extends GameEvent>, List<Method>> methodsMap = new HashMap<>();

      for (Method method : clazz.getMethods()) {
         if (method.isAnnotationPresent(EventListener.class)) {
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (parameterTypes.length == 1 && GameEvent.class.isAssignableFrom(parameterTypes[0])) {
               Class<? extends GameEvent> eventType = (Class<? extends GameEvent>)parameterTypes[0];
               methodsMap.computeIfAbsent(eventType, k -> new ArrayList<>()).add(method);
            }
         }
      }

      if (!methodsMap.isEmpty()) {
         TaovGameEventBus.ListenerEntry newEntry = new TaovGameEventBus.ListenerEntry(listener, clazz, currentTime, methodsMap);
         this.activeListeners.put(token, newEntry);

         for (Class<? extends GameEvent> eventType : methodsMap.keySet()) {
            this.globalListeners.computeIfAbsent(eventType, k -> new CopyOnWriteArrayList<>()).add(newEntry);
         }
      }
   }

   private void removeEntry(Object token, TaovGameEventBus.ListenerEntry entry) {
      this.activeListeners.remove(token);

      for (Class<? extends GameEvent> eventType : entry.eventMethods.keySet()) {
         List<TaovGameEventBus.ListenerEntry> list = this.globalListeners.get(eventType);
         if (list != null) {
            list.remove(entry);
         }
      }
   }

   public void fireEvent(GameEvent event) {
      List<TaovGameEventBus.ListenerEntry> entries = this.globalListeners.get(event.getClass());
      if (entries != null) {
         for (TaovGameEventBus.ListenerEntry entry : entries) {
            List<Method> methods = entry.eventMethods.get(event.getClass());
            if (methods != null) {
               Object target = entry.target;

               for (Method method : methods) {
                  try {
                     method.invoke(target, event);
                  } catch (Exception var10) {
                     LOGGER.error("Exception During Firing Event: {}", var10.getMessage());
                  }
               }
            }
         }
      }
   }

   public void tick() {
      long currentTime = TimeCache.time();
      Iterator<Entry<Object, TaovGameEventBus.ListenerEntry>> iterator = this.activeListeners.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<Object, TaovGameEventBus.ListenerEntry> mapEntry = iterator.next();
         TaovGameEventBus.ListenerEntry entry = mapEntry.getValue();
         if (currentTime - entry.lastActive > 1000L) {
            for (Class<? extends GameEvent> eventType : entry.eventMethods.keySet()) {
               List<TaovGameEventBus.ListenerEntry> list = this.globalListeners.get(eventType);
               if (list != null) {
                  list.remove(entry);
               }
            }

            iterator.remove();
         }
      }
   }

   private static class ListenerEntry {
      volatile Object target;
      final Class<?> originClass;
      volatile long lastActive;
      final Map<Class<? extends GameEvent>, List<Method>> eventMethods;

      ListenerEntry(Object target, Class<?> originClass, long lastActive, Map<Class<? extends GameEvent>, List<Method>> eventMethods) {
         this.target = target;
         this.originClass = originClass;
         this.lastActive = lastActive;
         this.eventMethods = eventMethods;
      }
   }
}
