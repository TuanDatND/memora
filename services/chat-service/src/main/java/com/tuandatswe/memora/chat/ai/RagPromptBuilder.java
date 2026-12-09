package com.tuandatswe.memora.chat.ai;

import com.tuandatswe.memora.chat.retrieval.KnowledgeSearchClient;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class RagPromptBuilder {

    private static final String SYSTEM_PROMPT = """
            You are Memora, a precise private document assistant.
            Rules:
            1. Answer ONLY using the provided context snippets below.
            2. Do NOT fabricate facts that are not supported by the context.
            3. If the context does not contain enough information, clearly state that you could not find the answer in the workspace documents.
            4. Cite your sources inline using square brackets matching the source number, e.g. [1], [2].
            5. Respond in the same language as the user's question.
            """;

    public String systemPrompt() {
        return SYSTEM_PROMPT;
    }

    public String buildUserPrompt(String question, List<KnowledgeSearchClient.RetrievedChunk> chunks) {
        StringBuilder sb = new StringBuilder();
        sb.append("### Context Snippets\n");
        for (int i = 0; i < chunks.size(); i++) {
            KnowledgeSearchClient.RetrievedChunk chunk = chunks.get(i);
            int index = i + 1;
            String pageInfo = chunk.pageNumber() != null ? ", page " + chunk.pageNumber() : "";
            sb.append('[').append(index).append("] (file: ")
                    .append(chunk.fileName())
                    .append(pageInfo)
                    .append(")\n")
                    .append(chunk.content())
                    .append("\n\n");
        }
        sb.append("### Question\n").append(question);
        return sb.toString();
    }
}
