package com.example.translator.service.impl;

import com.example.translator.config.SpeechProperties;
import com.example.translator.dto.SpeechTranscription;
import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import java.nio.charset.StandardCharsets;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class WhisperSpeechToTextEngineTest {
    private MockRestServiceServer server;
    private WhisperSpeechToTextEngine engine;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        engine = new WhisperSpeechToTextEngine(properties("test-whisper-key"), builder, false);
    }

    @Test
    void postsMultipartAudioWithAuthAndOmitsLanguageWhenAuto() {
        byte[] audioBytes = "webm-bytes".getBytes(StandardCharsets.UTF_8);
        server.expect(requestTo("http://whisper.test/v1/audio/transcriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-whisper-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.MULTIPART_FORM_DATA))
                .andExpect(content().string(containsString("name=\"model\"")))
                .andExpect(content().string(containsString("Systran/faster-whisper-small")))
                .andExpect(content().string(containsString("name=\"response_format\"")))
                .andExpect(content().string(containsString("verbose_json")))
                .andExpect(content().string(containsString("name=\"temperature\"")))
                .andExpect(content().string(containsString("name=\"file\"; filename=\"chunk.webm\"")))
                .andExpect(content().string(not(containsString("name=\"language\""))))
                .andRespond(withSuccess("{\"text\":\"  Hello world  \",\"language\":\"english\"}", MediaType.APPLICATION_JSON));

        SpeechTranscription result = engine.transcribe(audioBytes, "chunk.webm", "audio/webm", "auto");

        assertEquals("Hello world", result.text());
        assertEquals("en", result.detectedLanguage());
        server.verify();
    }

    @Test
    void normalizesExplicitSourceLanguageAndWhisperFullLanguageNames() {
        byte[] audioBytes = "audio-bytes".getBytes(StandardCharsets.UTF_8);
        server.expect(requestTo("http://whisper.test/v1/audio/transcriptions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(containsString("name=\"language\"")))
                .andExpect(content().string(containsString("zh")))
                .andRespond(withSuccess("{\"text\":\"你好\",\"language\":\"chinese\"}", MediaType.APPLICATION_JSON));

        SpeechTranscription result = engine.transcribe(audioBytes, "clip.ogg", "audio/ogg", "zh-CN");

        assertEquals("你好", result.text());
        assertEquals("zh", result.detectedLanguage());
        server.verify();

        assertEquals("en", WhisperSpeechToTextEngine.normalizeLanguage("en-US"));
        assertEquals("zh", WhisperSpeechToTextEngine.normalizeLanguage("zh_TW"));
        assertEquals("ja", WhisperSpeechToTextEngine.normalizeLanguage("japanese"));
        assertEquals("vi", WhisperSpeechToTextEngine.normalizeLanguage("Vietnamese"));
        assertEquals("auto", WhisperSpeechToTextEngine.normalizeLanguage("AUTO"));
    }

    @Test
    void throwsBusinessExceptionOnHttpErrors() {
        byte[] audioBytes = "audio-bytes".getBytes(StandardCharsets.UTF_8);
        server.expect(requestTo("http://whisper.test/v1/audio/transcriptions"))
                .andRespond(withServerError());
        assertThrows(BusinessException.class, () -> engine.transcribe(audioBytes, "chunk.webm", "audio/webm", "en"));
        server.verify();

        RestClient.Builder badRequestBuilder = RestClient.builder();
        server = MockRestServiceServer.bindTo(badRequestBuilder).build();
        engine = new WhisperSpeechToTextEngine(properties(""), badRequestBuilder, false);
        server.expect(requestTo("http://whisper.test/v1/audio/transcriptions"))
                .andRespond(withBadRequest());
        assertThrows(BusinessException.class, () -> engine.transcribe(audioBytes, "chunk.webm", "audio/webm", "en"));
        server.verify();
    }

    @Test
    void rejectsEmptyAudioBytes() {
        assertThrows(BusinessException.class, () -> engine.transcribe(new byte[0], "chunk.webm", "audio/webm", "en"));
        assertThrows(BusinessException.class, () -> engine.transcribe(null, "chunk.webm", "audio/webm", "en"));
    }

    private SpeechProperties properties(String apiKey) {
        SpeechProperties properties = new SpeechProperties();
        properties.setProvider("whisper");
        properties.getWhisper().setUrl("http://whisper.test/");
        properties.getWhisper().setModel("Systran/faster-whisper-small");
        properties.getWhisper().setApiKey(apiKey);
        return properties;
    }
}
