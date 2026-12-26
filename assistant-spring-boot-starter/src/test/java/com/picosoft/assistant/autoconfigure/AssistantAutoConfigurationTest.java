package com.picosoft.assistant.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.model.session.autoconfigure.SessionServiceAutoConfiguration;
import org.springframework.ai.model.session.jdbc.autoconfigure.JdbcSessionRepositoryAutoConfiguration;
import org.springframework.ai.session.SessionRepository;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.jdbc.JdbcSessionRepository;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import com.picosoft.assistant.core.chat.AssistantChatService;
import com.picosoft.assistant.core.settings.AssistantSettings;
import com.picosoft.assistant.core.settings.AssistantSettingsStore;
import com.picosoft.assistant.core.settings.FileAssistantSettingsStore;

class AssistantAutoConfigurationTest {

    @TempDir
    Path home;

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
            .withInitializer(ctx -> new AssistantEnvironmentPostProcessor()
                .postProcessEnvironment(ctx.getEnvironment(), null))
            .withPropertyValues("picosoft.assistant.settings.file=" + home.resolve("s.properties"),
                    "picosoft.assistant.settings.master-key-file=" + home.resolve("m.key"));
    }

    @Test
    void withoutDatabaseUsesFileSettingsAndMemorySessions() {
        runner().withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class)).run(ctx -> {
            assertThat(ctx).hasSingleBean(AssistantChatService.class);
            assertThat(ctx).hasSingleBean(SessionService.class);
            assertThat(ctx).doesNotHaveBean(SessionRepository.class);
            assertThat(ctx.getBean(AssistantSettingsStore.class)).isInstanceOf(FileAssistantSettingsStore.class);
        });
    }

    @Test
    void withDatabaseUsesJdbcForSessionsAndSettings() {
        runner().withPropertyValues("spring.datasource.url=jdbc:h2:file:" + home.resolve("db"))
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    JdbcSessionRepositoryAutoConfiguration.class, SessionServiceAutoConfiguration.class,
                    AssistantAutoConfiguration.class))
            .run(ctx -> {
                assertThat(ctx).hasNotFailed();
                assertThat(ctx.getBean(SessionRepository.class)).isInstanceOf(JdbcSessionRepository.class);
                AssistantSettingsStore store = ctx.getBean(AssistantSettingsStore.class);
                assertThat(store).isInstanceOf(JdbcAssistantSettingsStore.class);

                store.save(new AssistantSettings("openai", "m", null, "sk-db-secret", null));

                assertThat(store.load().apiKey()).isEqualTo("sk-db-secret");
                JdbcTemplate jdbc = new JdbcTemplate(ctx.getBean(javax.sql.DataSource.class));
                String stored = jdbc.queryForObject(
                        "SELECT setting_value FROM ai_assistant_setting WHERE setting_name = 'api-key'", String.class);
                assertThat(stored).startsWith("v1:").doesNotContain("sk-db-secret");
                // Spring AI's session tables are created in the file database too
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM AI_SESSION", Integer.class)).isZero();
            });
    }

    @Test
    void canBeDisabled() {
        runner().withPropertyValues("picosoft.assistant.enabled=false")
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(ctx).doesNotHaveBean(AssistantChatService.class));
    }

    @Test
    void masterKeyPropertyWins() {
        String key = com.picosoft.assistant.core.settings.ApiKeyCipher.generateKey();
        runner().withPropertyValues("picosoft.assistant.settings.master-key=" + key)
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(home.resolve("m.key")).doesNotExist());
    }

    @Test
    void propagatesTheSecurityContextByDefault() {
        runner().withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(ctx).hasSingleBean(SecurityContextToolCallScope.class));
    }

    @Test
    void securityContextPropagationCanBeTurnedOff() {
        runner().withPropertyValues("picosoft.assistant.tools.propagate-security-context=false")
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> {
                assertThat(ctx).hasNotFailed();
                assertThat(ctx).doesNotHaveBean(SecurityContextToolCallScope.class);
            });
    }
}
