package org.chenile.owiz.impl.parallelchain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import org.chenile.base.exception.ErrorNumException;
import org.chenile.owiz.OrchExecutor;
import org.chenile.owiz.config.impl.XmlOrchConfigurator;
import org.chenile.owiz.impl.OrchExecutorImpl;
import org.chenile.owiz.impl.ParallelChain;
import org.junit.Test;

/**
 * Cases the chain must survive: every command bypassed, and commands that outlive the timeout.
 */
public class TestParallelChainEdges {

	private final SleepCommand fast = new SleepCommand("fast");
	private final SleepCommand slow = new SleepCommand("slow");

	private OrchExecutor<ParallelChainContext> executor() throws Exception {
		ParallelChain<ParallelChainContext> chain = new ParallelChain<>();
		chain.setExecutorService(Executors.newFixedThreadPool(4));
		chain.setTimeoutInMillis(500);
		Map<String, Object> beans = Map.of("parallelChain", chain, "fast", fast, "slow", slow);
		XmlOrchConfigurator<ParallelChainContext> configurator = new XmlOrchConfigurator<>();
		configurator.setBeanFactoryAdapter(beans::get);
		configurator.setFilename("org/chenile/owiz/config/impl/parallelchain/owiz-edge-test.xml");
		OrchExecutorImpl<ParallelChainContext> executor = new OrchExecutorImpl<>();
		executor.setOrchConfigurator(configurator);
		return executor;
	}

	@Test public void whenEveryCommandIsBypassedNothingFails() throws Exception {
		fast.bypassed = true;
		slow.bypassed = true;
		ParallelChainContext context = new ParallelChainContext();
		executor().execute(context);
		assertTrue(context.list.isEmpty());
		assertTrue(context.getWarningMessages().isEmpty());
	}

	@Test public void aCommandThatTimesOutIsAWarningAndTheOthersKeepTheirResults() throws Exception {
		slow.sleepMillis = 5000;
		ParallelChainContext context = new ParallelChainContext();
		executor().execute(context);
		assertEquals(List.of("fast"), context.list);
		assertEquals(1, context.getWarningMessages().size());
		assertEquals("905", context.getWarningMessages().get(0).getSubErrorCode());
	}

	@Test public void whenEveryCommandTimesOutTheChainFails() throws Exception {
		fast.sleepMillis = 5000;
		slow.sleepMillis = 5000;
		ParallelChainContext context = new ParallelChainContext();
		try {
			executor().execute(context);
			fail("Expected the chain to fail when every command timed out");
		} catch (ErrorNumException e) {
			assertEquals("903", e.getSubErrorNum());
		}
		assertEquals(2, context.getWarningMessages().size());
	}
}
