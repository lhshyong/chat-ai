package com.picosoft.assistant.autoconfigure.settings.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.picosoft.assistant.autoconfigure.config.AssistantProperties;
import com.picosoft.assistant.autoconfigure.settings.dto.SettingsUpdate;
import com.picosoft.assistant.autoconfigure.settings.dto.SettingsView;
import com.picosoft.assistant.autoconfigure.settings.service.EffectiveSettingsStore;
import com.picosoft.assistant.core.chat.config.AssistantOptions;
import com.picosoft.assistant.core.chat.service.AssistantChatService;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;

/**
 * Model settings endpoints. The API key is returned masked; updates are refused unless
 * {@code picosoft.assistant.settings.editable} is true.
 */
@RestController
@RequestMapping("${picosoft.assistant.base-path:/assistant}")
public class SettingsController {

    private final AssistantChatService chatService;
    private final EffectiveSettingsStore settingsStore;
    private final AssistantProperties properties;

    public SettingsController(AssistantChatService chatService, EffectiveSettingsStore settingsStore,
            AssistantProperties properties) {
        this.chatService = chatService;
        this.settingsStore = settingsStore;
        this.properties = properties;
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
                : AssistantOptions.DEFAULT_SYSTEM_PROMPT;
        return new SettingsView(effective.provider(), effective.model(), effective.baseUrl(),
                effective.maskedApiKey(), effective.hasApiKey(), settingsStore.userStore().load().systemPrompt(),
                defaultPrompt, effective.reasoningEffort(), effective.api(), properties.getSettings().isEditable());
    }

    private static String clearIfEmpty(String requested, String merged) {
        return requested != null && requested.isBlank() ? null : merged;
    }
}
