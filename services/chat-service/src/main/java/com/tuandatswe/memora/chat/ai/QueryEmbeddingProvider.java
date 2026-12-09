package com.tuandatswe.memora.chat.ai;

import java.util.List;

public interface QueryEmbeddingProvider {

    List<Double> embedQuery(String query);
}
