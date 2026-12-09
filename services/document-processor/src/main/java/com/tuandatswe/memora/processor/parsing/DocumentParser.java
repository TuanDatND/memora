package com.tuandatswe.memora.processor.parsing;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public class DocumentParser {

    public List<PageContent> parse(byte[] fileBytes, String fileName, String contentType) {
        if (isPdf(fileName, contentType)) {
            return parsePdfByPage(fileBytes);
        }
        String text = new String(fileBytes, StandardCharsets.UTF_8).trim();
        if (text.isEmpty()) {
            return List.of();
        }
        return List.of(new PageContent(null, text));
    }

    private List<PageContent> parsePdfByPage(byte[] fileBytes) {
        try (PDDocument pdf = Loader.loadPDF(fileBytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            int totalPages = pdf.getNumberOfPages();
            List<PageContent> pages = new ArrayList<>(totalPages);

            for (int page = 1; page <= totalPages; page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).trim();
                if (!text.isEmpty()) {
                    pages.add(new PageContent(page, text));
                }
            }
            return pages;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Failed to parse PDF document: " + ex.getMessage(), ex);
        }
    }

    private boolean isPdf(String fileName, String contentType) {
        boolean byName = fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean byType = contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf");
        return byName || byType;
    }
}
