package org.chenile.core.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method of a non-HTTP {@code ChenileController} as a Chenile operation.
 * HTTP controllers continue to derive their operations from Spring mapping
 * annotations; on an HTTP controller method this annotation is read only for
 * {@link #contractName()} and {@link #description()}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@Documented
public @interface ChenileOperation {
	/** Logical operation name. Defaults to the Java method name. */
	String value() default "";

	/**
	 * The operation's canonical name in every published contract (MCP, OpenAPI, registry).
	 * Defaults to <code>&lt;serviceId&gt;_&lt;operationName&gt;</code>.
	 */
	String contractName() default "";

	/** A description of the operation for its published contracts. */
	String description() default "";
}
