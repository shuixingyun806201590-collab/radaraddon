package com.verr1.taov.experimental_ai.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD})
public @interface AIParam {
   String key() default "";

   String description() default "";

   int importance() default 0;

   double min() default Double.NaN;

   double max() default Double.NaN;
}
