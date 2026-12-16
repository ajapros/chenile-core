package org.chenile.owiz.impl.parallelchain;

import org.chenile.owiz.BypassableCommand;
import org.chenile.owiz.impl.CommandBase;

public class SleepCommand extends CommandBase<ParallelChainContext> implements BypassableCommand<ParallelChainContext> {

	public final String name;
	public long sleepMillis;
	public boolean bypassed;

	public SleepCommand(String name) {
		this.name = name;
	}

	@Override
	public boolean bypass(ParallelChainContext context) {
		return bypassed;
	}

	@Override
	protected void doExecute(ParallelChainContext context) throws Exception {
		if (sleepMillis > 0)
			Thread.sleep(sleepMillis);
		synchronized (context.list) {
			context.list.add(name);
		}
	}
}
