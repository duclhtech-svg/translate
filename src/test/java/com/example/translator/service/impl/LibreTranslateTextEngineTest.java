package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class LibreTranslateTextEngineTest {
    private MockRestServiceServer server;
    private LibreTranslateTextEngine engine;

    @BeforeEach
    void setUp() {
        TranslationProperties properties = new TranslationProperties();
        properties.getLibretranslate().setUrl("http://libretranslate.test/");
        properties.getLibretranslate().setApiKey("test-api-key");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        engine = new LibreTranslateTextEngine(properties, builder, false);
    }

    @Test
    void sendsExpectedRequestAndReturnsTranslation() {
        server.expect(requestTo("http://libretranslate.test/translate"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"q":"Hello","source":"en","target":"vi","format":"text","api_key":"test-api-key"}
                        """))
                .andRespond(withSuccess("{\"translatedText\":\"Xin chào\"}", MediaType.APPLICATION_JSON));

        assertEquals("Xin chào", engine.translate("Hello", "en-US", "vi"));
        server.verify();
    }

    @Test
    void normalizesChineseRegionsAndKeepsAuto() {
        assertEquals("zh", LibreTranslateTextEngine.normalizeLanguage("zh-CN"));
        assertEquals("zh", LibreTranslateTextEngine.normalizeLanguage("zh_TW"));
        assertEquals("auto", LibreTranslateTextEngine.normalizeLanguage("AUTO"));
    }

    @Test
    void turnsHttpErrorsAndMissingTranslationIntoBusinessErrors() {
        server.expect(requestTo("http://libretranslate.test/translate"))
                .andRespond(withServerError());
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();

        RestClient.Builder badRequestBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(badRequestBuilder).build();
        engine = new LibreTranslateTextEngine(properties(), badRequestBuilder, false);
        server.expect(requestTo("http://libretranslate.test/translate"))
                .andRespond(withBadRequest());
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();

        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        engine = new LibreTranslateTextEngine(properties(), builder, false);
        server.expect(requestTo("http://libretranslate.test/translate"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();
    }

    private TranslationProperties properties() {
        TranslationProperties properties = new TranslationProperties();
        properties.getLibretranslate().setUrl("http://libretranslate.test");
        properties.getLibretranslate().setApiKey("test-api-key");
        return properties;
    }
}
