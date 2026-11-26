package org.chenile.core.tenant;

import java.util.List;

/**
 * The tenants a background job (the outbox poller, the scheduler, a work-queue runner) must visit,
 * one at a time, with {@link TenantScope}.
 *
 * <p>An empty list means a single-tenant deployment: the job runs once, in whatever context its
 * thread has. Called on every cycle, so an implementation may return a changing list. The default
 * ({@link ConfiguredTenantSupplier}) works with or without multi-datasource-utils; define your own
 * bean to replace it.
 */
@FunctionalInterface
public interface TenantSupplier {
  List<String> tenants();
}
