package com.picosoft.assistant.core.tool;

import java.security.Principal;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.ai.chat.model.ToolContext;

/**
 * The user who sent the chat message that led to a tool call. The assistant puts it in
 * every tool call's {@link ToolContext}, so a {@code @Tool} method can scope its data to
 * that user even though tools run on another thread:
 *
 * <pre>{@code
 * @Tool(description = "List my open orders")
 * List<Order> openOrders(ToolContext context) {
 *     AssistantUser user = AssistantUser.from(context);
 *     return orders.findOpenBy(user.name());
 * }
 * }</pre>
 *
 * @param name the user's name, {@link #ANONYMOUS_NAME} when nobody is logged in
 * @param principal the host application's principal (with Spring Security, the
 * {@code Authentication}), or {@code null} when nobody is logged in
 * @param attributes anything else the host application wants its tools to see, such as a
 * tenant id; never {@code null}
 */
public record AssistantUser(String name, Principal principal, Map<String, Object> attributes) {

    /** The tool context key that holds the {@link AssistantUser}. */
    public static final String TOOL_CONTEXT_KEY = "picosoft.assistant.user";

    /** The tool context key that holds the server's session id of the conversation. */
    public static final String SESSION_ID_KEY = "picosoft.assistant.session-id";

    /** The name used when nobody is logged in. */
    public static final String ANONYMOUS_NAME = "local";

    private static final AssistantUser ANONYMOUS = new AssistantUser(ANONYMOUS_NAME, null, Map.of());

    public AssistantUser {
        Objects.requireNonNull(name, "name");
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /** The user for a request with no login. */
    public static AssistantUser anonymous() {
        return ANONYMOUS;
    }

    /** The user for a logged-in principal, or {@link #anonymous()} for {@code null}. */
    public static AssistantUser of(Principal principal) {
        return principal == null ? ANONYMOUS : new AssistantUser(principal.getName(), principal, Map.of());
    }

    /** Whether a user is logged in. */
    public boolean authenticated() {
        return principal != null;
    }

    /** A copy with one more attribute. */
    public AssistantUser withAttribute(String key, Object value) {
        var copy = new java.util.LinkedHashMap<>(attributes);
        copy.put(key, value);
        return new AssistantUser(name, principal, copy);
    }

    /** The attribute under the key, if it is set and of the given type. */
    public <T> Optional<T> attribute(String key, Class<T> type) {
        Object value = attributes.get(key);
        return type.isInstance(value) ? Optional.of(type.cast(value)) : Optional.empty();
    }

    /**
     * The user in a tool call's context. A tool call that the assistant did not start, from
     * another client of the same tool bean for example, gets {@link #anonymous()}.
     */
    public static AssistantUser from(ToolContext context) {
        return find(context).orElse(ANONYMOUS);
    }

    /** The user in a tool call's context, if the assistant put one there. */
    public static Optional<AssistantUser> find(ToolContext context) {
        if (context == null || context.getContext() == null) {
            return Optional.empty();
        }
        return context.getContext().get(TOOL_CONTEXT_KEY) instanceof AssistantUser user ? Optional.of(user)
                : Optional.empty();
    }

    @Override
    public String toString() {
        // the principal can hold credentials, so leave it out of logs
        return "AssistantUser[name=" + name + ", authenticated=" + authenticated() + ", attributes="
                + attributes.keySet() + "]";
    }
}
