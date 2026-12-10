package com.example.translator.service.impl;

import com.example.translator.config.GoogleAppsScriptProperties;
import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.hasLength;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleAppsScriptTranslationEngineTest {
    private static final String SCRIPT_URL = "https://script.google.com/macros/s/test/exec";

    @Test
    void sendsExpectedPayloadAndReturnsTranslatedText() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SCRIPT_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"token":"secret-token","text":"Hello","sourceLanguage":"","targetLanguage":"vi"}
                        """))
                .andRespond(withSuccess("""
                        {"translatedText":"Xin chào"}
                        """, MediaType.APPLICATION_JSON));

        GoogleAppsScriptTranslationEngine engine = new GoogleAppsScriptTranslationEngine(
                properties(), builder.build());

        assertEquals("Xin chào", engine.translate("Hello", "auto", "vi"));
        server.verify();
    }

    @Test
    void splitsTextToRespectAppsScriptRequestLimit() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo(SCRIPT_URL))
                .andExpect(jsonPath("$.text", hasLength(20_000)))
                .andRespond(withSuccess("{\"translatedText\":\"a\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(SCRIPT_URL))
                .andExpect(jsonPath("$.text", hasLength(1)))
                .andRespond(withSuccess("{\"translatedText\":\"b\"}", MediaType.APPLICATION_JSON));
        GoogleAppsScriptTranslationEngine engine = new GoogleAppsScriptTranslationEngine(
                properties(), builder.build());

        assertEquals("ab", engine.translate("x".repeat(20_001), "en", "vi"));
        server.verify();
    }

    @Test
    void failsClearlyWhenServiceConfigurationIsMissing() {
        GoogleAppsScriptTranslationEngine engine = new GoogleAppsScriptTranslationEngine(
                new GoogleAppsScriptProperties(), RestClient.builder().build());

        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
    }

    private GoogleAppsScriptProperties properties() {
        GoogleAppsScriptProperties properties = new GoogleAppsScriptProperties();
        properties.setUrl(SCRIPT_URL);
        properties.setToken("secret-token");
        return properties;
    }
}
