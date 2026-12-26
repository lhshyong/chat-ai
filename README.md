# Picosoft Assistant

A reusable chat assistant for Spring Boot apps, built on Spring AI. Add the starter to an
app (Xerolite or any other), mark some beans as tool providers, and users get a chat
widget that can answer from your data and, with their approval, act on it.

| | |
|---|---|
| Java | 25 |
| Spring Boot | 4.2.1 |
| Spring AI | 2.1.1 |
| UI | React 19 (npm package and a script-tag bundle) |
| First AI provider | OpenAI and OpenAI-compatible endpoints, bring-your-own key |

## Modules

| Module | What it is |
|---|---|
| `assistant-core` | Chat logic with no Spring Boot dependency: streaming events, session memory, the tool confirmation flow, encrypted settings. |
| `assistant-spring-boot-starter` | Auto-configuration, HTTP endpoints, JDBC or in-memory storage, and the widget bundle served at `/assistant-ui/`. |
| `assistant-widget` | React 19 chat widget. Built twice: an npm package (React as a peer) and a script-tag bundle copied into the starter. |
| `assistant-demo` | Embedded demo: a host app with simulated trading tools. Also publishes the tools over MCP. |
| `assistant-server` | Standalone demo: the assistant as its own process, taking tools from host apps over MCP. |

## Quick start

```bash
mvn install
java -jar assistant-demo/target/assistant-demo-0.1.0-SNAPSHOT.jar
```

Open http://localhost:8080, click **Ask AI**, open **Settings** and paste an OpenAI API key.
Then try "What's my balance?" or "Buy 10 MSFT" (it asks you to approve the order first).

Standalone, with the demo still running:

```bash
java -jar assistant-server/target/assistant-server-0.1.0-SNAPSHOT.jar
```

Open http://localhost:8090. The same tools arrive over MCP from the demo app.

## Embedding in an app

1. Add the starter:

   ```xml
   <dependency>
       <groupId>com.picosoft.assistant</groupId>
       <artifactId>assistant-spring-boot-starter</artifactId>
       <version>0.1.0-SNAPSHOT</version>
   </dependency>
   ```

2. Give the assistant tools. Any bean that implements `AssistantToolProvider` contributes its
   Spring AI `@Tool` methods. Mark anything that changes state with
   `requiresConfirmation = true`:

   ```java
   @Component
   class OrderTools implements AssistantToolProvider {

       @Tool(description = "List open orders")
       List<Order> openOrders() { ... }

       @Tool(description = "Cancel an order", requiresConfirmation = true)
       String cancelOrder(String orderId) { ... }
   }
   ```

   Any `ToolCallbackProvider` bean (for example Spring AI's MCP client tools) is picked up too.

   To scope a tool to the user who asked, add a `ToolContext` parameter and read the
   `AssistantUser` from it. See [Tools and the signed-in user](#tools-and-the-signed-in-user).

3. Add the widget to a page:

   ```html
   <script src="/assistant-ui/assistant-widget.js" data-base-url="/assistant" defer></script>
   ```

   That adds a floating **Ask AI** button. Use `data-mount="#chat"` to render the full chat
   inside an element instead, or `data-auto="false"` and call
   `PicosoftAssistant.mount(el, options)` / `PicosoftAssistant.launcher(options)` yourself.

   In a React app, use the npm package instead:

   ```tsx
   import { AssistantLauncher } from '@picosoft/assistant-widget';
   import '@picosoft/assistant-widget/style.css';

   <AssistantLauncher baseUrl="/assistant" headers={() => ({ 'X-XSRF-TOKEN': csrf() })} />
   ```

## How it works

**Streaming.** `POST /assistant/chat` returns server-sent events: `text` (a piece of the
reply), `confirmation` (the turn paused for approval), `tool` (a decision was applied),
`done` and `error`.

**Tool confirmation.** This uses Spring AI 2.1's built-in confirmation. When the model asks
for a tool marked `requiresConfirmation`, nothing in that reply runs. The paused reply stays
on the server, and the widget shows each call's name and arguments. The user approves or
declines (`POST /assistant/confirm`). A declined call tells the model "The user declined
this action", plus the user's note if they wrote one. A decision applies at most once, only
in its own conversation, and expires after `picosoft.assistant.confirmation-timeout`. A
call without a decision counts as declined.

**Memory.** Conversations use Spring AI 2.1's Session API (`ChatMemory` is deprecated in
2.1). With a single `DataSource`, sessions are stored in the host database in Spring AI's
`AI_SESSION`, `AI_SESSION_INDEX` and `AI_SESSION_EVENT` tables, which are created on start.
Without a DataSource they are kept in memory. Long conversations are compacted
(`compact-after-turns`, `keep-turns`).

**Users.** Conversations are scoped to the signed-in user (`<principal>:<conversationId>`),
or `local:` when there's no login, as in an app installed per user. Replace the
`SessionIdResolver` bean to change that.

**Settings and keys.** Each install brings its own API key. The key is stored encrypted
with AES-256-GCM, in table `ai_assistant_setting` when there is a DataSource, or otherwise
in `~/.picosoft-assistant/settings.properties`. The master key comes from
`picosoft.assistant.settings.master-key`, or from `~/.picosoft-assistant/master.key`,
created on first start and readable by its owner only. The key never goes back to the
browser: `GET /assistant/settings` returns it masked, and sending the mask back keeps it.

## Tools and the signed-in user

Tools run on a background thread, so `SecurityContextHolder` and other thread-bound state
from the request aren't there by default. The assistant passes the user along instead.

**From the tool context.** Every tool call's `ToolContext` holds the `AssistantUser` who sent
the message (or who approved the call), and the conversation's session id. The model never
sees the tool context.

```java
@Tool(description = "List my open orders")
List<Order> openOrders(ToolContext context) {
    AssistantUser user = AssistantUser.from(context);   // name(), principal(), attributes()
    return orders.findOpenBy(user.name());
}
```

With no login, `AssistantUser.from` gives the anonymous user, named `local`.

**From Spring Security.** When Spring Security is on the classpath, the user's
`Authentication` is also put in the `SecurityContextHolder` while the tool runs, and
cleared afterwards. So `SecurityContextHolder.getContext().getAuthentication()`, and
method security such as `@PreAuthorize` on the beans a tool calls, work as on the request
thread. Turn it off with `picosoft.assistant.tools.propagate-security-context=false`.

**Extra attributes.** Replace the `AssistantUserResolver` bean to add what tools need, such
as a tenant id. Keep it in step with the `SessionIdResolver`.

```java
@Bean
AssistantUserResolver assistantUserResolver(TenantService tenants) {
    return request -> AssistantUser.of(request.getUserPrincipal())
        .withAttribute("tenantId", tenants.currentTenantId());
}
```

**Other thread state.** Declare a `ToolCallScope` bean to set up anything else on the tool's
thread, such as an MDC entry. Scopes run in bean order and are undone after each call.

**MCP tools.** Spring AI sends an MCP tool's context to the MCP server as request metadata,
so MCP tools never get the `AssistantUser` or its principal. With
`picosoft.assistant.tools.forward-user-to-mcp=true` they get only the user's name, under
`picosoft.assistant.user-name`. The MCP server should treat it as a hint from a client it
trusts, not as proof of login.

## OpenAI APIs and reasoning effort

With `api=auto`, OpenAI itself is called through the Responses API, and a custom
`base-url` (Ollama, LM Studio, a proxy) gets Chat Completions, which is what most
compatible servers offer. This matters for tools. In Chat Completions, GPT-6 Luna and Sol
accept function tools only with `reasoning_effort=none`, and some newer models don't accept
them at all. The Responses API takes tools at any reasoning effort. The model's encrypted
reasoning is kept in the session, so it's sent back on the next turn.

## Endpoints

All endpoints are under `picosoft.assistant.base-path` (default `/assistant`).

| Method | Path | |
|---|---|---|
| POST | `/chat` | `{conversationId, message}` → SSE |
| POST | `/confirm` | `{conversationId, pendingId, decisions: [{key, allow, message?}]}` → SSE |
| GET / DELETE | `/history?conversationId=` | Conversation so far / delete it |
| GET | `/tools` | Tools and whether each needs approval |
| GET / PUT | `/settings` | Provider, model, base URL, API key (masked), system prompt |

The starter adds no security of its own. Protect `/assistant/**` like any other endpoint
that reads the user's data. With Spring Security CSRF on, pass the token through the
widget's `headers` option.

## Configuration

| Property | Default | |
|---|---|---|
| `picosoft.assistant.enabled` | `true` | |
| `picosoft.assistant.base-path` | `/assistant` | |
| `picosoft.assistant.provider` | `openai` | |
| `picosoft.assistant.model` | Spring AI's OpenAI default | The user's setting wins |
| `picosoft.assistant.base-url` | OpenAI | For OpenAI-compatible servers |
| `picosoft.assistant.reasoning-effort` | model default | `none`, `low`, `medium`, `high`, `xhigh` or `max`, as the model supports. The user's setting wins |
| `picosoft.assistant.api` | `auto` | `responses`, `chat-completions` or `auto`. The user's setting wins |
| `picosoft.assistant.api-key` | none | Fallback key, for example for a shared demo. The user's key wins |
| `picosoft.assistant.system-prompt` | built-in | The user's setting wins |
| `picosoft.assistant.confirm-tools` | none | Extra tools that need approval, such as MCP tools |
| `picosoft.assistant.compact-after-turns` | `40` | |
| `picosoft.assistant.keep-turns` | `20` | |
| `picosoft.assistant.confirmation-timeout` | `15m` | |
| `picosoft.assistant.settings.store` | `auto` | `auto`, `jdbc`, `file` or `memory` |
| `picosoft.assistant.settings.file` | `~/.picosoft-assistant/settings.properties` | |
| `picosoft.assistant.settings.master-key` | none | Base64 32-byte key |
| `picosoft.assistant.settings.master-key-file` | `~/.picosoft-assistant/master.key` | |
| `picosoft.assistant.settings.editable` | `true` | `false` keeps users from changing settings |
| `picosoft.assistant.tools.propagate-security-context` | `true` | Put the user's Spring Security authentication in the `SecurityContextHolder` while a tool runs |
| `picosoft.assistant.tools.forward-user-to-mcp` | `false` | Send the user's name to MCP tools |

To keep sessions in memory despite a DataSource, exclude
`org.springframework.ai.model.session.jdbc.autoconfigure.JdbcSessionRepositoryAutoConfiguration`.

## Standalone server and MCP

`assistant-server` is the same starter plus Spring AI's MCP client. Each host app publishes
its tools with `spring-ai-starter-mcp-server-webmvc` (see `assistant-demo`), and the server
connects to it:

```properties
spring.ai.mcp.client.streamable-http.connections.demo.url=http://localhost:8080
spring.ai.mcp.client.streamable-http.connections.demo.endpoint=/mcp
picosoft.assistant.confirm-tools=placeOrder
```

MCP tools can't carry `requiresConfirmation`, so name the risky ones in `confirm-tools`.
Connections open on first use and are retried, so the server starts while a host app is down.

## Building the widget

The script-tag bundle is committed under the starter's resources, so `mvn install` doesn't
need Node. After changing the widget:

```bash
cd assistant-widget
npm ci
npm test
npm run build   # npm package in dist/ and the bundle into the starter
```

## Tests

```bash
mvn test                        # core, starter (MockMvc and JDBC), demo, server
cd assistant-widget && npm test # SSE parser and the approve flow
```

The Java tests use a scripted chat model, so they need no API key.

## Not done yet

- Only OpenAI and OpenAI-compatible providers. `ChatModelFactory` is the extension point for others.
- Replies show as plain text. There's no Markdown rendering yet.
- Paused approvals are kept in memory. After a restart they're gone, and the next turn records "no result" for those calls.
- If a host app restarts, the standalone server may need a restart to reconnect its MCP session.
