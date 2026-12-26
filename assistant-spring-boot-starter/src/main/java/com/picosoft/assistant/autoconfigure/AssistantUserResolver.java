package com.picosoft.assistant.autoconfigure;

import jakarta.servlet.http.HttpServletRequest;

import com.picosoft.assistant.core.tool.AssistantUser;

/**
 * Works out who sent a chat request. The assistant passes the result to every tool call the
 * reply makes, where a {@code @Tool} method reads it with {@link AssistantUser#from}.
 * <p>
 * The default takes the request's principal, or {@link AssistantUser#anonymous()} with no
 * login. Declare your own bean to add attributes, such as a tenant id:
 *
 * <pre>{@code
 * @Bean
 * AssistantUserResolver assistantUserResolver(TenantService tenants) {
 *     return request -> AssistantUser.of(request.getUserPrincipal())
 *         .withAttribute("tenantId", tenants.currentTenantId());
 * }
 * }</pre>
 *
 * Keep it consistent with the {@link SessionIdResolver}, which ties conversations to the
 * same user.
 */
@FunctionalInterface
public interface AssistantUserResolver {

    AssistantUser resolve(HttpServletRequest request);

    /** The default: the request's principal. */
    static AssistantUserResolver fromPrincipal() {
        return request -> AssistantUser.of(request.getUserPrincipal());
    }
}
