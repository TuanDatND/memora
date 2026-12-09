package com.tuandatswe.memora.processor.embedding;

import java.util.List;

public interface EmbeddingProvider {

    String modelName();

    List<float[]> embedDocuments(List<String> texts);
}
