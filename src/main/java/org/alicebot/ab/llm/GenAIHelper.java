package org.alicebot.ab.llm;

import org.jetbrains.annotations.NotNull;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

public class GenAIHelper {

    private static final Map<String, String> GEMINI_PARAM_MAP = Map.of(
            "max_tokens", "maxOutputTokens",
            "temperature", "temperature",
            "top_p", "topP",
            "top_k", "topK"
    );

    // --- GPT ---
    @NotNull
    public static JSONObject buildGptRequest(ChatContext context, String model, String addparams) throws JSONException {
        JSONObject jsonRequest = new JSONObject();
        jsonRequest.put("model", model);

        JSONArray messages = new JSONArray();

        if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
            messages.put(new JSONObject().put("role", "system").put("content", context.getSystemPrompt()));
        }

        // Dodaj historię i bieżące wiadomości
        for (ChatContext.ChatMessage msg : context.getMessages()) {
            String roleStr = msg.role() == ChatContext.Role.ASSISTANT ? "assistant" : "user";
            messages.put(buildOpenAiMessage(roleStr, msg));
        }

        jsonRequest.put("messages", messages);
        applyParamsDirectly(jsonRequest, parseParams(addparams));
        return jsonRequest;
    }

    // --- OLLAMA ---
    @NotNull
    public static JSONObject buildOllamaRequest(ChatContext context, String model, boolean stream, String addparams) throws JSONException {
        JSONObject jsonRequest = new JSONObject();
        jsonRequest.put("model", model);
        jsonRequest.put("stream", stream);

        JSONArray messages = new JSONArray();

        if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
            messages.put(new JSONObject().put("role", "system").put("content", context.getSystemPrompt()));
        }

        for (ChatContext.ChatMessage msg : context.getMessages()) {
            String roleStr = msg.role() == ChatContext.Role.ASSISTANT ? "assistant" : "user";
            JSONObject msgObj = new JSONObject().put("role", roleStr).put("content", msg.content());
            JSONArray images = new JSONArray();
            for (ChatAttachment att : msg.attachments()) {
                if (att.isImage() && att.hasBinaryData()) {
                    images.put(att.toBase64());
                }
            }
            if (!images.isEmpty()) {
                msgObj.put("images", images);
            }
            messages.put(msgObj);
        }

        jsonRequest.put("messages", messages);

        Map<String, String> params = parseParams(addparams);
        if (!params.isEmpty()) {
            JSONObject options = new JSONObject();
            applyParamsDirectly(options, params);
            jsonRequest.put("options", options);
        }
        return jsonRequest;
    }

    // --- GEMINI ---
    @NotNull
    public static JSONObject buildGeminiRequest(ChatContext context, String model, String addparams) throws JSONException {
        JSONObject jsonRequest = new JSONObject();
        jsonRequest.put("modelname", model);

        if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
            jsonRequest.put("systemInstruction", new JSONObject().put("parts",
                    new JSONArray().put(new JSONObject().put("text", context.getSystemPrompt()))));
        }

        JSONArray contents = new JSONArray();
        for (ChatContext.ChatMessage msg : context.getMessages()) {
            String roleStr = msg.role() == ChatContext.Role.ASSISTANT ? "model" : "user";
            JSONArray parts = new JSONArray();
            if (!msg.content().isEmpty()) {
                parts.put(new JSONObject().put("text", msg.content()));
            }
            for (ChatAttachment att : msg.attachments()) {
                if ((att.isImage() || att.isPdf()) && att.hasBinaryData()) {
                    parts.put(new JSONObject().put("inlineData",
                            new JSONObject()
                                    .put("mimeType", att.mimeType())
                                    .put("data", att.toBase64())));
                }
            }
            if (parts.isEmpty()) {
                parts.put(new JSONObject().put("text", ""));
            }
            contents.put(new JSONObject().put("role", roleStr).put("parts", parts));
        }

        if (!contents.isEmpty()) {
            jsonRequest.put("contents", contents);
        }

        Map<String, String> params = parseParams(addparams);
        if (!params.isEmpty()) {
            JSONObject genConfig = new JSONObject();
            for (Map.Entry<String, String> entry : params.entrySet()) {
                String geminiKey = GEMINI_PARAM_MAP.getOrDefault(entry.getKey(), entry.getKey());
                if (isNumeric(entry.getValue())) genConfig.put(geminiKey, Double.parseDouble(entry.getValue()));
                else genConfig.put(geminiKey, entry.getValue());
            }
            jsonRequest.put("generationConfig", genConfig);
        }
        return jsonRequest;
    }

    // --- CLAUDE (Anthropic Messages API) ---
    @NotNull
    public static JSONObject buildClaudeRequest(ChatContext context, String model, String addparams) throws JSONException {
        JSONObject jsonRequest = new JSONObject();
        jsonRequest.put("model", model);
        jsonRequest.put("max_tokens", 1024);

        if (context.getSystemPrompt() != null && !context.getSystemPrompt().isEmpty()) {
            jsonRequest.put("system", context.getSystemPrompt());
        }

        JSONArray messages = new JSONArray();
        for (ChatContext.ChatMessage msg : context.getMessages()) {
            String roleStr = msg.role() == ChatContext.Role.ASSISTANT ? "assistant" : "user";
            messages.put(buildClaudeMessage(roleStr, msg));
        }
        jsonRequest.put("messages", messages);

        Map<String, String> params = parseParams(addparams);
        for (Map.Entry<String, String> entry : params.entrySet()) {
            String key = entry.getKey();
            String val = entry.getValue();
            if ("max_tokens".equals(key) || "top_k".equals(key)) {
                try {
                    jsonRequest.put(key, Integer.parseInt(val));
                } catch (NumberFormatException e) {
                    if (isNumeric(val)) jsonRequest.put(key, (int) Double.parseDouble(val));
                }
            } else if (isNumeric(val)) {
                jsonRequest.put(key, Double.parseDouble(val));
            } else {
                jsonRequest.put(key, val);
            }
        }
        return jsonRequest;
    }

    private static JSONObject buildOpenAiMessage(String roleStr, ChatContext.ChatMessage msg) throws JSONException {
        boolean hasImages = msg.attachments().stream().anyMatch(a -> a.isImage() && a.hasBinaryData());
        if (!hasImages) {
            return new JSONObject().put("role", roleStr).put("content", msg.content());
        }
        JSONArray parts = new JSONArray();
        if (!msg.content().isEmpty()) {
            parts.put(new JSONObject().put("type", "text").put("text", msg.content()));
        }
        for (ChatAttachment att : msg.attachments()) {
            if (att.isImage() && att.hasBinaryData()) {
                parts.put(new JSONObject()
                        .put("type", "image_url")
                        .put("image_url", new JSONObject()
                                .put("url", "data:" + att.mimeType() + ";base64," + att.toBase64())));
            }
        }
        return new JSONObject().put("role", roleStr).put("content", parts);
    }

    private static JSONObject buildClaudeMessage(String roleStr, ChatContext.ChatMessage msg) throws JSONException {
        boolean hasMedia = msg.attachments().stream()
                .anyMatch(a -> (a.isImage() || a.isPdf()) && a.hasBinaryData());
        if (!hasMedia) {
            return new JSONObject().put("role", roleStr).put("content", msg.content());
        }
        JSONArray blocks = new JSONArray();
        for (ChatAttachment att : msg.attachments()) {
            if ((att.isImage() || att.isPdf()) && att.hasBinaryData()) {
                String blockType = att.isPdf() ? "document" : "image";
                blocks.put(new JSONObject()
                        .put("type", blockType)
                        .put("source", new JSONObject()
                                .put("type", "base64")
                                .put("media_type", att.mimeType())
                                .put("data", att.toBase64())));
            }
        }
        if (!msg.content().isEmpty()) {
            blocks.put(new JSONObject().put("type", "text").put("text", msg.content()));
        }
        return new JSONObject().put("role", roleStr).put("content", blocks);
    }

    // --- UTILS ---
    private static Map<String, String> parseParams(String addparams) {
        Map<String, String> additionalParameters = new HashMap<>();
        if (addparams != null && !addparams.isEmpty()) {
            for (String param : addparams.split(",")) {
                String[] keyVal = param.split("=");
                if (keyVal.length == 2) additionalParameters.put(keyVal[0].trim(), keyVal[1].trim());
            }
        }
        return additionalParameters;
    }

    private static void applyParamsDirectly(JSONObject target, Map<String, String> params) throws JSONException {
        if (params == null) return;
        for (Map.Entry<String, String> entry : params.entrySet()) {
            if (isNumeric(entry.getValue())) target.put(entry.getKey(), Double.parseDouble(entry.getValue()));
            else target.put(entry.getKey(), entry.getValue());
        }
    }

    private static boolean isNumeric(String str) {
        if (str == null) return false;
        try { Double.parseDouble(str); return true; } catch (NumberFormatException e) { return false; }
    }
}