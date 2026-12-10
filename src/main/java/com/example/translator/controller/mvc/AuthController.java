package com.example.translator.controller.mvc;

import com.example.translator.dto.RegisterRequest;
import com.example.translator.exception.BusinessException;
import com.example.translator.service.UserAccountService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class AuthController {
    private final UserAccountService accounts;
    public AuthController(UserAccountService accounts) { this.accounts = accounts; }

    @GetMapping("/login")
    public String login() { return "auth/login"; }

    @GetMapping("/register")
    public String registerForm(Model model) {
        model.addAttribute("request", new RegisterRequest("", "", ""));
        return "auth/register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("request") RegisterRequest request,
                           BindingResult errors, Model model) {
        if (errors.hasErrors()) return "auth/register";
        try {
            accounts.register(request);
            return "redirect:/login?registered";
        } catch (BusinessException exception) {
            model.addAttribute("registrationError", exception.getMessage());
            return "auth/register";
        }
    }
}
