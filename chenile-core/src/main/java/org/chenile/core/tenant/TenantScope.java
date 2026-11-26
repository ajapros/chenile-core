package org.chenile.core.tenant;

import java.util.function.Supplier;
import org.chenile.core.context.ContextContainer;

/**
 * Runs work as one tenant, so that every database connection opened inside it goes to that
 * tenant's database.
 *
 * <p>Background threads (the outbox poller, Quartz, file watch, work-queue runners) have no
 * request to take the tenant from, and code they call may change the {@link ContextContainer}:
 * a nested Chenile call, for example. {@link #call} therefore does two things for the duration of
 * the work: it sets the tenant in the {@code ContextContainer}, and it <em>pins</em> the tenant on
 * the thread. A tenant-routing {@code DataSource} (multi-datasource-utils' {@code
 * TenantRoutingDataSource}) routes by the pinned tenant first, so a {@code REQUIRES_NEW}
 * transaction opened deep inside the work still reaches the right database. Both are restored
 * afterwards, also when the work fails.
 *
 * <p>Without multi-datasource-utils there is one database; pinning is then harmless and only the
 * {@code ContextContainer} tenant matters. A blank tenant runs the work unchanged.
 */
public class TenantScope {
  private final ThreadLocal<String> pinned = new ThreadLocal<>();

  /** The tenant pinned on this thread, or null. */
  public String pinnedTenant() {
    return pinned.get();
  }

  public void run(String tenant, Runnable work) {
    call(
        tenant,
        () -> {
          work.run();
          return null;
        });
  }

  public <T> T call(String tenant, Supplier<T> work) {
    if (tenant == null || tenant.isBlank()) return work.get();
    String previousPin = pinned.get();
    ContextContainer context = ContextContainer.getInstance();
    ContextContainer.ContextSnapshot previousContext = context.snapshot();
    try {
      pinned.set(tenant.trim());
      context.setTenant(tenant.trim());
      return work.get();
    } finally {
      context.restore(previousContext);
      if (previousPin == null) pinned.remove();
      else pinned.set(previousPin);
    }
  }
}
