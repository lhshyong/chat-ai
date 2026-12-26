package com.picosoft.assistant.core.tool;

import java.util.Map;
import java.util.Objects;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

/**
 * Wraps each of the assistant's tools so that:
 * <ul>
 * <li>a local tool runs inside the {@link ToolCallScope} for the user who asked, and gets
 * the whole tool context;</li>
 * <li>a remote tool, an MCP tool, never gets the {@link AssistantUser} object, because
 * Spring AI sends an MCP tool's context to the MCP server. It gets only the user's name,
 * and only when {@code forwardUserToRemoteTools} is on.</li>
 * </ul>
 */
public final class UserAwareToolCallback implements ToolCallback {

    /** The context key a remote tool gets the user's name under, when forwarding is on. */
    public static final String REMOTE_USER_NAME_KEY = "picosoft.assistant.user-name";

    private static final String MCP_PACKAGE = "org.springframework.ai.mcp.";

    private final ToolCallback delegate;
    private final ToolCallScope scope;
    private final boolean remote;
    private final boolean forwardUserToRemote;

    private UserAwareToolCallback(ToolCallback delegate, ToolCallScope scope, boolean forwardUserToRemote) {
        this.delegate = Objects.requireNonNull(delegate);
        this.scope = scope == null ? ToolCallScope.NONE : scope;
        this.remote = isRemote(delegate);
        this.forwardUserToRemote = forwardUserToRemote;
    }

    public static ToolCallback wrap(ToolCallback tool, ToolCallScope scope, boolean forwardUserToRemote) {
        if (tool instanceof UserAwareToolCallback aware) {
            tool = aware.delegate;
        }
        return new UserAwareToolCallback(tool, scope, forwardUserToRemote);
    }

    /** Whether Spring AI would send this tool's context to another process. */
    static boolean isRemote(ToolCallback tool) {
        return tool.getClass().getName().startsWith(MCP_PACKAGE);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return call(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        var user = AssistantUser.find(toolContext);
        if (remote) {
            if (forwardUserToRemote && user.isPresent()) {
                return delegate.call(toolInput, new ToolContext(Map.of(REMOTE_USER_NAME_KEY, user.get().name())));
            }
            return delegate.call(toolInput);
        }
        if (user.isEmpty()) {
            return delegate.call(toolInput, toolContext);
        }
        try (ToolCallScope.Closer ignored = scope.enter(user.get())) {
            return delegate.call(toolInput, toolContext);
        }
    }

    @Override
    public String toString() {
        return "UserAware[" + delegate + "]";
    }
}
