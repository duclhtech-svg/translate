package com.example.translator.util;

import com.example.translator.exception.BusinessException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FileParserTest {
    @Test
    void stripsUnixAndWindowsPathComponentsBeforeStorage() {
        assertEquals("notes.txt", FileParser.safeFilename("../../private/notes.txt"));
        assertEquals("report.pdf", FileParser.safeFilename("C:\\private\\report.pdf"));
    }

    @Test
    void acceptsTxtExtensionCaseInsensitively() {
        assertDoesNotThrow(() -> FileParser.requireSupported("notes.txt"));
        assertDoesNotThrow(() -> FileParser.requireSupported("NOTES.TXT"));
    }

    @Test
    void rejectsUnsupportedExtension() {
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("payload.exe"));
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("contract.docx"));
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("scan.pdf"));
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("no-extension"));
    }
}
