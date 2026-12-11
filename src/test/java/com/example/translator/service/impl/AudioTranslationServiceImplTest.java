package com.example.translator.service.impl;

import com.example.translator.dto.AudioTranslationResponse;
import com.example.translator.dto.SpeechTranscription;
import com.example.translator.entity.AppUser;
import com.example.translator.entity.ChatRoom;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.ChatService;
import com.example.translator.service.SpeechToTextEngine;
import com.example.translator.service.TextTranslationEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AudioTranslationServiceImplTest {
    private SpeechToTextEngine speechToTextEngine;
    private TextTranslationEngine textTranslationEngine;
    private ChatService chatService;
    private AudioTranslationServiceImpl service;
    private AppUser user;
    private UUID roomId;

    @BeforeEach
    void setUp() {
        speechToTextEngine = mock(SpeechToTextEngine.class);
        textTranslationEngine = mock(TextTranslationEngine.class);
        chatService = mock(ChatService.class);
        service = new AudioTranslationServiceImpl(speechToTextEngine, textTranslationEngine, chatService);

        user = new AppUser("user@example.test", "Tester", "hash");
        ReflectionTestUtils.setField(user, "id", UUID.randomUUID());
        roomId = UUID.randomUUID();
    }

    @Test
    void transcribesAndTranslatesAudioChunk() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm;codecs=opus", "audio-data".getBytes(StandardCharsets.UTF_8));
        when(speechToTextEngine.transcribe(any(), eq("chunk.webm"), eq("audio/webm;codecs=opus"), eq("auto")))
                .thenReturn(new SpeechTranscription("  Hello team  ", "en"));
        when(textTranslationEngine.translate("Hello team", "en", "vi")).thenReturn("Xin chào cả nhóm");

        AudioTranslationResponse response = service.transcribeAndTranslate(audio, "auto", "vi", null, user, false);

        assertFalse(response.empty());
        assertEquals("en", response.sourceLanguage());
        assertEquals("vi", response.targetLanguage());
        assertEquals("Hello team", response.transcript());
        assertEquals("Xin chào cả nhóm", response.translatedText());
        verify(chatService, never()).sendMessage(any(), any(), any(), anyBoolean());
    }

    @Test
    void skipsTranslationAndChatWhenTranscriptIsBlank() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "silence".getBytes(StandardCharsets.UTF_8));
        when(speechToTextEngine.transcribe(any(), any(), any(), eq("en")))
                .thenReturn(new SpeechTranscription("   ", "en"));

        AudioTranslationResponse response = service.transcribeAndTranslate(audio, "en", "vi", roomId, user, true);

        assertTrue(response.empty());
        assertEquals("", response.transcript());
        assertEquals("", response.translatedText());
        verifyNoInteractions(textTranslationEngine);
        verify(chatService).getMemberRoom(roomId, user);
        verify(chatService, never()).sendMessage(any(), any(), any(), anyBoolean());
    }

    @Test
    void skipsTranslationWhenDetectedSourceMatchesTarget() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "data".getBytes(StandardCharsets.UTF_8));
        when(speechToTextEngine.transcribe(any(), any(), any(), eq("auto")))
                .thenReturn(new SpeechTranscription("Xin chào", "vi"));

        AudioTranslationResponse response = service.transcribeAndTranslate(audio, "auto", "vi", null, user, false);

        assertFalse(response.empty());
        assertEquals("vi", response.sourceLanguage());
        assertEquals("Xin chào", response.transcript());
        assertEquals("Xin chào", response.translatedText());
        verifyNoInteractions(textTranslationEngine);
    }

    @Test
    void verifiesRoomMembershipAndPostsTranscriptWhenPostToChatEnabled() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "data".getBytes(StandardCharsets.UTF_8));
        when(chatService.getMemberRoom(roomId, user)).thenReturn(new ChatRoom("Room", user));
        when(speechToTextEngine.transcribe(any(), any(), any(), eq("en")))
                .thenReturn(new SpeechTranscription("Meeting starts now", "en"));
        when(textTranslationEngine.translate("Meeting starts now", "en", "vi")).thenReturn("Cuộc họp bắt đầu ngay bây giờ");

        AudioTranslationResponse response = service.transcribeAndTranslate(audio, "en", "vi", roomId, user, true);

        assertEquals("Meeting starts now", response.transcript());
        assertEquals("Cuộc họp bắt đầu ngay bây giờ", response.translatedText());
        verify(chatService).getMemberRoom(roomId, user);
        verify(chatService).sendMessage(roomId, user, "Meeting starts now", true, "en");
    }

    @Test
    void filtersCommonWhisperSilenceHallucinations() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "silence".getBytes(StandardCharsets.UTF_8));
        when(speechToTextEngine.transcribe(any(), any(), any(), eq("ja")))
                .thenReturn(new SpeechTranscription("ご視聴ありがとうございました。", "ja"))
                .thenReturn(new SpeechTranscription("Thank you for watching.", "en"))
                .thenReturn(new SpeechTranscription("...", "en"));

        for (int i = 0; i < 3; i++) {
            AudioTranslationResponse response = service.transcribeAndTranslate(audio, "ja", "vi", roomId, user, true);
            assertTrue(response.empty());
            assertEquals("", response.transcript());
            assertEquals("", response.translatedText());
        }

        verifyNoInteractions(textTranslationEngine);
        verify(chatService, never()).sendMessage(any(), any(), any(), anyBoolean(), any());
    }

    @Test
    void returnsTranscriptEvenWhenTranslationFailsSoftly() {
        MockMultipartFile audio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "data".getBytes(StandardCharsets.UTF_8));
        when(speechToTextEngine.transcribe(any(), any(), any(), eq("en")))
                .thenReturn(new SpeechTranscription("Live caption", "en"));
        when(textTranslationEngine.translate("Live caption", "en", "vi"))
                .thenThrow(new BusinessException("LibreTranslate starting up"));

        AudioTranslationResponse response = service.transcribeAndTranslate(audio, "en", "vi", null, user, false);

        assertFalse(response.empty());
        assertEquals("Live caption", response.transcript());
        assertEquals("", response.translatedText());
        assertEquals("LibreTranslate starting up", response.translationError());
    }

    @Test
    void rejectsInvalidInputsAndOversizedChunks() {
        MockMultipartFile emptyAudio = new MockMultipartFile("audio", "empty.webm", "audio/webm", new byte[0]);
        assertThrows(BusinessException.class,
                () -> service.transcribeAndTranslate(emptyAudio, "auto", "vi", null, user, false));

        MockMultipartFile hugeAudio = new MockMultipartFile(
                "audio", "huge.webm", "audio/webm", new byte[10 * 1024 * 1024 + 1]);
        assertThrows(BusinessException.class,
                () -> service.transcribeAndTranslate(hugeAudio, "auto", "vi", null, user, false));

        MockMultipartFile validAudio = new MockMultipartFile(
                "audio", "chunk.webm", "audio/webm", "data".getBytes(StandardCharsets.UTF_8));
        assertThrows(BusinessException.class,
                () -> service.transcribeAndTranslate(validAudio, "auto", "auto", null, user, false));
        assertThrows(BusinessException.class,
                () -> service.transcribeAndTranslate(validAudio, "auto", "vi", null, user, true));
    }

    @Test
    void postsFinalizedCaptionToChatWithExplicitSourceLanguage() {
        when(chatService.getMemberRoom(roomId, user)).thenReturn(new ChatRoom("Room", user));

        service.postCaptionToChat(roomId, user, "  今日の会議を始めます。  ", "ja");

        verify(chatService).getMemberRoom(roomId, user);
        verify(chatService).sendMessage(roomId, user, "今日の会議を始めます。", true, "ja");

        assertThrows(BusinessException.class,
                () -> service.postCaptionToChat(null, user, "今日の会議を始めます。", "ja"));
        assertThrows(BusinessException.class,
                () -> service.postCaptionToChat(roomId, user, "   ", "ja"));
    }
}
