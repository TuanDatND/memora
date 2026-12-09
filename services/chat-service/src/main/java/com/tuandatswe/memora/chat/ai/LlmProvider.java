package com.tuandatswe.memora.chat.ai;

public interface LlmProvider {

    String modelName();

    String generateAnswer(String systemPrompt, String userPrompt);
}
