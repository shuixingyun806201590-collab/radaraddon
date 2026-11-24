package com.verr1.taov.experimental.decide.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD})
public @interface AIParam {
   String key() default "";

   String description() default "";

   double min() default Double.NaN;

   double max() default Double.NaN;
}
