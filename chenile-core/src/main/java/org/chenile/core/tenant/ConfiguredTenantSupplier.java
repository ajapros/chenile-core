package org.chenile.core.tenant;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.BeanFactory;

/**
 * The default {@link TenantSupplier}. The tenants are, in order:
 *
 * <ol>
 *   <li>{@code chenile.tenants}, a comma-separated list, when it is set;
 *   <li>the keys of the {@value #MULTI_TENANT_DATA_SOURCES} map, when multi-datasource-utils is in
 *       use (looked up by bean name on every call, so a refreshed map is picked up and the class is
 *       not needed on the class path);
 *   <li>otherwise none: a single-tenant deployment.
 * </ol>
 */
public class ConfiguredTenantSupplier implements TenantSupplier {
  /** Bean name of the tenant to DataSource map published by multi-datasource-utils. */
  public static final String MULTI_TENANT_DATA_SOURCES = "multiTenantTargetDataSources";

  private final List<String> configured;
  private final BeanFactory beans;

  public ConfiguredTenantSupplier(String configuredTenants, BeanFactory beans) {
    this.configured =
        clean(configuredTenants == null ? List.of() : Arrays.asList(configuredTenants.split(",")));
    this.beans = beans;
  }

  @Override
  public List<String> tenants() {
    if (!configured.isEmpty()) return configured;
    if (beans != null && beans.containsBean(MULTI_TENANT_DATA_SOURCES))
      return clean(beans.getBean(MULTI_TENANT_DATA_SOURCES, Map.class).keySet());
    return List.of();
  }

  private List<String> clean(Collection<?> tenants) {
    return tenants.stream()
        .filter(Objects::nonNull)
        .map(tenant -> tenant.toString().trim())
        .filter(tenant -> !tenant.isEmpty())
        .distinct()
        .toList();
  }
}
