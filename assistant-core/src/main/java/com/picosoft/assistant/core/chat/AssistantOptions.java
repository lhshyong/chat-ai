package com.picosoft.assistant.core.chat;

import java.util.List;

/**
 * Fixed options of the assistant, set by the host application (not the user).
 *
 * @param defaultSystemPrompt the system prompt when the user has not set one
 * @param compactAfterTurns   compact the session once it holds this many turns
 * @param keepTurns           how many recent turns compaction keeps
 * @param confirmTools        names of extra tools whose calls need the user's approval, for
 *                            tools that cannot carry the flag themselves, such as MCP tools
 * @param forwardUserToRemoteTools send the name of the user who asked to MCP tools, in the
 *                            MCP request's metadata. Off by default. Local tools always get the
 *                            whole {@link com.picosoft.assistant.core.tool.AssistantUser}.
 */
public record AssistantOptions(String defaultSystemPrompt, int compactAfterTurns, int keepTurns,
        List<String> confirmTools, boolean forwardUserToRemoteTools) {

    public static final String DEFAULT_SYSTEM_PROMPT = """
            You are a helpful assistant inside this application. Use the available tools to \
            answer questions about the user's data. Never guess numbers that a tool can give you. \
            Before an action that changes something, explain what you are about to do.""";

    public AssistantOptions {
        if (defaultSystemPrompt == null || defaultSystemPrompt.isBlank()) {
            defaultSystemPrompt = DEFAULT_SYSTEM_PROMPT;
        }
        if (compactAfterTurns <= 0) {
            compactAfterTurns = 40;
        }
        if (keepTurns <= 0 || keepTurns >= compactAfterTurns) {
            keepTurns = Math.max(1, compactAfterTurns / 2);
        }
        confirmTools = confirmTools == null ? List.of() : List.copyOf(confirmTools);
    }

    public AssistantOptions(String defaultSystemPrompt, int compactAfterTurns, int keepTurns,
            List<String> confirmTools) {
        this(defaultSystemPrompt, compactAfterTurns, keepTurns, confirmTools, false);
    }

    public static AssistantOptions defaults() {
        return new AssistantOptions(null, 0, 0, List.of(), false);
    }
}
