package com.picosoft.assistant.core.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.repository.FileAssistantSettingsStore;
import com.picosoft.assistant.core.settings.security.ApiKeyCipher;

class SettingsTest {

    @TempDir
    Path dir;

    @Test
    void cipherRoundTripsAndUsesFreshIv() {
        ApiKeyCipher cipher = ApiKeyCipher.fromBase64(ApiKeyCipher.generateKey());

        String a = cipher.encrypt("sk-secret");
        String b = cipher.encrypt("sk-secret");

        assertThat(a).startsWith("v1:").isNotEqualTo(b).doesNotContain("sk-secret");
        assertThat(cipher.decrypt(a)).isEqualTo("sk-secret");
    }

    @Test
    void wrongKeyFailsToDecrypt() {
        String encrypted = ApiKeyCipher.fromBase64(ApiKeyCipher.generateKey()).encrypt("sk-secret");

        assertThatThrownBy(() -> ApiKeyCipher.fromBase64(ApiKeyCipher.generateKey()).decrypt(encrypted))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void keyFileIsCreatedOnceAndOwnerOnly() throws Exception {
        Path keyFile = dir.resolve("keys/master.key");

        ApiKeyCipher first = ApiKeyCipher.fromKeyFile(keyFile);
        ApiKeyCipher second = ApiKeyCipher.fromKeyFile(keyFile);

        assertThat(second.decrypt(first.encrypt("x"))).isEqualTo("x");
        if (keyFile.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(keyFile))).isEqualTo("rw-------");
        }
    }

    @Test
    void fileStoreKeepsApiKeyEncryptedAtRest() throws Exception {
        Path file = dir.resolve("settings.properties");
        ApiKeyCipher cipher = ApiKeyCipher.fromKeyFile(dir.resolve("master.key"));
        var store = new FileAssistantSettingsStore(file, cipher);

        store.save(new AssistantSettings("openai", "gpt-test", null, "sk-very-secret", "Be brief.\nAlways.", "none",
                "chat-completions"));

        assertThat(Files.readString(file)).doesNotContain("sk-very-secret").contains("api-key=v1\\:");
        assertThat(new FileAssistantSettingsStore(file, cipher).load())
            .isEqualTo(new AssistantSettings("openai", "gpt-test", null, "sk-very-secret", "Be brief.\nAlways.", "none",
                    "chat-completions"));
    }

    @Test
    void emptyFileStoreLoadsEmptySettings() {
        var store = new FileAssistantSettingsStore(dir.resolve("none.properties"),
                ApiKeyCipher.fromBase64(ApiKeyCipher.generateKey()));

        assertThat(store.load()).isEqualTo(AssistantSettings.empty());
    }

    @Test
    void mergeKeepsMaskedKeyAndClearsOnEmpty() {
        var current = new AssistantSettings("openai", "a", null, "sk-1234567890", null);

        assertThat(current.withApiKeyUpdate(AssistantSettings.MASK).apiKey()).isEqualTo("sk-1234567890");
        assertThat(current.withApiKeyUpdate(null).apiKey()).isEqualTo("sk-1234567890");
        assertThat(current.withApiKeyUpdate("").apiKey()).isNull();
        assertThat(current.merge(new AssistantSettings(null, "b", null, null, null)).model()).isEqualTo("b");
        assertThat(current.maskedApiKey()).isEqualTo("********7890").doesNotContain("sk-123");
        assertThat(current.toString()).doesNotContain("sk-");
    }
}
