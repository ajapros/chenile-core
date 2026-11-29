package org.chenile.http.test.polymorph;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.interceptors.BaseChenileInterceptor;
import org.chenile.core.polymorph.ChenilePolymorphVariant;

import java.util.Map;

/** Adds the name of the request's resolved polymorph variant ("none" if unset) to a map response. */
public class VariantRecorder extends BaseChenileInterceptor {
    @Override
    @SuppressWarnings("unchecked")
    protected void doPostProcessing(ChenileExchange exchange) {
        if (!(exchange.getResponse() instanceof Map<?, ?> response)) return;
        ChenilePolymorphVariant variant = exchange.getPolymorphVariant();
        ((Map<String, Object>) response).put("variant", variant == null ? "none" : variant.name());
    }
}
