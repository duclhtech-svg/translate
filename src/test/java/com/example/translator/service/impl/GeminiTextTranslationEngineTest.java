package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GeminiTextTranslationEngineTest {
    private MockRestServiceServer server;
    private GeminiTextTranslationEngine engine;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        engine = new GeminiTextTranslationEngine(properties("gemini-secret-key"), builder, false);
    }

    @Test
    void postsToGeminiWithApiKeyHeaderAndExtractsTranslatedText() {
        server.expect(requestTo("http://gemini.test/v1beta/models/gemini-2.0-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "gemini-secret-key"))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().string(containsString("Japanese (ja)")))
                .andExpect(content().string(containsString("Vietnamese (vi)")))
                .andExpect(content().string(containsString("おはようございます")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"  Chào buổi sáng  "}]}}]}
                        """, MediaType.APPLICATION_JSON));

        String translated = engine.translate("おはようございます", "ja", "vi");

        assertEquals("Chào buổi sáng", translated);
        server.verify();
    }

    @Test
    void routesVertexExpressAqKeyToPublisherEndpointDisablesThinkingAndSkipsThoughtParts() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer vertexServer = MockRestServiceServer.bindTo(builder).build();
        TranslationProperties properties = properties("AQ.Abc123VertexExpressKey");
        properties.getGemini().setUrl("https://generativelanguage.googleapis.com");
        properties.getGemini().setModel("gemini-2.5-flash");
        GeminiTextTranslationEngine vertexEngine = new GeminiTextTranslationEngine(properties, builder, false);

        vertexServer.expect(requestTo("https://aiplatform.googleapis.com/v1/publishers/google/models/gemini-2.5-flash:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "AQ.Abc123VertexExpressKey"))
                .andExpect(content().string(containsString("\"thinkingBudget\":0")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[
                            {"thought":true,"text":"internal reasoning"},
                            {"text":"  Cuộc họp hôm nay bắt đầu ngay.  "}
                        ]}}]}
                        """, MediaType.APPLICATION_JSON));

        String translated = vertexEngine.translate("今日の会議を始めます。", "ja", "vi");

        assertEquals("Cuộc họp hôm nay bắt đầu ngay.", translated);
        vertexServer.verify();
    }

    @Test
    void rejectsMissingApiKeyAndHttpErrors() {
        GeminiTextTranslationEngine missingKeyEngine = new GeminiTextTranslationEngine(
                properties(""), RestClient.builder(), false);
        assertThrows(BusinessException.class, () -> missingKeyEngine.translate("Hello", "en", "vi"));

        server.expect(requestTo("http://gemini.test/v1beta/models/gemini-2.0-flash:generateContent"))
                .andRespond(withServerError());
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();
    }

    private TranslationProperties properties(String apiKey) {
        TranslationProperties properties = new TranslationProperties();
        properties.setProvider("gemini");
        properties.getGemini().setUrl("http://gemini.test/");
        properties.getGemini().setModel("gemini-2.0-flash");
        properties.getGemini().setApiKey(apiKey);
        return properties;
    }
}
