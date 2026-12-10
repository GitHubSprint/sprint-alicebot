package org.alicebot.ab.llm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ContextOverflowTest {

    @Test
    public void detectsContextOverflowAcrossProviders() {
        assertTrue(LLMService.isContextOverflowError(413, ""));
        assertTrue(LLMService.isContextOverflowError(400, "{\"error\":{\"code\":\"context_length_exceeded\",\"message\":\"This model's maximum context length is 128000 tokens.\"}}"));
        assertTrue(LLMService.isContextOverflowError(400, "{\"error\":{\"message\":\"The input token count (1050000) exceeds the maximum number of tokens allowed (1048576).\"}}"));
        assertTrue(LLMService.isContextOverflowError(400, "{\"error\":{\"message\":\"prompt is too long: 210000 tokens > 200000 maximum\"}}"));
        assertFalse(LLMService.isContextOverflowError(500, "{\"error\":{\"message\":\"Internal server error\"}}"));
        assertFalse(LLMService.isContextOverflowError(400, null));
    }

    @Test
    public void removeLastMessagesRollsBackFailedTurnWithAttachments() {
        ChatContext context = new ChatContext();
        context.addUserMessage("Zapamiętaj znacznik ABC-123");
        context.addAssistantMessage("Zapamiętałem.");

        ChatAttachment pdf = new ChatAttachment("doc.pdf", "application/pdf", new byte[]{1, 2, 3}, null);
        context.addUserMessage("Policz pliki", List.of(pdf));
        assertEquals(3, context.getMessages().size());

        context.removeLastMessages(1);
        assertEquals(2, context.getMessages().size());
        assertEquals("Zapamiętałem.", context.getMessages().getLast().content());
        assertTrue(context.getMessages().stream().allMatch(m -> m.attachments().isEmpty()));
    }
}
