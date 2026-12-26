package org.springframework.ai.mcp.fake;

import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * Stands in for Spring AI's MCP tool callbacks, which live in this package and send their
 * tool context to the MCP server. Records the context each call got.
 */
public class FakeMcpToolCallback implements ToolCallback {

    public final CopyOnWriteArrayList<Map<String, Object>> contexts = new CopyOnWriteArrayList<>();

    @Override
    public ToolDefinition getToolDefinition() {
        return ToolDefinition.builder().name("remoteBalance").description("Remote balance").inputSchema("{}").build();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        contexts.add(toolContext == null ? Map.of() : Map.copyOf(toolContext.getContext()));
        return "remote=1";
    }
}
