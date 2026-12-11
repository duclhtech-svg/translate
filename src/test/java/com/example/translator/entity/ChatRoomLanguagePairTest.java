package com.example.translator.entity;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatRoomLanguagePairTest {
    @Test
    void assignsTheCreatorAndPartnerOppositeRoomLanguages() throws ReflectiveOperationException {
        AppUser creator = user("creator@example.test");
        AppUser partner = user("partner@example.test");
        ChatRoom room = new ChatRoom("Vietnamese and Japanese", creator, "vi", "ja");
        room.addMember(partner);

        assertEquals("vi", room.getLanguageForMember(creator.getId()));
        assertEquals("ja", room.getLanguageForMember(partner.getId()));
        assertEquals("ja", room.getOtherLanguageForMember(creator.getId()));
        assertEquals("vi", room.getOtherLanguageForMember(partner.getId()));
    }

    @Test
    void promotesTheRemainingPartnerAndReversesTheLanguageDirection() throws ReflectiveOperationException {
        AppUser creator = user("creator@example.test");
        AppUser partner = user("partner@example.test");
        ChatRoom room = new ChatRoom("Vietnamese and Japanese", creator, "vi", "ja");
        room.addMember(partner);
        room.removeMember(creator.getId());

        room.promoteAndReverseLanguages(partner);

        assertEquals("ja", room.getLanguageForMember(partner.getId()));
        assertEquals("vi", room.getOtherLanguageForMember(partner.getId()));
        assertEquals("ja", room.getLanguageA());
        assertEquals("vi", room.getLanguageB());
    }

    private AppUser user(String email) throws ReflectiveOperationException {
        AppUser user = new AppUser(email, email, "password-hash");
        Field idField = AppUser.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(user, UUID.nameUUIDFromBytes(email.getBytes(StandardCharsets.UTF_8)));
        return user;
    }
}
