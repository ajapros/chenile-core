package org.chenile.mcp.transport;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpTransportContextExtractor;
import org.chenile.mcp.constants.Constants;
import org.springframework.web.servlet.function.ServerRequest;

import java.util.HashMap;
import java.util.Map;

/**
 * Captures the headers of the HTTP request that carried an MCP message, so that the tool call can pass them on
 * to the Chenile exchange. Only the {@code x-} headers (tenant, trajectory and other Chenile headers) and the
 * {@code Authorization} header are kept. They are stored in the MCP transport context under
 * {@link Constants#MCP_TRANSPORT_HEADERS}.
 */
public class ChenileMcpHeaderExtractor implements McpTransportContextExtractor<ServerRequest> {
    private static final String AUTHORIZATION = "authorization";

    @Override
    public McpTransportContext extract(ServerRequest request) {
        Map<String, String> headers = new HashMap<>();
        request.headers().asHttpHeaders().forEach((name, values) -> {
            if (keep(name) && values != null && !values.isEmpty()) {
                headers.put(name, values.get(0));
            }
        });
        return McpTransportContext.create(Map.of(Constants.MCP_TRANSPORT_HEADERS, headers));
    }

    private boolean keep(String headerName) {
        String name = headerName.toLowerCase();
        return name.startsWith("x-") || name.equals(AUTHORIZATION);
    }
}
