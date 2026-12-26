package com.picosoft.assistant.core.settings.repository;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Objects;
import java.util.Properties;

import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.security.ApiKeyCipher;

/**
 * Stores settings in a properties file, with the API key encrypted. The default location
 * is {@code ~/.picosoft-assistant/settings.properties}, which suits apps installed per
 * user, like Xerolite.
 */
public final class FileAssistantSettingsStore implements AssistantSettingsStore {

    private final Path file;
    private final ApiKeyCipher cipher;
    private final Object lock = new Object();

    public FileAssistantSettingsStore(Path file, ApiKeyCipher cipher) {
        this.file = Objects.requireNonNull(file);
        this.cipher = Objects.requireNonNull(cipher);
    }

    @Override
    public AssistantSettings load() {
        synchronized (lock) {
            if (Files.notExists(file)) {
                return AssistantSettings.empty();
            }
            Properties props = new Properties();
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                props.load(reader);
            } catch (IOException ex) {
                throw new UncheckedIOException("Cannot read " + file, ex);
            }
            return new AssistantSettings(
                    props.getProperty("provider"),
                    props.getProperty("model"),
                    props.getProperty("base-url"),
                    cipher.decrypt(props.getProperty("api-key")),
                    props.getProperty("system-prompt"),
                    props.getProperty("reasoning-effort"),
                    props.getProperty("api"));
        }
    }

    @Override
    public void save(AssistantSettings settings) {
        Properties props = new Properties();
        put(props, "provider", settings.provider());
        put(props, "model", settings.model());
        put(props, "base-url", settings.baseUrl());
        put(props, "api-key", cipher.encrypt(settings.apiKey()));
        put(props, "system-prompt", settings.systemPrompt());
        put(props, "reasoning-effort", settings.reasoningEffort());
        put(props, "api", settings.api());
        synchronized (lock) {
            try {
                Path dir = file.toAbsolutePath().getParent();
                Files.createDirectories(dir);
                Path tmp = Files.createTempFile(dir, "settings", ".tmp");
                try (Writer writer = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                    props.store(writer, "Picosoft Assistant settings. The API key is encrypted.");
                }
                try {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException ex) {
                    Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } catch (IOException ex) {
                throw new UncheckedIOException("Cannot write " + file, ex);
            }
        }
    }

    private static void put(Properties props, String key, String value) {
        if (value != null) {
            props.setProperty(key, value);
        }
    }
}
