package com.example.translator.service.impl;

import com.example.translator.config.TranslationProperties;
import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class GoogleWebTranslationEngineTest {
    private MockRestServiceServer server;
    private GoogleWebTranslationEngine engine;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        engine = new GoogleWebTranslationEngine(properties(), builder, false);
    }

    @Test
    void translatesMultiSegmentJapaneseTextToVietnamese() {
        server.expect(requestTo(allOf(
                        containsString("http://google-web.test/translate_a/single"),
                        containsString("client=gtx"),
                        containsString("sl=ja"),
                        containsString("tl=vi"),
                        containsString("dt=t"))))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [[["Xin chào. ","こんにちは。",null,null,10],["Hôm nay họp lúc 2 giờ.","今日の会議は2時です。",null,null,10]],null,"ja"]
                        """, MediaType.APPLICATION_JSON));

        String translated = engine.translate("こんにちは。今日の会議は2時です。", "ja", "vi");

        assertEquals("Xin chào. Hôm nay họp lúc 2 giờ.", translated);
        server.verify();
    }

    @Test
    void encodesSpecialCharactersSafelyAndNormalizesLanguages() {
        server.expect(requestTo(allOf(
                        containsString("http://google-web.test/translate_a/single"),
                        containsString("sl=en"),
                        containsString("tl=zh-CN"),
                        containsString("q=%7Btest%7D"))))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        [[["{测试} & 100%","{test} & 100%"]]]
                        """, MediaType.APPLICATION_JSON));

        String translated = engine.translate("{test} & 100%", "en-US", "zh");

        assertEquals("{测试} & 100%", translated);
        server.verify();

        assertEquals("zh-CN", GoogleWebTranslationEngine.normalizeLanguage("zh", false));
        assertEquals("zh-TW", GoogleWebTranslationEngine.normalizeLanguage("zh_TW", false));
        assertEquals("auto", GoogleWebTranslationEngine.normalizeLanguage("AUTO", true));
        assertThrows(BusinessException.class, () -> GoogleWebTranslationEngine.normalizeLanguage("auto", false));
    }

    @Test
    void throwsBusinessExceptionOnRateLimitServerErrorsAndEmptyResponse() {
        server.expect(requestTo(containsString("http://google-web.test/translate_a/single")))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();

        RestClient.Builder errorBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(errorBuilder).build();
        engine = new GoogleWebTranslationEngine(properties(), errorBuilder, false);
        server.expect(requestTo(containsString("http://google-web.test/translate_a/single")))
                .andRespond(withServerError());
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();

        RestClient.Builder emptyBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(emptyBuilder).build();
        engine = new GoogleWebTranslationEngine(properties(), emptyBuilder, false);
        server.expect(requestTo(containsString("http://google-web.test/translate_a/single")))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        assertThrows(BusinessException.class, () -> engine.translate("Hello", "en", "vi"));
        server.verify();
    }

    private TranslationProperties properties() {
        TranslationProperties properties = new TranslationProperties();
        properties.setProvider("google-web");
        properties.getGoogleWeb().setUrl("http://google-web.test/");
        return properties;
    }
}
