package com.tuandatswe.memora.processor.parsing;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DocumentParserTest {

    private final DocumentParser parser = new DocumentParser();

    @Test
    void shouldExtractTextPageByPageFromRealPdf() throws IOException {
        byte[] pdfBytes = createPdfWithPages(
                "Page one discusses Kafka partitioning.",
                "Page two explains pgvector HNSW indexing."
        );

        List<PageContent> pages = parser.parse(pdfBytes, "architecture.pdf", "application/pdf");

        assertThat(pages).hasSize(2);
        assertThat(pages.get(0).pageNumber()).isEqualTo(1);
        assertThat(pages.get(0).text()).contains("Kafka partitioning");
        assertThat(pages.get(1).pageNumber()).isEqualTo(2);
        assertThat(pages.get(1).text()).contains("pgvector HNSW indexing");
    }

    @Test
    void shouldParseMarkdownWithNullPageNumber() {
        byte[] mdBytes = "# Title\n\nSome markdown content.".getBytes(StandardCharsets.UTF_8);

        List<PageContent> pages = parser.parse(mdBytes, "readme.md", "text/markdown");

        assertThat(pages).hasSize(1);
        assertThat(pages.get(0).pageNumber()).isNull();
        assertThat(pages.get(0).text()).isEqualTo("# Title\n\nSome markdown content.");
    }

    @Test
    void shouldReturnEmptyListForBlankTextFile() {
        byte[] blank = "   \n\t  ".getBytes(StandardCharsets.UTF_8);

        List<PageContent> pages = parser.parse(blank, "empty.txt", "text/plain");

        assertThat(pages).isEmpty();
    }

    @Test
    void shouldThrowIllegalArgumentExceptionForCorruptedPdf() {
        byte[] corrupted = "this is definitely not a valid PDF file".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> parser.parse(corrupted, "corrupt.pdf", "application/pdf"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Failed to parse PDF");
    }

    private byte[] createPdfWithPages(String... pageTexts) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            for (String text : pageTexts) {
                PDPage page = new PDPage();
                doc.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                    stream.beginText();
                    stream.setFont(font, 12);
                    stream.newLineAtOffset(50, 700);
                    stream.showText(text);
                    stream.endText();
                }
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
