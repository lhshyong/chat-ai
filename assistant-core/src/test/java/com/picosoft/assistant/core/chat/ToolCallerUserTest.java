package com.picosoft.assistant.core.chat;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.Principal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.mcp.fake.FakeMcpToolCallback;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;

import com.picosoft.assistant.core.settings.AssistantSettings;
import com.picosoft.assistant.core.settings.InMemoryAssistantSettingsStore;
import com.picosoft.assistant.core.tool.AssistantUser;
import com.picosoft.assistant.core.tool.ToolCallScope;
import com.picosoft.assistant.core.tool.UserAwareToolCallback;

/** The user who asked reaches every tool call, on the tool's own thread. */
class ToolCallerUserTest {

    static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    static class UserTools {

        final List<String> seen = new CopyOnWriteArrayList<>();
        final List<String> seenInScope = new CopyOnWriteArrayList<>();
        final List<String> sessions = new CopyOnWriteArrayList<>();

        @Tool(description = "Who am I")
        String whoAmI(ToolContext context) {
            record(context);
            return "you are " + AssistantUser.from(context).name();
        }

        @Tool(description = "Place an order", requiresConfirmation = true)
        String placeOrder(String symbol, ToolContext context) {
            record(context);
            return "ordered " + symbol + " for " + AssistantUser.from(context).name();
        }

        private void record(ToolContext context) {
            seen.add(AssistantUser.from(context).name());
            seenInScope.add(String.valueOf(CURRENT.get()));
            sessions.add(String.valueOf(context.getContext().get(AssistantUser.SESSION_ID_KEY)));
        }
    }

    record NamedPrincipal(String name) implements Principal {

        @Override
        public String getName() {
            return name;
        }
    }

    private final UserTools tools = new UserTools();
    private final FakeMcpToolCallback remote = new FakeMcpToolCallback();
    private final List<String> scopeEvents = new CopyOnWriteArrayList<>();
    private ScriptedChatModel model;

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel(ToolCallerUserTest::script);
    }

    private AssistantChatService service(boolean forwardToRemote) {
        ToolCallScope scope = user -> {
            scopeEvents.add("enter " + user.name());
            CURRENT.set(user.name());
            return () -> {
                CURRENT.remove();
                scopeEvents.add("exit " + user.name());
            };
        };
        List<ToolCallback> all = new ArrayList<>(List.of(ToolCallbacks.from(tools)));
        all.add(remote);
        return new AssistantChatService(s -> model,
                new InMemoryAssistantSettingsStore(new AssistantSettings("openai", "m", null, "sk-test", null)),
                DefaultSessionService.builder().sessionRepository(InMemorySessionRepository.builder().build()).build(),
                () -> all, new InMemoryPendingConfirmationStore(Duration.ofMinutes(5)),
                new AssistantOptions(null, 0, 0, List.of(), forwardToRemote), scope);
    }

    static AssistantMessage script(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        Message last = messages.get(messages.size() - 1);
        if (last instanceof ToolResponseMessage results) {
            return ScriptedChatModel.text("Result: " + results.getResponses().get(0).responseData());
        }
        String text = last instanceof UserMessage user ? user.getText() : "";
        if (text.contains("who")) {
            return ScriptedChatModel.toolCall("call_1", "whoAmI", "{}");
        }
        if (text.contains("buy")) {
            return ScriptedChatModel.toolCall("call_2", "placeOrder", "{\"symbol\":\"MES\"}");
        }
        if (text.contains("remote")) {
            return ScriptedChatModel.toolCall("call_3", "remoteBalance", "{}");
        }
        return ScriptedChatModel.text("Hello");
    }

    @Test
    void toolSeesTheUserWhoAsked() {
        var alice = AssistantUser.of(new NamedPrincipal("alice"));

        List<AssistantEvent> events = service(false).chat("alice:c1", alice, "who am I").collectList().block();

        assertThat(text(events)).isEqualTo("Result: \"you are alice\"");
        assertThat(tools.seen).containsExactly("alice");
        assertThat(tools.sessions).containsExactly("alice:c1");
    }

    @Test
    void eachRequestGetsItsOwnUser() {
        AssistantChatService service = service(false);

        service.chat("alice:c1", AssistantUser.of(new NamedPrincipal("alice")), "who am I").blockLast();
        service.chat("bob:c1", AssistantUser.of(new NamedPrincipal("bob")), "who am I").blockLast();
        service.chat("local:c1", "who am I").blockLast();

        assertThat(tools.seen).containsExactly("alice", "bob", AssistantUser.ANONYMOUS_NAME);
    }

    @Test
    void scopeWrapsTheToolOnItsThread() {
        service(false).chat("alice:c1", AssistantUser.of(new NamedPrincipal("alice")), "who am I").blockLast();

        assertThat(tools.seenInScope).containsExactly("alice");
        assertThat(scopeEvents).containsExactly("enter alice", "exit alice");
        assertThat(CURRENT.get()).isNull();
    }

    @Test
    void approvedToolSeesTheUserWhoApproved() {
        AssistantChatService service = service(false);
        var alice = AssistantUser.of(new NamedPrincipal("alice"));
        var confirmation = (AssistantEvent.ConfirmationRequired) service.chat("alice:c1", alice, "buy one MES")
            .blockLast();
        assertThat(tools.seen).isEmpty();

        List<AssistantEvent> resumed = service
            .confirm("alice:c1", alice, confirmation.pendingId(), List.of(ToolDecision.allow("call_2")))
            .collectList()
            .block();

        assertThat(text(resumed)).isEqualTo("Result: \"ordered MES for alice\"");
        assertThat(tools.seen).containsExactly("alice");
        assertThat(tools.seenInScope).containsExactly("alice");
    }

    @Test
    void attributesReachTheTool() {
        var user = AssistantUser.of(new NamedPrincipal("alice")).withAttribute("tenant", 42L);
        var captured = new CopyOnWriteArrayList<AssistantUser>();
        ToolCallback tool = ToolCallbacks.from(new Object() {
            @Tool(description = "Tenant")
            String tenant(ToolContext context) {
                captured.add(AssistantUser.from(context));
                return "ok";
            }
        })[0];
        var service = new AssistantChatService(s -> new ScriptedChatModel(p -> {
            Message last = p.getInstructions().get(p.getInstructions().size() - 1);
            return last instanceof ToolResponseMessage ? ScriptedChatModel.text("done")
                    : ScriptedChatModel.toolCall("c", "tenant", "{}");
        }), new InMemoryAssistantSettingsStore(new AssistantSettings("openai", "m", null, "sk-test", null)),
                DefaultSessionService.builder().sessionRepository(InMemorySessionRepository.builder().build()).build(),
                () -> List.of(tool), new InMemoryPendingConfirmationStore(Duration.ofMinutes(5)),
                AssistantOptions.defaults());

        service.chat("alice:c1", user, "tenant?").blockLast();

        assertThat(captured).singleElement().satisfies(u -> {
            assertThat(u.name()).isEqualTo("alice");
            assertThat(u.attribute("tenant", Long.class)).contains(42L);
            assertThat(u.principal()).isEqualTo(new NamedPrincipal("alice"));
        });
    }

    @Test
    void remoteToolNeverGetsTheUserObject() {
        service(false).chat("alice:c1", AssistantUser.of(new NamedPrincipal("alice")), "remote balance")
            .blockLast();

        assertThat(remote.contexts).containsExactly(Map.of());
    }

    @Test
    void remoteToolGetsOnlyTheNameWhenForwardingIsOn() {
        service(true).chat("alice:c1", AssistantUser.of(new NamedPrincipal("alice")), "remote balance")
            .blockLast();

        assertThat(remote.contexts).containsExactly(Map.of(UserAwareToolCallback.REMOTE_USER_NAME_KEY, "alice"));
    }

    @Test
    void userToStringLeavesOutThePrincipal() {
        var user = AssistantUser.of(new NamedPrincipal("alice")).withAttribute("tenant", 42L);

        assertThat(user.toString()).doesNotContain("NamedPrincipal").contains("alice", "tenant");
    }

    private static String text(List<AssistantEvent> events) {
        StringBuilder sb = new StringBuilder();
        events.stream()
            .filter(e -> e instanceof AssistantEvent.Text)
            .forEach(e -> sb.append(((AssistantEvent.Text) e).text()));
        return sb.toString();
    }
}
