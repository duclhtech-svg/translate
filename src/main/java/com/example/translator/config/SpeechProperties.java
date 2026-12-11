package com.example.translator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.speech")
public class SpeechProperties {
    private String provider = "mock";
    private final Whisper whisper = new Whisper();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public Whisper getWhisper() { return whisper; }

    public static class Whisper {
        private String url = "http://localhost:8000";
        private String model = "Systran/faster-whisper-small";
        private String apiKey = "";
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 20000;

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    }
}
