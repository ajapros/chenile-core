package org.chenile.utils.tenant.commands;

import org.chenile.core.context.HeaderUtils;
import org.chenile.owiz.impl.Router;

/**
 * Routes an OWIZ flow by tenant. The routing string is the value of the
 * {@value HeaderUtils#TENANT_ID_KEY} header, the same header that
 * {@link org.chenile.core.context.ContextContainer#getTenant()} and the rest of Chenile read.
 * The older {@value #LEGACY_TENANT_HEADER} header is still accepted when the standard one is absent.
 * Without either, the routing string is empty and the router takes its default route.
 */
public class TenantRouter extends Router<HeadersAwareContext>{

	/** Header read by versions before 2.1.38. Accepted only when {@value HeaderUtils#TENANT_ID_KEY} is absent. */
	public static final String LEGACY_TENANT_HEADER = "x-chenile-tenant";

	@Override
	protected String computeRoutingString(HeadersAwareContext context) throws Exception {
		Object tenant = context.getHeaders().get(HeaderUtils.TENANT_ID_KEY);
		if (tenant == null) tenant = context.getHeaders().get(LEGACY_TENANT_HEADER);
		return (tenant == null)? "": tenant.toString();
	}

}
