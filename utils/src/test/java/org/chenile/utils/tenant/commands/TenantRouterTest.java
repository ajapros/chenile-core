package org.chenile.utils.tenant.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.chenile.core.context.HeaderUtils;
import org.junit.jupiter.api.Test;

class TenantRouterTest {
	private final TenantRouter router = new TenantRouter();

	@Test
	void routesOnTheStandardTenantHeader() throws Exception {
		assertEquals("acme", router.computeRoutingString(context(HeaderUtils.TENANT_ID_KEY, "acme")));
	}

	@Test
	void theStandardHeaderWinsOverTheLegacyOne() throws Exception {
		HeadersAwareContext context = context(HeaderUtils.TENANT_ID_KEY, "acme");
		context.getHeaders().put(TenantRouter.LEGACY_TENANT_HEADER, "globex");
		assertEquals("acme", router.computeRoutingString(context));
	}

	@Test
	void theLegacyHeaderIsStillAccepted() throws Exception {
		assertEquals("globex", router.computeRoutingString(context(TenantRouter.LEGACY_TENANT_HEADER, "globex")));
	}

	@Test
	void withoutATenantTheRoutingStringIsEmpty() throws Exception {
		assertEquals("", router.computeRoutingString(context(null, null)));
	}

	private HeadersAwareContext context(String header, String value) {
		Map<String, Object> headers = new HashMap<>();
		if (header != null) headers.put(header, value);
		return () -> headers;
	}
}
