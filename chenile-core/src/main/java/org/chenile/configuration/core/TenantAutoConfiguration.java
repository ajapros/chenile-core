package org.chenile.configuration.core;

import org.chenile.core.tenant.ConfiguredTenantSupplier;
import org.chenile.core.tenant.TenantScope;
import org.chenile.core.tenant.TenantSupplier;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * The tenant beans every Chenile application has, whether or not it uses multi-datasource-utils.
 * Registered as an auto-configuration (META-INF/spring/...AutoConfiguration.imports), so an
 * application's own {@link TenantSupplier} or {@link TenantScope} bean replaces the default.
 */
@AutoConfiguration
public class TenantAutoConfiguration {
  @Bean
  @ConditionalOnMissingBean(TenantScope.class)
  public TenantScope tenantScope() {
    return new TenantScope();
  }

  @Bean
  @ConditionalOnMissingBean(TenantSupplier.class)
  public TenantSupplier tenantSupplier(
      @Value("${chenile.tenants:}") String configuredTenants, BeanFactory beans) {
    return new ConfiguredTenantSupplier(configuredTenants, beans);
  }
}
