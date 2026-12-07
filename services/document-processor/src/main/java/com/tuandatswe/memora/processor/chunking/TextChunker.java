package com.tuandatswe.memora.processor.chunking;

import com.tuandatswe.memora.processor.config.ProcessorProperties;
import com.tuandatswe.memora.processor.parsing.PageContent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class TextChunker {

    private final ProcessorProperties.ChunkingProperties properties;

    public List<TextChunk> chunk(List<PageContent> pages) {
        int chunkSize = properties.chunkSizeChars();
        int overlap = Math.min(properties.overlapChars(), chunkSize / 2);

        List<TextChunk> result = new ArrayList<>();
        int chunkIndex = 0;

        for (PageContent page : pages) {
            String normalized = normalizeWhitespace(page.text());
            if (normalized.isEmpty()) {
                continue;
            }

            int start = 0;
            while (start < normalized.length()) {
                int targetEnd = Math.min(start + chunkSize, normalized.length());
                int end = adjustToBoundary(normalized, start, targetEnd);

                String slice = normalized.substring(start, end).trim();
                if (!slice.isEmpty()) {
                    result.add(new TextChunk(chunkIndex++, page.pageNumber(), slice));
                }

                if (end >= normalized.length()) {
                    break;
                }
                start = Math.max(end - overlap, start + 1);
            }
        }
        return result;
    }

    private int adjustToBoundary(String text, int start, int targetEnd) {
        if (targetEnd >= text.length()) {
            return text.length();
        }
        int minBreak = start + (targetEnd - start) / 2;
        int paragraphBreak = text.lastIndexOf("\n\n", targetEnd);
        if (paragraphBreak > minBreak) {
            return paragraphBreak;
        }
        int lineBreak = text.lastIndexOf('\n', targetEnd);
        if (lineBreak > minBreak) {
            return lineBreak;
        }
        int spaceBreak = text.lastIndexOf(' ', targetEnd);
        if (spaceBreak > minBreak) {
            return spaceBreak;
        }
        return targetEnd;
    }

    private String normalizeWhitespace(String input) {
        return input.replace("\r\n", "\n")
                .replaceAll("[ \\t]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
