package org.chenile.core.polymorph;

import org.chenile.core.annotation.ChenileAnnotation;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.ElementType.METHOD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Marks an operation as polymorphic and names the {@link ChenilePolymorphProvider} bean that lists its variants.
 * <p>Without this annotation, an operation is still polymorphic if its body type selector implements
 * {@link ChenilePolymorphProvider}. JSON service definitions use <code>"polymorph": "beanName"</code> on the
 * operation instead.</p>
 */
@Retention(RUNTIME)
@Target(METHOD)
@ChenileAnnotation
public @interface ChenilePolymorph {
    /** Name of the {@link ChenilePolymorphProvider} bean. */
    String value();
}
