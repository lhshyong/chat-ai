package com.picosoft.assistant.core.settings.repository;

import java.util.Objects;

import com.picosoft.assistant.core.settings.dto.AssistantSettings;

/** Keeps settings in memory only. For tests and demos. */
public final class InMemoryAssistantSettingsStore implements AssistantSettingsStore {

    private volatile AssistantSettings settings;

    public InMemoryAssistantSettingsStore() {
        this(AssistantSettings.empty());
    }

    public InMemoryAssistantSettingsStore(AssistantSettings initial) {
        this.settings = Objects.requireNonNull(initial);
    }

    @Override
    public AssistantSettings load() {
        return settings;
    }

    @Override
    public void save(AssistantSettings settings) {
        this.settings = Objects.requireNonNull(settings);
    }
}
