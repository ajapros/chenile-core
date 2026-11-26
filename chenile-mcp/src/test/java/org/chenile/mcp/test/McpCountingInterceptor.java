package org.chenile.mcp.test;

import org.chenile.core.context.ChenileExchange;
import org.chenile.core.context.HeaderUtils;
import org.chenile.core.interceptors.BaseChenileInterceptor;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Counts the exchanges that reach the service interceptors and remembers the entry point of the last one.
 * Used to prove that MCP tool calls pass through the chenile-highway.
 */
public class McpCountingInterceptor extends BaseChenileInterceptor {
    final AtomicInteger count = new AtomicInteger();
    volatile Object lastEntryPoint;
    volatile Object lastTenant;

    @Override
    protected void doPreProcessing(ChenileExchange exchange) {
        count.incrementAndGet();
        lastEntryPoint = exchange.getHeader(HeaderUtils.ENTRY_POINT);
        lastTenant = exchange.getHeader("x-chenile-tenant-id");
    }
}
