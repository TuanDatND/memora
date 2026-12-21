package com.tuandatswe.memora.chat.ai;

import java.util.function.Consumer;

public interface LlmProvider {

    String modelName();

    String generateAnswer(String systemPrompt, String userPrompt);

    default String streamAnswer(String systemPrompt, String userPrompt, Consumer<String> onDelta) {
        String full = generateAnswer(systemPrompt, userPrompt);
        if (full != null && !full.isEmpty()) {
            onDelta.accept(full);
        }
        return full != null ? full : "";
    }
}
