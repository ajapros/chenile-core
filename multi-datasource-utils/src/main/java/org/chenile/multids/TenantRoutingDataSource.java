package org.chenile.multids;

import org.chenile.core.context.ContextContainer;
import org.chenile.core.tenant.TenantScope;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

/**
 * Routes each new connection to the tenant's database: the tenant pinned on the thread by {@link
 * TenantScope} first, then the {@link ContextContainer} tenant. The pin keeps background work on
 * one tenant's database even when code it calls changes or clears the {@code ContextContainer}.
 */
public class TenantRoutingDataSource extends AbstractRoutingDataSource {
  private final TenantScope tenantScope;
  private final ContextContainer contextContainer;

  public TenantRoutingDataSource(TenantScope tenantScope, ContextContainer contextContainer) {
    this.tenantScope = tenantScope;
    this.contextContainer = contextContainer;
  }

  @Override
  protected Object determineCurrentLookupKey() {
    String tenant = tenantScope.pinnedTenant();
    if (tenant == null) tenant = contextContainer.getTenant();
    if (tenant == null) return null;
    tenant = tenant.trim();
    return tenant.isEmpty() ? null : tenant;
  }
}
