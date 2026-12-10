package com.example.translator.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.chat")
public class ChatProperties {
    private boolean translateByDefault;
    private int recentMessageLimit = 50;
    public boolean isTranslateByDefault() { return translateByDefault; }
    public void setTranslateByDefault(boolean translateByDefault) { this.translateByDefault = translateByDefault; }
    public int getRecentMessageLimit() { return recentMessageLimit; }
    public void setRecentMessageLimit(int recentMessageLimit) { this.recentMessageLimit = recentMessageLimit; }
}
