package com.cinematch.web;

import com.cinematch.service.CurrentUserService;
import com.cinematch.service.UserService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

import java.util.Objects;

/** Sign-in page and sign-up form. The actual login POST is handled by Spring Security. */
@Controller
public class AuthController {

    private final CurrentUserService currentUser;
    private final UserService userService;

    public AuthController(CurrentUserService currentUser, UserService userService) {
        this.currentUser = currentUser;
        this.userService = userService;
    }

    @GetMapping("/login")
    public String login() {
        return currentUser.current().isPresent() ? "redirect:/" : "login";
    }

    @GetMapping("/register")
    public String registerForm(Model model) {
        model.addAttribute("form", new RegisterForm());
        return "register";
    }

    @PostMapping("/register")
    public String register(@Valid @ModelAttribute("form") RegisterForm form, BindingResult result) {
        if (!Objects.equals(form.getPassword(), form.getConfirmPassword())) {
            result.rejectValue("confirmPassword", "mismatch", "The passwords do not match");
        }
        if (result.hasErrors()) {
            return "register";
        }
        try {
            userService.register(form.getUsername(), form.getDisplayName(), form.getPassword());
        } catch (UserService.UsernameTakenException e) {
            result.rejectValue("username", "taken", e.getMessage());
            return "register";
        }
        return "redirect:/login?registered";
    }
}
