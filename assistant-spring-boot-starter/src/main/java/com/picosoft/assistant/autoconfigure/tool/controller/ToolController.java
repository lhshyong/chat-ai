package com.picosoft.assistant.autoconfigure.tool.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.picosoft.assistant.core.chat.service.AssistantChatService;
import com.picosoft.assistant.core.tool.dto.ToolInfo;

/**
 * Lists the tools the assistant can call, and which of them need the user's approval.
 */
@RestController
@RequestMapping("${picosoft.assistant.base-path:/assistant}")
public class ToolController {

    private final AssistantChatService chatService;

    public ToolController(AssistantChatService chatService) {
        this.chatService = chatService;
    }

    @GetMapping("/tools")
    public List<ToolInfo> tools() {
        return chatService.tools();
    }
}
