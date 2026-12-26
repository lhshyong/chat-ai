package com.picosoft.assistant.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.picosoft.assistant.core.tool.AssistantUser;
import com.picosoft.assistant.core.tool.ToolCallScope;

class SecurityContextToolCallScopeTest {

    private final SecurityContextToolCallScope scope = new SecurityContextToolCallScope();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void setsTheAuthenticationAndClearsItAfterwards() {
        var alice = UsernamePasswordAuthenticationToken.authenticated("alice", null, java.util.List.of());

        try (ToolCallScope.Closer ignored = scope.enter(AssistantUser.of(alice))) {
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(alice);
        }

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void putsBackWhatWasThereBefore() {
        var other = UsernamePasswordAuthenticationToken.authenticated("other", null, java.util.List.of());
        var alice = UsernamePasswordAuthenticationToken.authenticated("alice", null, java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(other);

        try (ToolCallScope.Closer ignored = scope.enter(AssistantUser.of(alice))) {
            assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(alice);
        }

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(other);
    }

    @Test
    void leavesThreadAloneForAPlainPrincipal() {
        scope.enter(AssistantUser.of(() -> "alice")).close();

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
