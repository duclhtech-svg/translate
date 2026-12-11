package com.example.translator.controller.mvc;

import com.example.translator.controller.api.CurrentUserResolver;
import com.example.translator.service.ChatService;
import com.example.translator.service.TranslationService;
import com.example.translator.util.LanguageCatalog;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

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
        model.addAttribute("recentJobs", translations.findForUser(user).stream().limit(5).toList());
        model.addAttribute("roomCount", chat.listRooms(user).size());
        model.addAttribute("activePage", "workspace");
        return "dashboard/index";
    }

    @GetMapping("/translate/text")
    public String textTranslation(Authentication authentication, Model model) {
        model.addAttribute("user", currentUser.get(authentication));
        model.addAttribute("activePage", "text");
        return "translation/text-translate";
    }

    @GetMapping("/translate/document")
    public String documentTranslation(Authentication authentication, Model model) {
        var user = currentUser.get(authentication);
        model.addAttribute("user", user);
        model.addAttribute("jobs", translations.findForUser(user));
        model.addAttribute("activePage", "document");
        return "translation/document-translate";
    }

    @GetMapping("/rooms")
    public String chatRooms(Authentication authentication, Model model) {
        var user = currentUser.get(authentication);
        var myRooms = chat.listRooms(user);
        model.addAttribute("user", user);
        model.addAttribute("rooms", myRooms);
        model.addAttribute("discoverRooms", chat.discoverRooms().stream()
                .filter(room -> !room.hasMember(user.getId()) && room.getMembers().size() < 2).toList());
        model.addAttribute("languages", LanguageCatalog.all());
        String defaultLanguageA = LanguageCatalog.supports(user.getPreferredLanguage())
                ? user.getPreferredLanguage() : "vi";
        model.addAttribute("defaultLanguageA", defaultLanguageA);
        model.addAttribute("defaultLanguageB", "ja".equals(defaultLanguageA) ? "vi" : "ja");
        model.addAttribute("activePage", "rooms");
        return "room/chat-rooms";
    }
}
