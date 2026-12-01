package org.chenile.utils.region;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.context.ContextContainer;
import org.chenile.core.context.HeaderUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RegionToTrajectoryConverterTest {
	private final ContextContainer contextContainer = ContextContainer.getInstance();
	private final RegionToTrajectoryConverter converter = new RegionToTrajectoryConverter(contextContainer);

	@AfterEach
	void clearContext() {
		contextContainer.clear();
	}

	@Test
	void regionBecomesTheTrajectoryOnTheExchangeAndInTheContext() {
		ChenileExchange exchange = new ChenileExchange();
		exchange.setHeader(HeaderUtils.REGION_ID_KEY, "emea");

		converter.doPreProcessing(exchange);

		assertEquals("emea", HeaderUtils.getTrajectoryId(exchange.getHeaders()));
		assertEquals("emea", contextContainer.getTrajectory());
	}

	@Test
	void anExplicitTrajectoryIsKept() {
		ChenileExchange exchange = new ChenileExchange();
		exchange.setHeader(HeaderUtils.REGION_ID_KEY, "emea");
		exchange.setHeader(HeaderUtils.TRAJECTORY_ID, "pricing-v2");

		converter.doPreProcessing(exchange);

		assertEquals("pricing-v2", HeaderUtils.getTrajectoryId(exchange.getHeaders()));
	}

	@Test
	void withoutARegionNothingChanges() {
		ChenileExchange exchange = new ChenileExchange();

		converter.doPreProcessing(exchange);

		assertEquals(null, HeaderUtils.getTrajectoryId(exchange.getHeaders()));
	}
}
