package com.picosoft.assistant.core.chat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallDecision;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.ai.session.compaction.TurnCountTrigger;
import org.springframework.ai.session.compaction.WindowCompactionStrategy;
import org.springframework.ai.tool.ToolCallback;

import com.picosoft.assistant.core.settings.AssistantSettings;
import com.picosoft.assistant.core.settings.AssistantSettingsStore;
import com.picosoft.assistant.core.tool.AssistantUser;
import com.picosoft.assistant.core.tool.ToolCallInfo;
import com.picosoft.assistant.core.tool.ToolCallScope;
import com.picosoft.assistant.core.tool.ToolInfo;
import com.picosoft.assistant.core.tool.UserAwareToolCallback;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * The assistant's chat logic, independent of the web layer.
 * <ul>
 * <li>Streams replies as {@link AssistantEvent}s.</li>
 * <li>Keeps each conversation in a Spring AI session (JDBC or in memory), with compaction.</li>
 * <li>Pauses on tool calls that need the user's approval and resumes with their decisions.
 * The paused reply stays on the server.</li>
 * <li>Rebuilds the chat model when the user's settings change (bring-your-own key).</li>
 * <li>Puts the {@link AssistantUser} who asked into every tool call's tool context, and runs
 * each tool inside the {@link ToolCallScope}.</li>
 * </ul>
 */
public final class AssistantChatService {

    static final String DEFAULT_DENY_MESSAGE = "The user declined this action.";
    static final String UNDECIDED_MESSAGE = "The user did not approve this action.";

    private static final Logger log = LoggerFactory.getLogger(AssistantChatService.class);
    private static final Pattern SESSION_ID = Pattern.compile("[A-Za-z0-9._:@\\-]{1,200}");

    private final ChatModelFactory modelFactory;
    private final AssistantSettingsStore settingsStore;
    private final SessionService sessionService;
    private final Supplier<List<ToolCallback>> toolSupplier;
    private final PendingConfirmationStore pendingStore;
    private final AssistantOptions options;
    private final ToolCallScope toolCallScope;

    private final Object lock = new Object();
    private volatile Runtime runtime;

    private record Runtime(AssistantSettings settings, ChatClient client, ToolCallingManager toolCallingManager,
            List<ToolCallback> tools) {
    }

    public AssistantChatService(ChatModelFactory modelFactory, AssistantSettingsStore settingsStore,
            SessionService sessionService, Supplier<List<ToolCallback>> toolSupplier,
            PendingConfirmationStore pendingStore, AssistantOptions options) {
        this(modelFactory, settingsStore, sessionService, toolSupplier, pendingStore, options, ToolCallScope.NONE);
    }

    public AssistantChatService(ChatModelFactory modelFactory, AssistantSettingsStore settingsStore,
            SessionService sessionService, Supplier<List<ToolCallback>> toolSupplier,
            PendingConfirmationStore pendingStore, AssistantOptions options, ToolCallScope toolCallScope) {
        this.toolCallScope = toolCallScope == null ? ToolCallScope.NONE : toolCallScope;
        this.modelFactory = Objects.requireNonNull(modelFactory);
        this.settingsStore = Objects.requireNonNull(settingsStore);
        this.sessionService = Objects.requireNonNull(sessionService);
        this.toolSupplier = Objects.requireNonNull(toolSupplier);
        this.pendingStore = Objects.requireNonNull(pendingStore);
        this.options = Objects.requireNonNull(options);
    }

    /** Sends the message with no logged-in user, and streams the reply. */
    public Flux<AssistantEvent> chat(String sessionId, String userMessage) {
        return chat(sessionId, AssistantUser.anonymous(), userMessage);
    }

    /**
     * Sends the user's message and streams the reply. The tools that the reply calls see
     * {@code user} in their tool context.
     */
    public Flux<AssistantEvent> chat(String sessionId, AssistantUser user, String userMessage) {
        return Flux.defer(() -> {
            requireSessionId(sessionId);
            Map<String, Object> toolContext = toolContext(sessionId, user);
            if (userMessage == null || userMessage.isBlank()) {
                return Flux.<AssistantEvent>just(new AssistantEvent.Error("The message is empty."));
            }
            Runtime rt = runtime();
            Flux<ChatResponse> replies = rt.client()
                .prompt()
                .user(userMessage)
                .toolContext(toolContext)
                .advisors(SessionAdvisors.session(sessionId))
                .stream()
                .chatResponse();
            return relay(rt, sessionId, replies);
        }).onErrorResume(this::toError);
    }

    /**
     * Resumes a paused turn with the user's decisions. A call without a decision is
     * denied. The pending turn is removed first, so the same decision cannot run twice.
     */
    public Flux<AssistantEvent> confirm(String sessionId, String pendingId, List<ToolDecision> decisions) {
        return confirm(sessionId, AssistantUser.anonymous(), pendingId, decisions);
    }

    /**
     * Resumes a paused turn with the decisions of {@code user}, who approved or denied the
     * calls. The approved tools, and any the reply calls after them, see {@code user} in
     * their tool context.
     */
    public Flux<AssistantEvent> confirm(String sessionId, AssistantUser user, String pendingId,
            List<ToolDecision> decisions) {
        return Flux.defer(() -> {
            requireSessionId(sessionId);
            Map<String, Object> toolContext = toolContext(sessionId, user);
            PendingConfirmation pending = pendingStore.take(pendingId)
                .filter(p -> p.sessionId().equals(sessionId))
                .orElse(null);
            if (pending == null) {
                return Flux.<AssistantEvent>just(new AssistantEvent.Error(
                        "This approval request has expired or was already answered."));
            }
            Runtime rt = runtime();
            AssistantMessage reply = toolCallMessage(pending.reply());
            List<String> keys = ToolCallDecisions.toolCallKeys(reply);
            Map<String, ToolDecision> byKey = new LinkedHashMap<>();
            if (decisions != null) {
                decisions.stream().filter(d -> d != null && d.key() != null).forEach(d -> byKey.put(d.key(), d));
            }
            List<ToolCallDecision> resolved = new ArrayList<>();
            List<AssistantEvent> decided = new ArrayList<>();
            for (int i = 0; i < keys.size(); i++) {
                String key = keys.get(i);
                ToolDecision d = byKey.get(key);
                boolean allow = d != null && d.allow();
                resolved.add(allow ? ToolCallDecision.allow(key)
                        : ToolCallDecision.deny(key, denyMessage(d)));
                decided.add(new AssistantEvent.ToolDecided(key, reply.getToolCalls().get(i).name(), allow));
            }
            ToolCallingChatOptions toolOptions = ToolCallingChatOptions.builder()
                .toolCallbacks(rt.tools())
                .toolContext(toolContext)
                .build();

            Mono<Message> toolResults = Mono.fromCallable(() -> {
                ToolExecutionResult result = rt.toolCallingManager()
                    .executeToolCalls(new Prompt(List.of(), toolOptions), pending.reply(),
                            new ToolCallDecisions(resolved));
                List<Message> history = result.conversationHistory();
                return history.get(history.size() - 1);
            }).subscribeOn(Schedulers.boundedElastic());

            return Flux.fromIterable(decided).concatWith(toolResults.flatMapMany(results -> relay(rt, sessionId,
                    rt.client().prompt().messages(results).toolContext(toolContext)
                        .advisors(SessionAdvisors.session(sessionId)).stream()
                        .chatResponse())));
        }).onErrorResume(this::toError);
    }

    /** The conversation so far: user and assistant text, oldest first. */
    public List<ChatMessageView> history(String sessionId) {
        requireSessionId(sessionId);
        if (sessionService.findById(sessionId) == null) {
            return List.of();
        }
        List<ChatMessageView> views = new ArrayList<>();
        for (Message message : sessionService.getActiveMessages(sessionId)) {
            String text = message.getText();
            if (text == null || text.isBlank()) {
                continue;
            }
            if (message.getMessageType() == MessageType.USER) {
                views.add(new ChatMessageView("user", text));
            } else if (message.getMessageType() == MessageType.ASSISTANT) {
                views.add(new ChatMessageView("assistant", text));
            }
        }
        return views;
    }

    /** Deletes the conversation. */
    public void clear(String sessionId) {
        requireSessionId(sessionId);
        if (sessionService.findById(sessionId) != null) {
            sessionService.delete(sessionId);
        }
    }

    /** The tools the assistant can use. */
    public List<ToolInfo> tools() {
        ToolCallConfirmationPolicy policy = confirmationPolicy();
        return dedupe(toolSupplier.get()).stream().map(tool -> {
            var definition = tool.getToolDefinition();
            boolean confirm = policy.requiresConfirmation(
                    new AssistantMessage.ToolCall("", "function", definition.name(), "{}"), tool.getToolMetadata());
            return new ToolInfo(definition.name(), definition.description(), confirm);
        }).toList();
    }

    /** Drops the cached chat model, so the next call picks up new settings or tools. */
    public void refresh() {
        synchronized (lock) {
            runtime = null;
        }
    }

    private static Map<String, Object> toolContext(String sessionId, AssistantUser user) {
        return Map.of(AssistantUser.TOOL_CONTEXT_KEY, user == null ? AssistantUser.anonymous() : user,
                AssistantUser.SESSION_ID_KEY, sessionId);
    }

    private Flux<AssistantEvent> relay(Runtime rt, String sessionId, Flux<ChatResponse> replies) {
        AtomicReference<ChatResponse> last = new AtomicReference<>();
        Flux<AssistantEvent> text = replies.doOnNext(last::set)
            .mapNotNull(AssistantChatService::textOf)
            .map(AssistantEvent.Text::new);
        return text.concatWith(Mono.fromSupplier(() -> finish(sessionId, last.get())));
    }

    private AssistantEvent finish(String sessionId, ChatResponse last) {
        if (last == null || !ToolCallDecisions.isAwaitingDecision(last)) {
            return new AssistantEvent.Done(sessionId);
        }
        AssistantMessage reply = toolCallMessage(last);
        List<String> keys = ToolCallDecisions.toolCallKeys(reply);
        List<ToolCallInfo> calls = new ArrayList<>();
        for (int i = 0; i < keys.size(); i++) {
            AssistantMessage.ToolCall call = reply.getToolCalls().get(i);
            calls.add(new ToolCallInfo(keys.get(i), call.name(), call.arguments()));
        }
        String pendingId = UUID.randomUUID().toString();
        pendingStore.put(new PendingConfirmation(pendingId, sessionId, last, Instant.now()));
        return new AssistantEvent.ConfirmationRequired(pendingId, calls);
    }

    private Runtime runtime() {
        AssistantSettings settings = settingsStore.load();
        // tools can come and go, MCP tools of a host app that starts later for example
        List<ToolCallback> tools = dedupe(toolSupplier.get()).stream()
            .map(tool -> UserAwareToolCallback.wrap(tool, toolCallScope, options.forwardUserToRemoteTools()))
            .toList();
        Runtime current = runtime;
        if (current != null && current.settings().equals(settings) && sameTools(current.tools(), tools)) {
            return current;
        }
        synchronized (lock) {
            current = runtime;
            if (current != null && current.settings().equals(settings) && sameTools(current.tools(), tools)) {
                return current;
            }
            ChatModel model = modelFactory.create(settings);
            ToolCallingManager manager = ToolCallingManager.builder()
                .toolCallConfirmationPolicy(confirmationPolicy())
                .build();
            String systemPrompt = settings.systemPrompt() != null ? settings.systemPrompt()
                    : options.defaultSystemPrompt();
            ChatClient client = ChatClient.builder(model)
                .defaultSystem(systemPrompt)
                .defaultToolCallbacks(tools)
                .defaultAdvisors(ToolCallingAdvisor.builder()
                    .toolCallingManager(manager)
                    .disableInternalConversationHistory()
                    .build())
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                    .compaction(new TurnCountTrigger(options.compactAfterTurns()),
                            WindowCompactionStrategy.builder().lastTurns(options.keepTurns()).build())
                    .asyncCompaction(true)
                    .build())
                .build();
            current = new Runtime(settings, client, manager, tools);
            runtime = current;
            log.info("Assistant ready: provider={}, model={}, {} tool(s)", settings.provider(), settings.model(),
                    tools.size());
            return current;
        }
    }

    private static boolean sameTools(List<ToolCallback> a, List<ToolCallback> b) {
        return a.stream().map(t -> t.getToolDefinition().name()).toList()
            .equals(b.stream().map(t -> t.getToolDefinition().name()).toList());
    }

    private ToolCallConfirmationPolicy confirmationPolicy() {
        ToolCallConfirmationPolicy policy = ToolCallConfirmationPolicy.fromToolMetadata();
        if (!options.confirmTools().isEmpty()) {
            policy = policy.or(ToolCallConfirmationPolicy.forTools(options.confirmTools().toArray(String[]::new)));
        }
        return policy;
    }

    private static List<ToolCallback> dedupe(List<ToolCallback> tools) {
        Map<String, ToolCallback> byName = new LinkedHashMap<>();
        for (ToolCallback tool : tools) {
            String name = tool.getToolDefinition().name();
            if (byName.putIfAbsent(name, tool) != null) {
                log.debug("Tool '{}' is defined more than once; using the first", name);
            }
        }
        return List.copyOf(byName.values());
    }

    private static AssistantMessage toolCallMessage(ChatResponse response) {
        return response.getResults()
            .stream()
            .map(Generation::getOutput)
            .filter(AssistantMessage::hasToolCalls)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("The paused reply has no tool calls"));
    }

    private static String textOf(ChatResponse response) {
        Generation generation = response.getResult();
        if (generation == null || generation.getOutput() == null) {
            return null;
        }
        String text = generation.getOutput().getText();
        return text == null || text.isEmpty() ? null : text;
    }

    private static String denyMessage(ToolDecision decision) {
        if (decision == null) {
            return UNDECIDED_MESSAGE;
        }
        String note = decision.message();
        return note == null || note.isBlank() ? DEFAULT_DENY_MESSAGE
                : DEFAULT_DENY_MESSAGE + " Their note: " + note.strip();
    }

    private static void requireSessionId(String sessionId) {
        if (sessionId == null || !SESSION_ID.matcher(sessionId).matches()) {
            throw new IllegalArgumentException("Invalid session id");
        }
    }

    private Flux<AssistantEvent> toError(Throwable error) {
        if (error instanceof AssistantNotConfiguredException || error instanceof IllegalArgumentException) {
            return Flux.just(new AssistantEvent.Error(error.getMessage()));
        }
        log.warn("Assistant call failed", error);
        String detail = rootMessage(error);
        if (detail.length() > 200) {
            detail = detail.substring(0, 200) + "…";
        }
        return Flux.just(new AssistantEvent.Error("The assistant could not answer: " + detail));
    }

    private static String rootMessage(Throwable error) {
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message == null ? root.getClass().getSimpleName() : message;
    }
}
