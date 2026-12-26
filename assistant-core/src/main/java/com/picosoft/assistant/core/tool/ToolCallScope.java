package com.picosoft.assistant.core.tool;

/**
 * Sets up the thread a tool runs on for the user who asked, and undoes it afterwards.
 * Tools run on a background thread, so thread-bound state such as Spring Security's
 * {@code SecurityContextHolder} is not there by default. A scope can put it back:
 *
 * <pre>{@code
 * ToolCallScope scope = user -> {
 *     MDC.put("user", user.name());
 *     return () -> MDC.remove("user");
 * };
 * }</pre>
 */
@FunctionalInterface
public interface ToolCallScope {

    /** A scope that changes nothing. */
    ToolCallScope NONE = user -> () -> {
    };

    /**
     * Called on the tool's thread just before the tool runs.
     * @return what to undo once the tool returns or fails; it runs on the same thread
     */
    Closer enter(AssistantUser user);

    /** Undoes what {@link #enter} did. */
    @FunctionalInterface
    interface Closer extends AutoCloseable {

        @Override
        void close();
    }

    /** Runs this scope, then the other, and closes them in reverse order. */
    default ToolCallScope andThen(ToolCallScope other) {
        return user -> {
            Closer first = enter(user);
            Closer second;
            try {
                second = other.enter(user);
            }
            catch (RuntimeException ex) {
                first.close();
                throw ex;
            }
            return () -> {
                try {
                    second.close();
                }
                finally {
                    first.close();
                }
            };
        };
    }
}
