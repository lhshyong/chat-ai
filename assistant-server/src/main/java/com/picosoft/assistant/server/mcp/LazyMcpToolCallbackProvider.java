package com.picosoft.assistant.server.mcp;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.SyncMcpToolCallbackProvider;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import io.modelcontextprotocol.client.McpSyncClient;

/**
 * Tools of the host apps, reached over MCP. Each connection is opened on first use and
 * retried later if the host app is down, so the server starts without its host apps and
 * picks up their tools once they are reachable. The list is cached briefly.
 * <p>
 * Replaces Spring AI's own MCP tool callback bean
 * ({@code spring.ai.mcp.client.toolcallback.enabled=false}), which needs every host app up
 * at start.
 */
@Component
class LazyMcpToolCallbackProvider implements ToolCallbackProvider {

    private static final Logger log = LoggerFactory.getLogger(LazyMcpToolCallbackProvider.class);
    private static final Duration CACHE = Duration.ofSeconds(30);

    private final ApplicationContext context;
    private volatile ToolCallback[] cached = new ToolCallback[0];
    private volatile Instant cachedAt = Instant.EPOCH;

    LazyMcpToolCallbackProvider(ApplicationContext context) {
        this.context = context;
    }

    @Override
    public ToolCallback[] getToolCallbacks() {
        if (Instant.now().isBefore(cachedAt.plus(CACHE))) {
            return cached;
        }
        synchronized (this) {
            if (Instant.now().isBefore(cachedAt.plus(CACHE))) {
                return cached;
            }
            List<ToolCallback> tools = new ArrayList<>();
            for (McpSyncClient client : clients()) {
                try {
                    if (!client.isInitialized()) {
                        client.initialize();
                    }
                    tools.addAll(Arrays.asList(SyncMcpToolCallbackProvider.builder().mcpClients(client).build()
                        .getToolCallbacks()));
                } catch (RuntimeException ex) {
                    log.warn("MCP server {} is not reachable yet: {}", client.getClientInfo().name(), rootMessage(ex));
                    log.debug("MCP connection failure", ex);
                }
            }
            cached = tools.toArray(ToolCallback[]::new);
            cachedAt = Instant.now();
            return cached;
        }
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
        return message.length() > 200 ? message.substring(0, 200) + "…" : message;
    }

    @SuppressWarnings("unchecked")
    private List<McpSyncClient> clients() {
        if (!context.containsBean("mcpSyncClients")) {
            return List.of();
        }
        return (List<McpSyncClient>) context.getBean("mcpSyncClients", List.class);
    }
}
