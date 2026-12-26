package com.picosoft.assistant.autoconfigure;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.picosoft.assistant.core.chat.AssistantChatService;
import com.picosoft.assistant.core.chat.AssistantEvent;
import com.picosoft.assistant.core.chat.ChatMessageView;
import com.picosoft.assistant.core.chat.ToolDecision;
import com.picosoft.assistant.core.settings.AssistantSettings;
import com.picosoft.assistant.core.tool.ToolInfo;

import reactor.core.publisher.Flux;

/**
 * HTTP endpoints of the assistant. Chat replies stream as server-sent events; each event's
 * name is its {@link AssistantEvent#type()}.
 * <p>
 * Protect {@code ${picosoft.assistant.base-path}/**} with the host application's security,
 * like any other endpoint that reads the user's data.
 */
@RestController
@RequestMapping("${picosoft.assistant.base-path:/assistant}")
public class AssistantController {

    private final AssistantChatService chatService;
    private final EffectiveSettingsStore settingsStore;
    private final SessionIdResolver sessionIdResolver;
    private final AssistantUserResolver userResolver;
    private final AssistantProperties properties;

    public AssistantController(AssistantChatService chatService, EffectiveSettingsStore settingsStore,
            SessionIdResolver sessionIdResolver, AssistantUserResolver userResolver, AssistantProperties properties) {
        this.chatService = chatService;
        this.settingsStore = settingsStore;
        this.sessionIdResolver = sessionIdResolver;
        this.userResolver = userResolver;
        this.properties = properties;
    }

    public record ChatRequest(String conversationId, String message) {
    }

    public record ConfirmRequest(String conversationId, String pendingId, List<ToolDecision> decisions) {
    }

    public record SettingsView(String provider, String model, String baseUrl, String apiKey, boolean hasApiKey,
            String systemPrompt, String defaultSystemPrompt, String reasoningEffort, String api, boolean editable) {
    }

    public record SettingsUpdate(String provider, String model, String baseUrl, String apiKey, String systemPrompt,
            String reasoningEffort, String api) {
    }

    @PostMapping(path = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AssistantEvent>> chat(@RequestBody ChatRequest body, HttpServletRequest request) {
        String sessionId = sessionIdResolver.resolve(request, body.conversationId());
        // resolved here, on the request thread, because the tools run on another one
        return toSse(chatService.chat(sessionId, userResolver.resolve(request), body.message()));
    }

    @PostMapping(path = "/confirm", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<AssistantEvent>> confirm(@RequestBody ConfirmRequest body,
            HttpServletRequest request) {
        String sessionId = sessionIdResolver.resolve(request, body.conversationId());
        return toSse(chatService.confirm(sessionId, userResolver.resolve(request), body.pendingId(),
                body.decisions()));
    }

    @GetMapping("/history")
    public List<ChatMessageView> history(@RequestParam String conversationId, HttpServletRequest request) {
        return chatService.history(sessionIdResolver.resolve(request, conversationId));
    }

    @DeleteMapping("/history")
    public ResponseEntity<Void> clear(@RequestParam String conversationId, HttpServletRequest request) {
        chatService.clear(sessionIdResolver.resolve(request, conversationId));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/tools")
    public List<ToolInfo> tools() {
        return chatService.tools();
    }

    @GetMapping("/settings")
    public SettingsView settings() {
        return view();
    }

    @PutMapping("/settings")
    public ResponseEntity<SettingsView> updateSettings(@RequestBody SettingsUpdate update) {
        if (!properties.getSettings().isEditable()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(view());
        }
        AssistantSettings current = settingsStore.userStore().load();
        AssistantSettings updated = current
            .merge(new AssistantSettings(update.provider(), update.model(), update.baseUrl(), null,
                    update.systemPrompt(), update.reasoningEffort(), update.api()))
            .withApiKeyUpdate(update.apiKey());
        // an empty string clears a field, so the user can go back to the default
        updated = new AssistantSettings(clearIfEmpty(update.provider(), updated.provider()),
                clearIfEmpty(update.model(), updated.model()), clearIfEmpty(update.baseUrl(), updated.baseUrl()),
                updated.apiKey(), clearIfEmpty(update.systemPrompt(), updated.systemPrompt()),
                clearIfEmpty(update.reasoningEffort(), updated.reasoningEffort()),
                clearIfEmpty(update.api(), updated.api()));
        settingsStore.save(updated);
        chatService.refresh();
        return ResponseEntity.ok(view());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ex.getMessage());
    }

    private SettingsView view() {
        AssistantSettings effective = settingsStore.load();
        String defaultPrompt = settingsStore.defaults().systemPrompt() != null
                ? settingsStore.defaults().systemPrompt()
                : com.picosoft.assistant.core.chat.AssistantOptions.DEFAULT_SYSTEM_PROMPT;
        return new SettingsView(effective.provider(), effective.model(), effective.baseUrl(),
                effective.maskedApiKey(), effective.hasApiKey(), settingsStore.userStore().load().systemPrompt(),
                defaultPrompt, effective.reasoningEffort(), effective.api(), properties.getSettings().isEditable());
    }

    private static String clearIfEmpty(String requested, String merged) {
        return requested != null && requested.isBlank() ? null : merged;
    }

    private static Flux<ServerSentEvent<AssistantEvent>> toSse(Flux<AssistantEvent> events) {
        return events.map(e -> ServerSentEvent.<AssistantEvent>builder(e).event(e.type()).build());
    }
}
