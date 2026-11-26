package org.chenile.mcp.constants;

/**
 * Chenile MCP Constants
 */
public class Constants {
    /** Value of the x-chenile-entry-point header for exchanges that arrive as MCP tool calls. */
    public static final String MCP_ENTRY_POINT = "MCP";
    /** Key in the MCP transport context under which the caller's HTTP headers are kept. */
    public static final String MCP_TRANSPORT_HEADERS = "chenile-mcp-headers";
}
