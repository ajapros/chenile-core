package org.chenile.core.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.chenile.core.context.ContextContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

class TenantScopeTest {
  private final TenantScope scope = new TenantScope();
  private final ContextContainer context = ContextContainer.getInstance();

  @AfterEach
  void clearContext() {
    context.clear();
  }

  @Test
  void pinsAndSetsTheTenantOnlyForTheWork() {
    context.setTenant("caller");
    scope.run(
        "acme",
        () -> {
          assertEquals("acme", scope.pinnedTenant());
          assertEquals("acme", context.getTenant());
          context.clear(); // what a nested Chenile call used to do
          assertEquals("acme", scope.pinnedTenant(), "the pin survives a cleared context");
        });
    assertNull(scope.pinnedTenant());
    assertEquals("caller", context.getTenant());
  }

  @Test
  void restoresTheOuterPinWhenNestedAndAfterFailure() {
    scope.run(
        "outer",
        () -> {
          assertThrows(
              IllegalStateException.class,
              () ->
                  scope.run(
                      "inner",
                      () -> {
                        throw new IllegalStateException("boom");
                      }));
          assertEquals("outer", scope.pinnedTenant());
        });
    assertNull(scope.pinnedTenant());
  }

  @Test
  void aBlankTenantRunsTheWorkUnchanged() {
    context.setTenant("caller");
    assertEquals("done", scope.call(" ", () -> "done"));
    assertNull(scope.pinnedTenant());
    assertEquals("caller", context.getTenant());
  }

  @Test
  void theDefaultSupplierWorksWithAndWithoutMultiDatasourceUtils() {
    var beans = new DefaultListableBeanFactory();
    assertTrue(new ConfiguredTenantSupplier("", beans).tenants().isEmpty(), "single tenant");
    beans.registerSingleton(
        ConfiguredTenantSupplier.MULTI_TENANT_DATA_SOURCES, Map.of("t1", new Object()));
    assertEquals(List.of("t1"), new ConfiguredTenantSupplier(null, beans).tenants());
    assertEquals(
        List.of("a", "b"), new ConfiguredTenantSupplier(" a, b,,a ", beans).tenants(),
        "the property wins, cleaned");
  }
}
