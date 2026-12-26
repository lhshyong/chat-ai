package com.picosoft.assistant.core.settings.repository;

import com.picosoft.assistant.core.settings.dto.AssistantSettings;

/** Loads and saves the assistant settings. Implementations store the API key encrypted. */
public interface AssistantSettingsStore {

    AssistantSettings load();

    void save(AssistantSettings settings);
}
