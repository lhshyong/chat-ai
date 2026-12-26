package com.picosoft.assistant.core.settings;

/** Loads and saves the assistant settings. Implementations store the API key encrypted. */
public interface AssistantSettingsStore {

    AssistantSettings load();

    void save(AssistantSettings settings);
}
