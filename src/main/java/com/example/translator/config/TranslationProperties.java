package com.example.translator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.translation")
public class TranslationProperties {
    private String provider = "mock";
    private final LibreTranslate libretranslate = new LibreTranslate();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public LibreTranslate getLibretranslate() { return libretranslate; }

    public static class LibreTranslate {
        private String url = "http://localhost:5000";
        private String apiKey = "";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 8000;

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    }
}
