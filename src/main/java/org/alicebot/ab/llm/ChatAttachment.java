package org.alicebot.ab.llm;

import java.util.Base64;
import java.util.Locale;

/**
 * Represents a file attachment passed to an LLM turn.
 */
public record ChatAttachment(
        String fileName,
        String mimeType,
        byte[] data,
        String extractedText
) {
    public boolean isImage() {
        return mimeType != null && mimeType.toLowerCase(Locale.ROOT).startsWith("image/");
    }

    public boolean isPdf() {
        return "application/pdf".equalsIgnoreCase(mimeType);
    }

    public boolean hasBinaryData() {
        return data != null && data.length > 0;
    }

    public String toBase64() {
        return hasBinaryData() ? Base64.getEncoder().encodeToString(data) : "";
    }

    public ChatAttachment withoutBinaryData() {
        return new ChatAttachment(fileName, mimeType, null, extractedText);
    }
}
