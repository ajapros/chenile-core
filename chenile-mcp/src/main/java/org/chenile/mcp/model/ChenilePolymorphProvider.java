package org.chenile.mcp.model;

import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.OperationDefinition;

import java.util.List;

/**
 * Provides a list of {@link ChenilePolymorphVariant}s. See the javadoc for that class.
 */
public interface ChenilePolymorphProvider {
    List<ChenilePolymorphVariant> getVariants(ChenileServiceDefinition serviceDefinition,
                                              OperationDefinition operationDefinition);
}
