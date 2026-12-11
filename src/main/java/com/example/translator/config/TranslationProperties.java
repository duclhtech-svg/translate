package com.example.translator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.translation")
public class TranslationProperties {
    private String provider = "mock";
    private final LibreTranslate libretranslate = new LibreTranslate();
    private final Gemini gemini = new Gemini();
    private final GoogleWeb googleWeb = new GoogleWeb();

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public LibreTranslate getLibretranslate() { return libretranslate; }
    public Gemini getGemini() { return gemini; }
    public GoogleWeb getGoogleWeb() { return googleWeb; }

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

    public static class Gemini {
        private String url = "https://generativelanguage.googleapis.com";
        private String apiKey = "";
        private String model = "gemini-2.0-flash";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 10000;

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public String getApiKey() { return apiKey; }
        public void setApiKey(String apiKey) { this.apiKey = apiKey; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    }

    public static class GoogleWeb {
        private String url = "https://translate.googleapis.com";
        private int connectTimeoutMs = 3000;
        private int readTimeoutMs = 8000;

        public String getUrl() { return url; }
        public void setUrl(String url) { this.url = url; }
        public int getConnectTimeoutMs() { return connectTimeoutMs; }
        public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }
        public int getReadTimeoutMs() { return readTimeoutMs; }
        public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
    }
}
