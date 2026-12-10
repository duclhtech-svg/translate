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
    void acceptsSupportedExtensionsCaseInsensitively() {
        assertDoesNotThrow(() -> FileParser.requireSupported("contract.DOCX"));
        assertDoesNotThrow(() -> FileParser.requireSupported("scan.PDF"));
        assertDoesNotThrow(() -> FileParser.requireSupported("notes.txt"));
    }

    @Test
    void rejectsUnsupportedExtension() {
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("payload.exe"));
        assertThrows(BusinessException.class, () -> FileParser.requireSupported("no-extension"));
    }
}
