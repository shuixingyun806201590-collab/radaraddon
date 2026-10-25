package com.verr1.taov.foundation.debug;

import org.slf4j.Logger;

public interface ILogger {
   void info(String var1);

   void info(String var1, Object... var2);

   void debug(String var1);

   void debug(String var1, Object... var2);

   void turn(boolean var1);

   static ILogger of(final Logger wrapped) {
      return new ILogger() {
         private boolean turnOn = false;

         @Override
         public void info(String msg) {
            if (this.turnOn) {
               wrapped.info(msg);
            }
         }

         @Override
         public void info(String format, Object... args) {
            if (this.turnOn) {
               wrapped.info(format, args);
            }
         }

         @Override
         public void debug(String msg) {
            if (this.turnOn) {
               wrapped.debug(msg);
            }
         }

         @Override
         public void debug(String format, Object... args) {
            if (this.turnOn) {
               wrapped.debug(format, args);
            }
         }

         @Override
         public void turn(boolean on) {
            this.turnOn = on;
         }
      };
   }
}
