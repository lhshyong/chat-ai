package com.picosoft.assistant.autoconfigure.settings.repository;

import java.util.HashMap;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.picosoft.assistant.core.settings.security.ApiKeyCipher;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.repository.AssistantSettingsStore;

/**
 * Stores settings in the host application's database, in table {@code ai_assistant_setting},
 * created on first use. The API key is encrypted; the master key stays outside the database.
 */
public class JdbcAssistantSettingsStore implements AssistantSettingsStore {

    static final String TABLE = "ai_assistant_setting";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ApiKeyCipher cipher;
    private volatile boolean initialized;

    public JdbcAssistantSettingsStore(JdbcTemplate jdbc, TransactionTemplate tx, ApiKeyCipher cipher) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.cipher = cipher;
    }

    @Override
    public AssistantSettings load() {
        init();
        Map<String, String> values = new HashMap<>();
        jdbc.query("SELECT setting_name, setting_value FROM " + TABLE,
                rs -> {
                    values.put(rs.getString(1), rs.getString(2));
                });
        return new AssistantSettings(values.get("provider"), values.get("model"), values.get("base-url"),
                cipher.decrypt(values.get("api-key")), values.get("system-prompt"), values.get("reasoning-effort"),
                values.get("api"));
    }

    @Override
    public void save(AssistantSettings settings) {
        init();
        Map<String, String> values = new HashMap<>();
        values.put("provider", settings.provider());
        values.put("model", settings.model());
        values.put("base-url", settings.baseUrl());
        values.put("api-key", cipher.encrypt(settings.apiKey()));
        values.put("system-prompt", settings.systemPrompt());
        values.put("reasoning-effort", settings.reasoningEffort());
        values.put("api", settings.api());
        tx.executeWithoutResult(status -> {
            jdbc.update("DELETE FROM " + TABLE);
            values.forEach((name, value) -> {
                if (value != null) {
                    jdbc.update("INSERT INTO " + TABLE + " (setting_name, setting_value) VALUES (?, ?)", name, value);
                }
            });
        });
    }

    private void init() {
        if (!initialized) {
            synchronized (this) {
                if (!initialized) {
                    jdbc.execute("CREATE TABLE IF NOT EXISTS " + TABLE
                            + " (setting_name VARCHAR(100) NOT NULL PRIMARY KEY, setting_value VARCHAR(8000))");
                    initialized = true;
                }
            }
        }
    }
}
