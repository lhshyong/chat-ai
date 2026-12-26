package com.picosoft.assistant.core.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.session.DefaultSessionService;
import org.springframework.ai.session.InMemorySessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.annotation.Tool;

import com.picosoft.assistant.core.chat.config.AssistantOptions;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.chat.dto.AssistantEvent;
import com.picosoft.assistant.core.chat.dto.ChatMessageView;
import com.picosoft.assistant.core.confirmation.dto.ToolDecision;
import com.picosoft.assistant.core.chat.exception.AssistantNotConfiguredException;
import com.picosoft.assistant.core.settings.repository.InMemoryAssistantSettingsStore;
import com.picosoft.assistant.core.confirmation.repository.InMemoryPendingConfirmationStore;

class AssistantChatServiceTest {

    static class DemoTools {

        final AtomicInteger orders = new AtomicInteger();

        @Tool(description = "Get the account balance")
        String balance() {
            return "balance=1000";
        }

        @Tool(description = "Place an order", requiresConfirmation = true)
        String placeOrder(String symbol) {
            orders.incrementAndGet();
            return "ordered " + symbol;
        }
    }

    private final DemoTools tools = new DemoTools();
    private SessionService sessions;
    private InMemoryAssistantSettingsStore settings;
    private ScriptedChatModel model;
    private AssistantChatService service;

    @BeforeEach
    void setUp() {
        sessions = DefaultSessionService.builder()
            .sessionRepository(InMemorySessionRepository.builder().build())
            .build();
        settings = new InMemoryAssistantSettingsStore(new AssistantSettings("openai", "test-model", null, "sk-test", null));
        model = new ScriptedChatModel(AssistantChatServiceTest::script);
        service = new AssistantChatService(s -> {
            if (!s.hasApiKey()) {
                throw new AssistantNotConfiguredException("Set an API key first.");
            }
            return model;
        }, settings, sessions, () -> List.of(ToolCallbacks.from(tools)), new InMemoryPendingConfirmationStore(Duration.ofMinutes(5)),
                AssistantOptions.defaults());
    }

    /** The fake model: asks for tools by keyword, and answers tool results with their text. */
    static org.springframework.ai.chat.messages.AssistantMessage script(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        Message last = messages.get(messages.size() - 1);
        if (last instanceof ToolResponseMessage results) {
            return ScriptedChatModel.text("Result: " + results.getResponses().get(0).responseData());
        }
        String text = last instanceof UserMessage user ? user.getText() : "";
        if (text.contains("balance")) {
            return ScriptedChatModel.toolCall("call_1", "balance", "{}");
        }
        if (text.contains("buy")) {
            return ScriptedChatModel.toolCall("call_2", "placeOrder", "{\"symbol\":\"MES\"}");
        }
        return ScriptedChatModel.text("Hello there");
    }

    @Test
    void streamsTextAndKeepsHistory() {
        List<AssistantEvent> events = service.chat("s1", "hi").collectList().block();

        assertThat(events).containsExactly(new AssistantEvent.Text("Hello"), new AssistantEvent.Text(" there"),
                new AssistantEvent.Done("s1"));
        assertThat(service.history("s1")).containsExactly(new ChatMessageView("user", "hi"),
                new ChatMessageView("assistant", "Hello there"));
    }

    @Test
    void secondTurnSeesFirstTurn() {
        service.chat("s1", "hi").blockLast();
        service.chat("s1", "again").blockLast();

        Prompt second = model.prompts.get(model.prompts.size() - 1);
        assertThat(second.getInstructions()).extracting(Message::getText).contains("hi", "Hello there", "again");
    }

    @Test
    void readOnlyToolRunsWithoutConfirmation() {
        List<AssistantEvent> events = service.chat("s1", "what is my balance").collectList().block();

        assertThat(events).filteredOn(e -> e instanceof AssistantEvent.ConfirmationRequired).isEmpty();
        assertThat(text(events)).isEqualTo("Result: \"balance=1000\"");
        assertThat(events.get(events.size() - 1)).isEqualTo(new AssistantEvent.Done("s1"));
    }

    @Test
    void riskyToolPausesUntilApproved() {
        List<AssistantEvent> events = service.chat("s1", "buy one MES").collectList().block();

        assertThat(tools.orders).hasValue(0);
        assertThat(events).hasSize(1);
        var confirmation = (AssistantEvent.ConfirmationRequired) events.get(0);
        assertThat(confirmation.calls()).singleElement().satisfies(call -> {
            assertThat(call.name()).isEqualTo("placeOrder");
            assertThat(call.arguments()).contains("MES");
            assertThat(call.key()).isEqualTo("call_2");
        });

        List<AssistantEvent> resumed = service
            .confirm("s1", confirmation.pendingId(), List.of(ToolDecision.allow("call_2")))
            .collectList()
            .block();

        assertThat(tools.orders).hasValue(1);
        assertThat(resumed.get(0)).isEqualTo(new AssistantEvent.ToolDecided("call_2", "placeOrder", true));
        assertThat(text(resumed)).isEqualTo("Result: \"ordered MES\"");
        assertThat(resumed.get(resumed.size() - 1)).isEqualTo(new AssistantEvent.Done("s1"));

        // the next turn carries the whole exchange, so the provider gets a valid conversation
        service.chat("s1", "thanks").blockLast();
        Prompt next = model.prompts.get(model.prompts.size() - 1);
        assertThat(next.getInstructions()).anySatisfy(m -> assertThat(m).isInstanceOf(ToolResponseMessage.class));
        assertThat(service.history("s1")).extracting(ChatMessageView::text)
            .containsExactly("buy one MES", "Result: \"ordered MES\"", "thanks", "Hello there");
    }

    @Test
    void deniedToolDoesNotRunAndModelIsTold() {
        var confirmation = (AssistantEvent.ConfirmationRequired) service.chat("s1", "buy one MES").blockLast();

        List<AssistantEvent> resumed = service
            .confirm("s1", confirmation.pendingId(), List.of(ToolDecision.deny("call_2", "too risky")))
            .collectList()
            .block();

        assertThat(tools.orders).hasValue(0);
        assertThat(resumed.get(0)).isEqualTo(new AssistantEvent.ToolDecided("call_2", "placeOrder", false));
        assertThat(text(resumed)).contains("The user declined this action").contains("too risky");
    }

    @Test
    void missingDecisionCountsAsDenied() {
        var confirmation = (AssistantEvent.ConfirmationRequired) service.chat("s1", "buy one MES").blockLast();

        service.confirm("s1", confirmation.pendingId(), List.of()).blockLast();

        assertThat(tools.orders).hasValue(0);
    }

    @Test
    void approvalCannotBeReplayedOrUsedFromAnotherSession() {
        var confirmation = (AssistantEvent.ConfirmationRequired) service.chat("s1", "buy one MES").blockLast();

        AssistantEvent otherSession = service
            .confirm("s2", confirmation.pendingId(), List.of(ToolDecision.allow("call_2")))
            .blockLast();
        assertThat(otherSession).isInstanceOf(AssistantEvent.Error.class);

        // the attempt from another session consumed the request: it is gone for everyone
        AssistantEvent replay = service
            .confirm("s1", confirmation.pendingId(), List.of(ToolDecision.allow("call_2")))
            .blockLast();
        assertThat(replay).isInstanceOf(AssistantEvent.Error.class);
        assertThat(tools.orders).hasValue(0);
    }

    @Test
    void abandonedConfirmationDoesNotBreakTheNextTurn() {
        service.chat("s1", "buy one MES").blockLast();

        List<AssistantEvent> next = service.chat("s1", "hi").collectList().block();

        assertThat(text(next)).isEqualTo("Hello there");
        assertThat(tools.orders).hasValue(0);
    }

    @Test
    void reportsMissingApiKey() {
        settings.save(new AssistantSettings("openai", "m", null, null, null));

        AssistantEvent event = service.chat("s1", "hi").blockLast();

        assertThat(event).isEqualTo(new AssistantEvent.Error("Set an API key first."));
    }

    @Test
    void rejectsBadSessionId() {
        AssistantEvent event = service.chat("../etc", "hi").blockLast();

        assertThat(event).isInstanceOf(AssistantEvent.Error.class);
    }

    @Test
    void listsToolsWithConfirmationFlag() {
        assertThat(service.tools()).extracting(t -> t.name() + ":" + t.requiresConfirmation())
            .containsExactlyInAnyOrder("balance:false", "placeOrder:true");
    }

    @Test
    void extraConfirmToolsComeFromOptions() {
        var strict = new AssistantChatService(s -> model, settings, sessions, () -> List.of(ToolCallbacks.from(tools)),
                new InMemoryPendingConfirmationStore(Duration.ofMinutes(5)),
                new AssistantOptions(null, 0, 0, List.of("balance")));

        AssistantEvent event = strict.chat("s1", "what is my balance").blockLast();

        assertThat(event).isInstanceOf(AssistantEvent.ConfirmationRequired.class);
    }

    @Test
    void clearDeletesHistory() {
        service.chat("s1", "hi").blockLast();

        service.clear("s1");

        assertThat(service.history("s1")).isEmpty();
    }

    private static String text(List<AssistantEvent> events) {
        StringBuilder sb = new StringBuilder();
        events.stream()
            .filter(e -> e instanceof AssistantEvent.Text)
            .forEach(e -> sb.append(((AssistantEvent.Text) e).text()));
        return sb.toString();
    }
}
