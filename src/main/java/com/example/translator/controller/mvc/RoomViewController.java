package com.example.translator.controller.mvc;

import com.example.translator.controller.api.CurrentUserResolver;
import com.example.translator.service.ChatService;
import com.example.translator.util.LanguageCatalog;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import java.util.UUID;

@Controller
public class RoomViewController {
    private final ChatService chat;
    private final CurrentUserResolver currentUser;
    public RoomViewController(ChatService chat, CurrentUserResolver currentUser) {
        this.chat = chat;
        this.currentUser = currentUser;
    }

    @GetMapping("/rooms/{roomId}")
    public String room(@PathVariable UUID roomId, Authentication authentication, Model model) {
        var user = currentUser.get(authentication);
        var room = chat.getMemberRoom(roomId, user);
        model.addAttribute("room", room);
        model.addAttribute("user", user);
        model.addAttribute("messages", chat.recentMessages(roomId, user));
        model.addAttribute("languages", LanguageCatalog.all());
        model.addAttribute("ownLanguage", room.getLanguageForMember(user.getId()));
        model.addAttribute("otherLanguage", room.getOtherLanguageForMember(user.getId()));
        model.addAttribute("activePage", "rooms");
        model.addAttribute("hideSiteHeader", true);
        return "room/index";
    }
}
