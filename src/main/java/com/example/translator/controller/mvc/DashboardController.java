package com.example.translator.controller.mvc;

import com.example.translator.controller.api.CurrentUserResolver;
import com.example.translator.service.ChatService;
import com.example.translator.service.TranslationService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class DashboardController {
    private final CurrentUserResolver currentUser;
    private final TranslationService translations;
    private final ChatService chat;

    public DashboardController(CurrentUserResolver currentUser, TranslationService translations, ChatService chat) {
        this.currentUser = currentUser;
        this.translations = translations;
        this.chat = chat;
    }

    @GetMapping("/")
    public String dashboard(Authentication authentication, Model model) {
        var user = currentUser.get(authentication);
        model.addAttribute("user", user);
        model.addAttribute("jobs", translations.findForUser(user));
        model.addAttribute("rooms", chat.listRooms(user));
        return "dashboard/index";
    }
}
