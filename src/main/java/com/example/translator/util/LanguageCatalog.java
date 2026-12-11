package com.example.translator.util;

import java.util.List;

public final class LanguageCatalog {
    private static final List<Option> OPTIONS = List.of(
            new Option("en", "English"),
            new Option("vi", "Vietnamese"),
            new Option("ja", "Japanese"),
            new Option("ko", "Korean"),
            new Option("fr", "French"),
            new Option("de", "German"),
            new Option("es", "Spanish"),
            new Option("zh", "Chinese"));

    private LanguageCatalog() {}

    public static List<Option> all() { return OPTIONS; }

    public static boolean supports(String code) {
        return code != null && OPTIONS.stream().anyMatch(option -> option.code().equalsIgnoreCase(code));
    }

    public record Option(String code, String name) {}
}
