package com.picosoft.assistant.autoconfigure;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;

import com.picosoft.assistant.core.tool.AssistantUser;
import com.picosoft.assistant.core.tool.ToolCallScope;

/**
 * Puts the asking user's Spring Security {@link Authentication} in the
 * {@link SecurityContextHolder} while a tool runs, then puts back what was there. So
 * {@code SecurityContextHolder.getContext().getAuthentication()} and method security such
 * as {@code @PreAuthorize} work inside {@code @Tool} methods, though tools run on a
 * background thread.
 * <p>
 * Used only when the user's principal is an {@code Authentication}, which it is when the
 * request went through Spring Security.
 */
public class SecurityContextToolCallScope implements ToolCallScope {

    private final SecurityContextHolderStrategy strategy;

    public SecurityContextToolCallScope() {
        this(SecurityContextHolder.getContextHolderStrategy());
    }

    public SecurityContextToolCallScope(SecurityContextHolderStrategy strategy) {
        this.strategy = strategy;
    }

    @Override
    public Closer enter(AssistantUser user) {
        if (!(user.principal() instanceof Authentication authentication)) {
            return () -> {
            };
        }
        SecurityContext previous = strategy.getContext();
        SecurityContext context = strategy.createEmptyContext();
        context.setAuthentication(authentication);
        strategy.setContext(context);
        return () -> {
            if (previous == null || previous.getAuthentication() == null) {
                strategy.clearContext();
            }
            else {
                strategy.setContext(previous);
            }
        };
    }
}
