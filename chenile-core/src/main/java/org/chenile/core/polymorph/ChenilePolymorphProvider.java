package org.chenile.core.polymorph;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.model.ChenileServiceDefinition;
import org.chenile.core.model.OperationDefinition;

import java.util.List;

/**
 * Lists the {@link ChenilePolymorphVariant}s of an operation. It is implemented either by an explicit provider
 * (named with {@link ChenilePolymorph}) or by a body type selector that knows the types it can produce, so that
 * the runtime typing and the published contract come from the same bean.
 * <p>Variants are computed once at startup by {@link org.chenile.core.init.ChenilePolymorphInitializer} and stored
 * on the {@link OperationDefinition}. By then the operation's contract name has been resolved, so
 * {@link #variantName(OperationDefinition, String)} can be used to build variant names.</p>
 */
public interface ChenilePolymorphProvider {

    List<ChenilePolymorphVariant> getVariants(ChenileServiceDefinition serviceDefinition,
                                              OperationDefinition operationDefinition);

    /**
     * The default variant name: <code>&lt;operation contract name&gt;_&lt;suffix&gt;</code>. The contract name
     * defaults to <code>&lt;serviceId&gt;_&lt;operationName&gt;</code>, giving
     * <code>&lt;serviceId&gt;_&lt;operationName&gt;_&lt;suffix&gt;</code>. Providers may return any other name.
     */
    default String variantName(OperationDefinition operationDefinition, String suffix) {
        return operationDefinition.getContractName() + "_" + suffix;
    }

    /**
     * Resolves the variant of one request when that depends on more than the variants' fixed parameter values and
     * body discriminators (for example tenant-specific definitions). Return null to let the chenile-highway match
     * the request against the variants computed at startup.
     */
    default ChenilePolymorphVariant resolveVariant(ChenileExchange exchange, OperationDefinition operationDefinition) {
        return null;
    }
}
