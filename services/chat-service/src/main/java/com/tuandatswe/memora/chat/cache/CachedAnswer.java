package com.tuandatswe.memora.chat.cache;

import com.tuandatswe.memora.chat.conversation.dto.Citation;

import java.util.List;

public record CachedAnswer(
        String answer,
        List<Citation> citations,
        String modelUsed
) {
}
