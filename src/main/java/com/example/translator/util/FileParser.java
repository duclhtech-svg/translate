package com.example.translator.util;

import com.example.translator.exception.BusinessException;
import java.util.Locale;
import java.util.Set;

public final class FileParser {
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("txt", "pdf", "docx", "xlsx");

    private FileParser() {}

    public static String safeFilename(String originalFilename) {
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new BusinessException("Filename is required");
        }
        String normalized = originalFilename.replace('\\', '/');
        String filename = normalized.substring(normalized.lastIndexOf('/') + 1).trim();
        if (filename.isBlank() || filename.equals(".") || filename.equals("..")) {
            throw new BusinessException("Filename is invalid");
        }
        if (filename.length() > 255) throw new BusinessException("Filename must be 255 characters or fewer");
        return filename;
    }

    public static void requireSupported(String filename) {
        int dot = filename.lastIndexOf('.');
        String extension = dot < 0 ? "" : filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (!SUPPORTED_EXTENSIONS.contains(extension)) {
            throw new BusinessException("Only .txt, .pdf, .docx, and .xlsx files are supported");
        }
    }
}
