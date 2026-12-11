package com.example.translator.service.impl;

import com.example.translator.config.GeminiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.net.http.WebSocketHandshakeException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class GeminiTranscriptionService {
    private static final Logger log = LoggerFactory.getLogger(GeminiTranscriptionService.class);
    private static final String ENDPOINT = "wss://generativelanguage.googleapis.com/ws/"
            + "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=";
    private static final int MAX_AUDIO_BYTES_PER_SECOND = 128_000;
    private final GeminiProperties properties;
    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messaging;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ConcurrentMap<String, TranscriptionSession> sessions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, TranscriptionSession> activeUsers = new ConcurrentHashMap<>();

    public GeminiTranscriptionService(GeminiProperties properties, ObjectMapper objectMapper,
                                      SimpMessagingTemplate messaging) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.messaging = messaging;
    }

    public void start(String sessionId, UUID roomId, String username) {
        if (!properties.isConfigured()) {
            sendError(username, "Gemini STT is not configured on the server.");
            return;
        }
        TranscriptionSession session = new TranscriptionSession(sessionId, roomId, username);
        synchronized (activeUsers) {
            TranscriptionSession active = activeUsers.get(username);
            if (active != null && !active.sessionId.equals(sessionId)) {
                sendError(username, "Another Gemini transcription is already active for this account.");
                return;
            }
            TranscriptionSession previous = sessions.put(sessionId, session);
            if (previous != null) previous.close();
            activeUsers.put(username, session);
        }
        session.sendToUser(Map.of("type", "connecting"));

        try {
            String encodedKey = URLEncoder.encode(properties.getApiKey(), StandardCharsets.UTF_8);
            URI uri = URI.create(ENDPOINT + encodedKey);
            httpClient.newWebSocketBuilder().buildAsync(uri, session)
                    .orTimeout(12, TimeUnit.SECONDS)
                    .whenComplete((socket, exception) -> {
                        if (exception != null) session.fail(exception);
                        else if (sessions.get(sessionId) != session) {
                            socket.sendClose(WebSocket.NORMAL_CLOSURE, "Transcription stopped");
                        }
                    });
        } catch (RuntimeException exception) {
            session.fail(exception);
        }
    }

    public void sendAudio(String sessionId, UUID roomId, String username, byte[] audio) {
        TranscriptionSession session = sessions.get(sessionId);
        if (session == null) return;
        if (!owns(session, roomId, username)) {
            sendError(username, "Gemini transcription session is not available.");
            return;
        }
        if (audio.length == 0 || !session.ready || session.stopping) {
            sendError(username, "Gemini transcription is not ready to receive audio.");
            return;
        }
        if (!session.acceptAudio(audio.length)) {
            session.fail(new IllegalStateException("Audio chunk rate limit exceeded"));
            return;
        }
        session.sendRealtimeAudio(Base64.getEncoder().encodeToString(audio));
    }

    public void stop(String sessionId, UUID roomId, String username) {
        TranscriptionSession session = sessions.get(sessionId);
        if (!owns(session, roomId, username)) return;
        session.stop();
    }

    @EventListener
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        TranscriptionSession session = sessions.remove(event.getSessionId());
        if (session != null) session.close();
    }

    private boolean owns(TranscriptionSession session, UUID roomId, String username) {
        return session != null && session.roomId.equals(roomId) && session.username.equals(username);
    }

    private void sendError(String username, String message) {
        messaging.convertAndSendToUser(username, "/queue/gemini-transcription",
                Map.of("type", "error", "message", message));
    }

    private final class TranscriptionSession implements WebSocket.Listener {
        private final String sessionId;
        private final UUID roomId;
        private final String username;
        private final StringBuilder incomingText = new StringBuilder();
        private final ByteArrayOutputStream incomingBinary = new ByteArrayOutputStream();
        private CompletableFuture<Void> sendTail = CompletableFuture.completedFuture(null);
        private volatile WebSocket socket;
        private volatile boolean ready;
        private volatile boolean stopping;
        private long lastAudioNanos;
        private long audioWindowStartedNanos;
        private int audioWindowBytes;

        private TranscriptionSession(String sessionId, UUID roomId, String username) {
            this.sessionId = sessionId;
            this.roomId = roomId;
            this.username = username;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            if (sessions.get(sessionId) != this) {
                webSocket.abort();
                return;
            }
            socket = webSocket;
            log.info("Gemini WebSocket upgrade succeeded (HTTP 101); waiting for setup acknowledgement (session {})",
                    sessionId);
            try {
                String setup = objectMapper.writeValueAsString(Map.of("setup", Map.of(
                        "model", "models/gemini-transcribe-live-1",
                        "generationConfig", Map.of("responseModalities", List.of("TEXT")),
                        "inputAudioTranscription", Map.of("mode", "SMART", "languageCodes", List.of())
                )));
                sendJson(setup);
                webSocket.request(1);
                CompletableFuture.delayedExecutor(8, TimeUnit.SECONDS).execute(() -> {
                    if (!ready && sessions.get(sessionId) == this) {
                        fail(new TimeoutException("Gemini setup acknowledgement timed out"),
                                "Google opened the WebSocket but did not acknowledge the transcription setup. "
                                        + "Check the Gemini Live API setup and API-key permissions.");
                    }
                });
            } catch (Exception exception) {
                fail(exception);
            }
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            incomingText.append(data);
            if (last) {
                String message = incomingText.toString();
                incomingText.setLength(0);
                handleMessage(message);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onBinary(WebSocket webSocket, ByteBuffer data, boolean last) {
            byte[] fragment = new byte[data.remaining()];
            data.get(fragment);
            String message = null;
            int messageBytes = 0;
            synchronized (incomingBinary) {
                incomingBinary.writeBytes(fragment);
                if (last) {
                    messageBytes = incomingBinary.size();
                    message = incomingBinary.toString(StandardCharsets.UTF_8);
                    incomingBinary.reset();
                }
            }
            if (message != null) {
                try {
                    JsonNode root = objectMapper.readTree(message);
                    if (root.isObject()) {
                        handleMessage(message);
                    } else {
                        log.warn("Gemini returned a non-object binary frame (session {}, bytes {})",
                                sessionId, messageBytes);
                    }
                } catch (Exception exception) {
                    log.warn("Gemini returned a non-JSON binary frame (session {}, bytes {})",
                            sessionId, messageBytes);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            log.info("Gemini WebSocket closed (session {}, status {}, reason '{}', setup acknowledged {})",
                    sessionId, statusCode, redact(reason), ready);
            if (stopping) sendToUser(Map.of("type", "stopped"));
            if (sessions.remove(sessionId, this)) {
                activeUsers.remove(username, this);
                if (!stopping) {
                    if (ready) {
                        sendToUser(Map.of(
                                "type", "closed",
                                "message", "Gemini transcription connection closed unexpectedly."
                        ));
                    } else {
                        sendError(username, "Gemini transcription connection closed before setup completed.");
                    }
                }
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            fail(error);
        }

        private void handleMessage(String message) {
            try {
                JsonNode root = objectMapper.readTree(message);
                List<String> responseFields = root.properties().stream().map(Map.Entry::getKey).toList();
                if (!ready) {
                    log.info("Gemini frame received before setup acknowledgement (session {}, fields {})",
                            sessionId, responseFields);
                } else {
                    log.debug("Gemini frame received (session {}, fields {})", sessionId, responseFields);
                }
                if (root.has("error")) {
                    JsonNode error = root.path("error");
                    String code = error.path("code").asText("");
                    String errorMessage = redact(error.path("message").asText(""));
                    String details = "Gemini rejected transcription setup"
                            + (code.isBlank() ? "" : " (" + code + ")")
                            + (errorMessage.isBlank() ? "." : ": " + errorMessage);
                    fail(new IllegalStateException("Gemini returned an error response"), details);
                    return;
                }
                if (root.has("setupComplete")) {
                    ready = true;
                    log.info("Gemini transcription setup acknowledged (session {})", sessionId);
                    sendToUser(Map.of("type", "ready"));
                    if (stopping) sendAudioEnd();
                    return;
                }
                if (!root.has("serverContent")) {
                    log.warn("Unexpected Gemini setup response fields for session {}: {}",
                            sessionId, root.properties().stream().map(Map.Entry::getKey).toList());
                }
                JsonNode content = root.path("serverContent");
                JsonNode interim = content.path("interimInputTranscription").path("text");
                if (interim.isTextual() && !interim.asText().isBlank()) {
                    sendToUser(Map.of("type", "interim", "text", interim.asText()));
                }
                JsonNode transcript = content.path("inputTranscription").path("text");
                if (transcript.isTextual() && !transcript.asText().isBlank()) {
                    sendToUser(Map.of("type", "final", "text", transcript.asText(), "cumulative", true));
                }
                if (stopping && content.path("turnComplete").asBoolean()) close();
            } catch (Exception exception) {
                fail(exception);
            }
        }

        private synchronized void sendRealtimeAudio(String base64Audio) {
            try {
                String audioMessage = objectMapper.writeValueAsString(Map.of("realtimeInput", Map.of(
                        "audio", Map.of("data", base64Audio, "mimeType", "audio/pcm;rate=16000")
                )));
                sendJson(audioMessage);
            } catch (Exception exception) {
                fail(exception);
            }
        }

        private synchronized boolean acceptAudio(int audioBytes) {
            long now = System.nanoTime();
            if (lastAudioNanos != 0 && now - lastAudioNanos < TimeUnit.MILLISECONDS.toNanos(10)) return false;
            if (audioWindowStartedNanos == 0 ||
                    now - audioWindowStartedNanos >= TimeUnit.SECONDS.toNanos(1)) {
                audioWindowStartedNanos = now;
                audioWindowBytes = 0;
            }
            if (audioBytes > MAX_AUDIO_BYTES_PER_SECOND - audioWindowBytes) return false;
            lastAudioNanos = now;
            audioWindowBytes += audioBytes;
            return true;
        }

        private synchronized void stop() {
            if (stopping) return;
            stopping = true;
            if (ready) sendAudioEnd();
            CompletableFuture.delayedExecutor(2, TimeUnit.SECONDS).execute(this::close);
        }

        private void sendAudioEnd() {
            try {
                sendJson(objectMapper.writeValueAsString(Map.of("realtimeInput", Map.of("audioStreamEnd", true))));
            } catch (Exception exception) {
                fail(exception);
            }
        }

        private synchronized void sendJson(String message) {
            boolean setupMessage = message.startsWith("{\"setup\"");
            sendTail = sendTail.handle((ignored, exception) -> null).thenCompose(ignored -> {
                WebSocket current = socket;
                if (current == null) return CompletableFuture.failedFuture(new IllegalStateException("Gemini socket is not open"));
                return current.sendText(message, true).thenApply(sent -> null);
            });
            sendTail.whenComplete((ignored, exception) -> {
                if (exception != null) fail(exception);
                else if (setupMessage) log.info("Gemini setup frame sent (session {})", sessionId);
            });
        }

        private void sendToUser(Map<String, ?> message) {
            messaging.convertAndSendToUser(username, "/queue/gemini-transcription", message);
        }

        private String redact(String value) {
            if (value == null) return "";
            String key = properties.getApiKey();
            if (key != null && !key.isBlank()) value = value.replace(key, "[redacted]");
            return value.length() > 240 ? value.substring(0, 240) : value;
        }

        private void fail(Throwable exception) {
            fail(exception, describeFailure(exception));
        }

        private String describeFailure(Throwable exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof WebSocketHandshakeException handshake) {
                    int status = handshake.getResponse().statusCode();
                    return "Gemini WebSocket handshake failed (HTTP " + status
                            + "). Verify the API key and its Gemini Live access.";
                }
                if (cause instanceof java.net.UnknownHostException) {
                    return "The app server could not resolve Google's Gemini API host.";
                }
                if (cause instanceof TimeoutException) {
                    return "Google did not complete the Gemini WebSocket handshake in time. Check server network access and Live API availability.";
                }
            }
            return "Gemini connection failed. Verify the API key, Live API access, and server network.";
        }

        private void fail(Throwable exception, String clientMessage) {
            if (!sessions.remove(sessionId, this)) return;
            activeUsers.remove(username, this);
            ready = false;
            log.warn("Gemini transcription failed for STOMP session {} ({}): {}; upstream detail: {}",
                    sessionId, exception.getClass().getSimpleName(), clientMessage, redact(exception.getMessage()));
            sendError(username, clientMessage);
            close();
        }

        private synchronized void close() {
            sessions.remove(sessionId, this);
            activeUsers.remove(username, this);
            ready = false;
            WebSocket current = socket;
            if (current != null && !current.isOutputClosed()) {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "Transcription stopped");
            }
        }
    }
}
