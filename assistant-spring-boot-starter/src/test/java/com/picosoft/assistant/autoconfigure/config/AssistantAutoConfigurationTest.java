package com.picosoft.assistant.autoconfigure.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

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
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.picosoft.assistant.autoconfigure.settings.repository.JdbcAssistantSettingsStore;
import com.picosoft.assistant.autoconfigure.settings.repository.JpaAssistantSettingsStore;
import com.picosoft.assistant.core.settings.dto.AssistantSettings;
import com.picosoft.assistant.core.settings.repository.AssistantSettingsStore;
import com.picosoft.assistant.core.settings.repository.FileAssistantSettingsStore;
import com.picosoft.assistant.core.settings.security.ApiKeyCipher;
import com.picosoft.assistant.core.chat.service.AssistantChatService;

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
    void jpaStoreKeepsSettingsInTheSameTableAsJdbc() {
        runner().withPropertyValues("spring.datasource.url=jdbc:h2:file:" + home.resolve("jpa-db"),
                "picosoft.assistant.settings.store=jpa")
            .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                    HibernateJpaAutoConfiguration.class, AssistantAutoConfiguration.class))
            .run(ctx -> {
                assertThat(ctx).hasNotFailed();
                AssistantSettingsStore store = ctx.getBean(AssistantSettingsStore.class);
                assertThat(store).isInstanceOf(JpaAssistantSettingsStore.class);

                store.save(new AssistantSettings("openai", "m1", null, "sk-jpa-secret", "prompt"));
                store.save(new AssistantSettings("openai", "m2", null, "sk-jpa-secret", null));

                AssistantSettings loaded = store.load();
                assertThat(loaded.model()).isEqualTo("m2");
                assertThat(loaded.apiKey()).isEqualTo("sk-jpa-secret");
                assertThat(loaded.systemPrompt()).isNull();
                DataSource dataSource = ctx.getBean(DataSource.class);
                JdbcTemplate jdbc = new JdbcTemplate(dataSource);
                String stored = jdbc.queryForObject(
                        "SELECT setting_value FROM ai_assistant_setting WHERE setting_name = 'api-key'", String.class);
                assertThat(stored).startsWith("v1:").doesNotContain("sk-jpa-secret");
                // the JDBC store reads what the JPA store wrote
                JdbcAssistantSettingsStore jdbcStore = new JdbcAssistantSettingsStore(jdbc,
                        new TransactionTemplate(new DataSourceTransactionManager(dataSource)),
                        ctx.getBean(ApiKeyCipher.class));
                assertThat(jdbcStore.load()).isEqualTo(loaded);
            });
    }

    @Test
    void jpaStoreWithoutJpaFailsAtStartup() {
        runner().withPropertyValues("picosoft.assistant.settings.store=jpa")
            .withClassLoader(new FilteredClassLoader(EntityManagerFactory.class))
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(ctx).getFailure().rootCause().hasMessageContaining("store=jpa"));
    }

    @Test
    void canBeDisabled() {
        runner().withPropertyValues("picosoft.assistant.enabled=false")
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(ctx).doesNotHaveBean(AssistantChatService.class));
    }

    @Test
    void masterKeyPropertyWins() {
        String key = com.picosoft.assistant.core.settings.security.ApiKeyCipher.generateKey();
        runner().withPropertyValues("picosoft.assistant.settings.master-key=" + key)
            .withConfiguration(AutoConfigurations.of(AssistantAutoConfiguration.class))
            .run(ctx -> assertThat(home.resolve("m.key")).doesNotExist());
    }
}
