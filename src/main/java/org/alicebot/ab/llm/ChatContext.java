package org.alicebot.ab.llm;

import org.alicebot.ab.utils.SprintUtils;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

public class ChatContext {
    private String systemPrompt;
    private final List<ChatMessage> messages = new LinkedList<>();
    private int maxHistory = 0;
    private String addParams;
    private String model;


    public ChatContext(ChatContext other) {
        if (other != null) {
            this.systemPrompt = other.systemPrompt;
            this.maxHistory = other.maxHistory;
            this.addParams = other.addParams;
            this.model = other.model;
            this.messages.addAll(other.messages);
        }
    }

    public ChatContext(int maxHistory) {
        this.maxHistory = maxHistory;
    }

    public ChatContext() {}

    public void setSystemPrompt(String systemPrompt) {
        this.systemPrompt = systemPrompt;
    }

    public String getSystemPrompt() {
        return systemPrompt;
    }

    public void setMaxHistory(int maxHistory) {
        this.maxHistory = maxHistory;
    }

    public String getAddParams() {
        return addParams;
    }

    public void setAddParams(String addParams) {
        this.addParams = addParams;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public void addUserMessage(String content) {
        addMessage(new ChatMessage(Role.USER, content, List.of()));
    }

    public void addUserMessage(String content, List<ChatAttachment> attachments) {
        addMessage(new ChatMessage(Role.USER, content, attachments));
    }

    public void addAssistantMessage(String content) {
        addMessage(new ChatMessage(Role.ASSISTANT, content, List.of()));
    }

    public void removeLastMessages(int count) {
        for (int i = 0; i < count && !messages.isEmpty(); i++) {
            messages.removeLast();
        }
    }

    /**
     * Drops raw binary payloads from stored messages after the current LLM turn
     * so base64 bytes do not accumulate in session memory or get re-sent.
     */
    public void stripBinaryAttachments() {
        for (int i = 0; i < messages.size(); i++) {
            ChatMessage msg = messages.get(i);
            if (msg.attachments() != null && !msg.attachments().isEmpty()) {
                boolean hasBinary = msg.attachments().stream().anyMatch(ChatAttachment::hasBinaryData);
                if (hasBinary) {
                    List<ChatAttachment> stripped = msg.attachments().stream()
                            .map(ChatAttachment::withoutBinaryData)
                            .toList();
                    messages.set(i, new ChatMessage(msg.role(), msg.content(), stripped));
                }
            }
        }
    }

    private void addMessage(ChatMessage message) {
        messages.add(message);
        if (maxHistory > 0 && messages.size() > maxHistory) {
            messages.removeFirst();
        }
    }

    public List<ChatMessage> getMessages() {
        return messages;
    }

    public enum Role {
        USER, ASSISTANT
    }

    public record ChatMessage(Role role, String content, List<ChatAttachment> attachments) {
        public ChatMessage(Role role, String content) {
            this(role, content, List.of());
        }

        public ChatMessage(Role role, String content, List<ChatAttachment> attachments) {
            this.role = role;
            this.content = content != null ? content.replaceAll("\\<.*?\\>", "") : "";
            this.attachments = attachments != null ? List.copyOf(attachments) : Collections.emptyList();
        }

        @NotNull
        @Override
        public String toString() {
            return "ChatMessage{" +
                    "role=" + role +
                    ", content='" + SprintUtils.shorten(content) + '\'' +
                    ", attachments=" + attachments.size() +
                    '}';
        }
    }

    @Override
    public String toString() {
        return "ChatContext{" +
                "systemPrompt='" + systemPrompt + '\'' +
                ", messages=" + messages +
                ", maxHistory=" + maxHistory +
                ", addParams='" + addParams + '\'' +
                ", model='" + model + '\'' +
                '}';
    }
}