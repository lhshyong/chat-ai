package com.picosoft.assistant.autoconfigure.settings.service;

import com.picosoft.assistant.autoconfigure.config.AssistantProperties;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.repository.AssistantSettingsStore;

/**
 * The settings the assistant runs with: what the user saved, over the defaults from
 * {@link AssistantProperties}. Saving writes the user's part only.
 * <p>
 * Not an {@link AssistantSettingsStore} bean itself, so the user store stays the only bean
 * of that type for host applications to inject or replace.
 */
public class EffectiveSettingsStore {

    private final AssistantSettingsStore userStore;
    private final AssistantSettings defaults;

    public EffectiveSettingsStore(AssistantSettingsStore userStore, AssistantProperties properties) {
        this.userStore = userStore;
        this.defaults = new AssistantSettings(properties.getProvider(), properties.getModel(), properties.getBaseUrl(),
                properties.getApiKey(), properties.getSystemPrompt(), properties.getReasoningEffort(),
                properties.getApi());
    }

    public AssistantSettings load() {
        AssistantSettings user = userStore.load();
        return defaults.merge(user).withApiKeyUpdate(user.apiKey());
    }

    /** Saves the user's settings, not the defaults. */
    public void save(AssistantSettings settings) {
        userStore.save(settings);
    }

    /** A store view for the chat service: reads the effective settings. */
    public AssistantSettingsStore asStore() {
        return new AssistantSettingsStore() {
            @Override
            public AssistantSettings load() {
                return EffectiveSettingsStore.this.load();
            }

            @Override
            public void save(AssistantSettings settings) {
                EffectiveSettingsStore.this.save(settings);
            }
        };
    }

    public AssistantSettingsStore userStore() {
        return userStore;
    }

    public AssistantSettings defaults() {
        return defaults;
    }
}
