package com.picosoft.assistant.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(classes = TestApplication.class, properties = "picosoft.assistant.settings.store=file")
@AutoConfigureMockMvc
class AssistantWebTest {

    @TempDir
    static Path home;

    @DynamicPropertySource
    static void dirs(DynamicPropertyRegistry registry) {
        registry.add("picosoft.assistant.settings.file", () -> home.resolve("settings.properties").toString());
        registry.add("picosoft.assistant.settings.master-key-file", () -> home.resolve("master.key").toString());
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    TestApplication.OrderTools tools;

    @Test
    void chatNeedsAnApiKeyThenStreams() throws Exception {
        mvc.perform(put("/assistant/settings").contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"\"}"))
            .andExpect(status().isOk());
        assertThat(chat("{\"conversationId\":\"c1\",\"message\":\"hi\"}")).contains("event:error")
            .contains("Add your OpenAI API key");

        saveKey();
        String body = chat("{\"conversationId\":\"c1\",\"message\":\"hi\"}");

        assertThat(body).contains("event:text").contains("Hello from the fake model").contains("event:done");
        mvc.perform(get("/assistant/history").param("conversationId", "c1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].role").value("user"))
            .andExpect(jsonPath("$[1].text").value("Hello from the fake model"));
    }

    @Test
    void settingsNeverReturnTheKey() throws Exception {
        saveKey();

        String json = mvc.perform(get("/assistant/settings"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.hasApiKey").value(true))
            .andExpect(jsonPath("$.apiKey").value("********7890"))
            .andReturn()
            .getResponse()
            .getContentAsString();
        assertThat(json).doesNotContain("sk-test-1234567890");

        // sending the mask back keeps the key
        mvc.perform(put("/assistant/settings").contentType(MediaType.APPLICATION_JSON)
            .content("{\"apiKey\":\"********7890\",\"model\":\"gpt-test\",\"reasoningEffort\":\"Low\"}"))
            .andExpect(jsonPath("$.hasApiKey").value(true))
            .andExpect(jsonPath("$.model").value("gpt-test"))
            .andExpect(jsonPath("$.reasoningEffort").value("low"))
            .andExpect(jsonPath("$.api").value("auto"));
        // an empty value goes back to the default
        mvc.perform(put("/assistant/settings").contentType(MediaType.APPLICATION_JSON)
            .content("{\"reasoningEffort\":\"\"}"))
            .andExpect(jsonPath("$.reasoningEffort").doesNotExist());
        assertThat(java.nio.file.Files.readString(home.resolve("settings.properties")))
            .doesNotContain("sk-test-1234567890");
    }

    @Test
    void riskyToolWaitsForApproval() throws Exception {
        saveKey();
        int before = tools.orders.get();

        String paused = chat("{\"conversationId\":\"c2\",\"message\":\"buy MES\"}");
        assertThat(paused).contains("event:confirmation").contains("placeOrder");
        assertThat(tools.orders.get()).isEqualTo(before);

        Matcher m = Pattern.compile("\"pendingId\":\"([^\"]+)\"").matcher(paused);
        assertThat(m.find()).isTrue();
        String resumed = sse("/assistant/confirm", "{\"conversationId\":\"c2\",\"pendingId\":\"" + m.group(1)
                + "\",\"decisions\":[{\"key\":\"call_1\",\"allow\":true}]}");

        assertThat(resumed).contains("event:tool").contains("ordered MES").contains("event:done");
        assertThat(tools.orders.get()).isEqualTo(before + 1);
    }

    @Test
    void toolSeesTheLoggedInUser() throws Exception {
        saveKey();
        Authentication alice = UsernamePasswordAuthenticationToken.authenticated("alice", null,
                AuthorityUtils.createAuthorityList("ROLE_USER"));

        String body = sse("/assistant/chat", "{\"conversationId\":\"c4\",\"message\":\"who am I\"}", alice);

        assertThat(body).contains("user=alice security=alice");
        // the tool's thread is cleaned up afterwards
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void toolSeesNoUserWithoutLogin() throws Exception {
        saveKey();

        String body = chat("{\"conversationId\":\"c5\",\"message\":\"who am I\"}");

        assertThat(body).contains("user=" + com.picosoft.assistant.core.tool.AssistantUser.ANONYMOUS_NAME
                + " security=none");
    }

    @Test
    void approvedToolSeesTheUserWhoApproved() throws Exception {
        saveKey();
        Authentication bob = UsernamePasswordAuthenticationToken.authenticated("bob", null,
                AuthorityUtils.createAuthorityList("ROLE_USER"));

        String paused = sse("/assistant/chat", "{\"conversationId\":\"c6\",\"message\":\"buy MES\"}", bob);
        Matcher m = Pattern.compile("\"pendingId\":\"([^\"]+)\"").matcher(paused);
        assertThat(m.find()).isTrue();
        String resumed = sse("/assistant/confirm", "{\"conversationId\":\"c6\",\"pendingId\":\"" + m.group(1)
                + "\",\"decisions\":[{\"key\":\"call_1\",\"allow\":true}]}", bob);

        assertThat(resumed).contains("ordered MES for bob (security: bob)");
    }

    @Test
    void conversationsAreScopedToTheUser() throws Exception {
        saveKey();
        chat("{\"conversationId\":\"c3\",\"message\":\"hi\"}");

        mvc.perform(get("/assistant/history").param("conversationId", "c3").principal(() -> "mallory"))
            .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void rejectsBadConversationId() throws Exception {
        mvc.perform(get("/assistant/history").param("conversationId", "../x")).andExpect(status().isBadRequest());
    }

    @Test
    void listsTools() throws Exception {
        mvc.perform(get("/assistant/tools"))
            .andExpect(jsonPath("$[?(@.name=='placeOrder')].requiresConfirmation").value(true))
            .andExpect(jsonPath("$[?(@.name=='balance')].requiresConfirmation").value(false));
    }

    private void saveKey() throws Exception {
        mvc.perform(put("/assistant/settings").contentType(MediaType.APPLICATION_JSON)
            .content("{\"apiKey\":\"sk-test-1234567890\"}")).andExpect(status().isOk());
    }

    private String chat(String json) throws Exception {
        return sse("/assistant/chat", json);
    }

    private String sse(String path, String json) throws Exception {
        return sse(path, json, null);
    }

    private String sse(String path, String json, Authentication user) throws Exception {
        var builder = post(path).contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.TEXT_EVENT_STREAM)
            .content(json);
        if (user != null) {
            builder.principal(user);
        }
        MvcResult started = mvc.perform(builder).andExpect(request().asyncStarted()).andReturn();
        return mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();
    }
}
