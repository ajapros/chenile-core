package org.chenile.utils.region;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.context.HeaderUtils;
import org.chenile.core.interceptors.BaseChenileInterceptor;

/**
 *
 * @author Raja Shankar Kolluru
 * <br/>This class accomplishes the following:<br/>
 * <ol>
 * <li>Make the region the trajectory when the request names a region (x-chenile-region-id) but no
 * trajectory (x-chenile-trajectory-id). The trajectory is set on the exchange, where the service
 * reference is chosen, and in the request context, where cconfig and workflow resolvers read it.</li>
 * <li>Default the locale for the region unless the request already has an accept-language header.</li>
 * </ol>
 * Register it as a pre-processor (chenile.pre.processors=regionToTrajectoryConverter) so that it runs
 * after the x- headers are copied into the context and before the service reference is chosen.
 */
public class RegionToTrajectoryConverter extends BaseChenileInterceptor {
	public static final String ACCEPT_LANG_HEADER = "accept-language";
	private final ContextContainer contextContainer;
	private Map<String,Locale> locales = new HashMap<>();

	public RegionToTrajectoryConverter(ContextContainer contextContainer) {
		this.contextContainer = contextContainer;
		// populate the locales from ccm2 or similar
		// locales.put("can", Locale.CANADA_FRENCH);
	}

	@Override
	protected void doPreProcessing(ChenileExchange exchange) {
		String regionCode = HeaderUtils.getRegion(exchange.getHeaders());
		String trajectoryId = HeaderUtils.getTrajectoryId(exchange.getHeaders());
		if (isPresent(regionCode) && !isPresent(trajectoryId)) {
			HeaderUtils.setTrajectoryId(exchange.getHeaders(), regionCode);
			contextContainer.setTrajectory(regionCode);
		}
		// default to the correct language unless there is already an accept-language
		// header in the request
		String acceptLang = (String)exchange.getHeader(ACCEPT_LANG_HEADER);
		if (acceptLang != null)
			return;
		if (locales.get(regionCode) != null) {
			// exchange.setHeader(ACCEPT_LANG_HEADER, acceptLang);
			// recompute the locale
			exchange.setLocale(locales.get(regionCode));
		}
	}

	private boolean isPresent(String value) {
		return value != null && !value.isBlank();
	}
}
