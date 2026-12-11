package com.example.translator.service.impl;

import com.example.translator.config.GoogleAppsScriptProperties;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatTranslationEngine;
import com.example.translator.service.TextTranslationEngine;
import com.example.translator.service.TranslationEngine;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;

@Component
public class GoogleAppsScriptTranslationEngine
        implements TranslationEngine, TextTranslationEngine, ChatTranslationEngine {
    private static final int MAX_REQUEST_LENGTH = 20_000;
    private static final Set<String> SUPPORTED_LANGUAGES =
            Set.of("en", "vi", "ja", "ko", "zh", "fr", "de", "es");

    private final GoogleAppsScriptProperties properties;
    private final RestClient restClient;

    @Autowired
    public GoogleAppsScriptTranslationEngine(GoogleAppsScriptProperties properties) {
        this(properties, createRestClient());
    }

    GoogleAppsScriptTranslationEngine(GoogleAppsScriptProperties properties, RestClient restClient) {
        this.properties = properties;
        this.restClient = restClient;
    }

    private static RestClient createRestClient() {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(60));
        return RestClient.builder().requestFactory(requestFactory).build();
    }

    @Override
    public String translate(String text, String sourceLanguage, String targetLanguage) {
        requireConfiguration();
        requireSupportedLanguage(sourceLanguage, true);
        requireSupportedLanguage(targetLanguage, false);

        StringBuilder translated = new StringBuilder(text.length());
        for (String chunk : splitText(text, MAX_REQUEST_LENGTH)) {
            translated.append(translateChunk(chunk, sourceLanguage, targetLanguage));
        }
        return translated.toString();
    }

    @Override
    public byte[] translate(byte[] source, String filename, String sourceLanguage, String targetLanguage) {
        if (filename == null) {
            throw new BusinessException("Filename is required");
        }
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".txt")) {
            String text = new String(source, StandardCharsets.UTF_8);
            return translate(text, sourceLanguage, targetLanguage).getBytes(StandardCharsets.UTF_8);
        }
        if (lower.endsWith(".pdf")) return translatePdf(source, sourceLanguage, targetLanguage);
        if (lower.endsWith(".docx")) return translateDocx(source, sourceLanguage, targetLanguage);
        if (lower.endsWith(".xlsx")) return translateXlsx(source, sourceLanguage, targetLanguage);
        throw new BusinessException("Unsupported document format: " + filename);
    }

    private String translateChunk(String text, String sourceLanguage, String targetLanguage) {
        String from = "auto".equalsIgnoreCase(sourceLanguage) ? "" : sourceLanguage;
        TranslationRequest request = new TranslationRequest(
                properties.getToken(), text, from, targetLanguage);
        try {
            TranslationResponse response = restClient.post()
                    .uri(URI.create(properties.getUrl()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(TranslationResponse.class);
            if (response == null) {
                throw new BusinessException("Google Apps Script returned an empty response");
            }
            if (response.error() != null && !response.error().isBlank()) {
                throw new BusinessException("Google Apps Script rejected the translation request: " + response.error());
            }
            if (response.translatedText() == null) {
                throw new BusinessException("Google Apps Script response did not contain translatedText");
            }
            return response.translatedText();
        } catch (RestClientException | IllegalArgumentException exception) {
            throw new BusinessException("Could not call the Google Apps Script translation service", exception);
        }
    }

    private void requireConfiguration() {
        if (properties.getUrl() == null || properties.getUrl().isBlank()
                || properties.getToken() == null || properties.getToken().isBlank()) {
            throw new BusinessException("Google Apps Script URL and token must be configured");
        }
    }

    private void requireSupportedLanguage(String language, boolean allowAuto) {
        if (language == null) {
            throw new BusinessException("A language must be selected for Google Apps Script translation");
        }
        String normalized = language.toLowerCase(Locale.ROOT);
        if ((allowAuto && "auto".equals(normalized)) || SUPPORTED_LANGUAGES.contains(normalized)) {
            return;
        }
        throw new BusinessException("Google Apps Script does not support language: " + language);
    }

    private byte[] translateDocx(byte[] source, String sourceLanguage, String targetLanguage) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(source);
             XWPFDocument document = new XWPFDocument(input);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            translateParagraphs(document.getParagraphs(), sourceLanguage, targetLanguage);
            for (XWPFTable table : document.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        translateParagraphs(cell.getParagraphs(), sourceLanguage, targetLanguage);
                    }
                }
            }
            for (var header : document.getHeaderList()) {
                translateParagraphs(header.getParagraphs(), sourceLanguage, targetLanguage);
            }
            for (var footer : document.getFooterList()) {
                translateParagraphs(footer.getParagraphs(), sourceLanguage, targetLanguage);
            }
            document.write(output);
            return output.toByteArray();
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException("Could not translate .docx document", exception);
        }
    }

    private void translateParagraphs(List<XWPFParagraph> paragraphs,
                                     String sourceLanguage, String targetLanguage) {
        for (XWPFParagraph paragraph : paragraphs) {
            String text = paragraph.getText();
            if (text == null || text.isBlank()) continue;
            String translated = translate(text, sourceLanguage, targetLanguage);
            List<XWPFRun> runs = paragraph.getRuns();
            if (!runs.isEmpty()) {
                runs.get(0).setText(translated, 0);
                for (int i = 1; i < runs.size(); i++) {
                    runs.get(i).setText("", 0);
                }
            } else {
                paragraph.createRun().setText(translated);
            }
        }
    }

    private byte[] translateXlsx(byte[] source, String sourceLanguage, String targetLanguage) {
        try (ByteArrayInputStream input = new ByteArrayInputStream(source);
             XSSFWorkbook workbook = new XSSFWorkbook(input);
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (var sheet : workbook) {
                for (var row : sheet) {
                    for (Cell cell : row) {
                        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
                            String text = cell.getStringCellValue();
                            if (!text.isBlank()) {
                                cell.setCellValue(translate(text, sourceLanguage, targetLanguage));
                            }
                        }
                    }
                }
            }
            workbook.write(output);
            return output.toByteArray();
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException("Could not translate .xlsx document", exception);
        }
    }

    private byte[] translatePdf(byte[] source, String sourceLanguage, String targetLanguage) {
        try (PDDocument sourceDocument = Loader.loadPDF(source);
             PDDocument translatedDocument = new PDDocument();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PDFTextStripper stripper = new PDFTextStripper();
            PDFont font = loadPdfFont(translatedDocument);
            for (int pageIndex = 1; pageIndex <= sourceDocument.getNumberOfPages(); pageIndex++) {
                stripper.setStartPage(pageIndex);
                stripper.setEndPage(pageIndex);
                String extracted = stripper.getText(sourceDocument).strip();
                String translated = extracted.isBlank()
                        ? ""
                        : translate(extracted, sourceLanguage, targetLanguage);

                PDPage page = new PDPage(PDRectangle.A4);
                translatedDocument.addPage(page);
                try (PDPageContentStream stream = new PDPageContentStream(translatedDocument, page)) {
                    stream.beginText();
                    stream.setFont(font, 11);
                    stream.setLeading(14);
                    stream.newLineAtOffset(50, 780);
                    for (String line : wrapPdfText(translated, 90)) {
                        stream.showText(line);
                        stream.newLine();
                    }
                    stream.endText();
                }
            }
            translatedDocument.save(output);
            return output.toByteArray();
        } catch (IOException | RuntimeException exception) {
            throw new BusinessException("Could not translate .pdf document", exception);
        }
    }

    private PDFont loadPdfFont(PDDocument document) throws IOException {
        String[] candidates = {
                "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf",
                "/usr/share/fonts/truetype/liberation2/LiberationSans-Regular.ttf"
        };
        for (String candidate : candidates) {
            File fontFile = new File(candidate);
            if (fontFile.isFile()) return PDType0Font.load(document, fontFile);
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    private List<String> wrapPdfText(String text, int lineLength) {
        var lines = new java.util.ArrayList<String>();
        if (text.isBlank()) return lines;
        String[] paragraphs = text.split("\\R");
        for (String paragraph : paragraphs) {
            int start = 0;
            while (start < paragraph.length()) {
                int end = Math.min(start + lineLength, paragraph.length());
                if (end < paragraph.length()) {
                    int space = paragraph.lastIndexOf(' ', end);
                    if (space > start) end = space;
                }
                lines.add(paragraph.substring(start, end).stripLeading());
                start = end;
                while (start < paragraph.length() && Character.isWhitespace(paragraph.charAt(start))) start++;
            }
        }
        return lines;
    }

    private List<String> splitText(String text, int maxLength) {
        var chunks = new java.util.ArrayList<String>();
        String remaining = text;
        while (remaining.length() > maxLength) {
            int splitAt = remaining.lastIndexOf('\n', maxLength);
            if (splitAt < maxLength / 2) {
                splitAt = remaining.lastIndexOf(' ', maxLength);
            }
            if (splitAt < maxLength / 2) {
                splitAt = maxLength;
                if (Character.isHighSurrogate(remaining.charAt(splitAt - 1))
                        && Character.isLowSurrogate(remaining.charAt(splitAt))) {
                    splitAt--;
                }
            }
            chunks.add(remaining.substring(0, splitAt));
            remaining = remaining.substring(splitAt);
        }
        chunks.add(remaining);
        return chunks;
    }

    private record TranslationRequest(String token, String text, String sourceLanguage, String targetLanguage) {}
    private record TranslationResponse(String translatedText, String error) {}
}
