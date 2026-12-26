package com.picosoft.assistant.autoconfigure.settings.repository;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.persistence.EntityManager;

import org.springframework.transaction.support.TransactionTemplate;

import com.picosoft.assistant.autoconfigure.settings.entity.AssistantSettingEntity;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.repository.AssistantSettingsStore;
import com.picosoft.assistant.core.settings.security.ApiKeyCipher;

/**
 * Stores settings through JPA, in table {@code ai_assistant_setting} (the same table and
 * columns as {@link JdbcAssistantSettingsStore}). The table is created on first use when it
 * doesn't exist, so it works whatever {@code spring.jpa.hibernate.ddl-auto} is. The API key
 * is encrypted; the master key stays outside the database.
 */
public class JpaAssistantSettingsStore implements AssistantSettingsStore {

    private final AssistantSettingJpaRepository repository;
    private final EntityManager entityManager;
    private final TransactionTemplate tx;
    private final ApiKeyCipher cipher;
    private volatile boolean initialized;

    public JpaAssistantSettingsStore(AssistantSettingJpaRepository repository, EntityManager entityManager,
            TransactionTemplate tx, ApiKeyCipher cipher) {
        this.repository = repository;
        this.entityManager = entityManager;
        this.tx = tx;
        this.cipher = cipher;
    }

    @Override
    public AssistantSettings load() {
        init();
        Map<String, String> values = new HashMap<>();
        tx.executeWithoutResult(status -> repository.findAll().forEach(e -> values.put(e.getName(), e.getValue())));
        return new AssistantSettings(values.get("provider"), values.get("model"), values.get("base-url"),
                cipher.decrypt(values.get("api-key")), values.get("system-prompt"), values.get("reasoning-effort"),
                values.get("api"));
    }

    @Override
    public void save(AssistantSettings settings) {
        init();
        Map<String, String> values = new LinkedHashMap<>();
        values.put("provider", settings.provider());
        values.put("model", settings.model());
        values.put("base-url", settings.baseUrl());
        values.put("api-key", cipher.encrypt(settings.apiKey()));
        values.put("system-prompt", settings.systemPrompt());
        values.put("reasoning-effort", settings.reasoningEffort());
        values.put("api", settings.api());
        tx.executeWithoutResult(status -> {
            repository.deleteAllInBatch();
            values.forEach((name, value) -> {
                if (value != null) {
                    repository.save(new AssistantSettingEntity(name, value));
                }
            });
        });
    }

    private void init() {
        if (!initialized) {
            synchronized (this) {
                if (!initialized) {
                    tx.executeWithoutResult(status -> entityManager
                        .createNativeQuery("CREATE TABLE IF NOT EXISTS ai_assistant_setting"
                                + " (setting_name VARCHAR(100) NOT NULL PRIMARY KEY, setting_value VARCHAR(8000))")
                        .executeUpdate());
                    initialized = true;
                }
            }
        }
    }
}
