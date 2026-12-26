package com.picosoft.assistant.autoconfigure.chat.security;

import java.security.Principal;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Scopes each conversation to the signed-in user: {@code <user>:<conversationId>}, or
 * {@code local:<conversationId>} without a signed-in user, as in an app installed per user.
 * A user can therefore never open another user's conversation by guessing its id.
 */
public class DefaultSessionIdResolver implements SessionIdResolver {

    private static final Pattern CONVERSATION_ID = Pattern.compile("[A-Za-z0-9\\-]{1,64}");
    private static final Pattern UNSAFE = Pattern.compile("[^A-Za-z0-9._@\\-]");

    @Override
    public String resolve(HttpServletRequest request, String conversationId) {
        if (conversationId == null || !CONVERSATION_ID.matcher(conversationId).matches()) {
            throw new IllegalArgumentException("Invalid conversation id");
        }
        Principal principal = request.getUserPrincipal();
        String owner = principal == null ? "local" : UNSAFE.matcher(principal.getName()).replaceAll("_");
        if (owner.length() > 100) {
            owner = owner.substring(0, 100);
        }
        return owner + ":" + conversationId;
    }
}
