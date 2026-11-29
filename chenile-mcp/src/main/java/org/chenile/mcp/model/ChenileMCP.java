package org.chenile.mcp.model;

import org.chenile.core.annotation.ChenileAnnotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Exposes a Chenile controller (all its operations) or a single operation as MCP tools.
 * <p>This is a marker only. The tool name and description come from the operation's transport-neutral
 * contract: {@code @ChenileOperation(contractName, description)} on the method (or JSON
 * <code>"contractName"</code> / <code>"description"</code>), and for a polymorphic operation from each variant.
 * See {@link org.chenile.core.polymorph.ChenilePolymorphProvider}.</p>
 */
@Retention(RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
@ChenileAnnotation
public @interface ChenileMCP {
}
