package com.cinematch.web;

import com.cinematch.domain.AppUser;
import com.cinematch.service.CurrentUserService;
import com.cinematch.service.HomeFeed;
import com.cinematch.service.HomeFeedService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.util.Optional;

@Controller
public class HomeController {

    private final CurrentUserService currentUser;
    private final HomeFeedService homeFeed;

    public HomeController(CurrentUserService currentUser, HomeFeedService homeFeed) {
        this.currentUser = currentUser;
        this.homeFeed = homeFeed;
    }

    @GetMapping("/")
    public String home(Model model) {
        Optional<AppUser> user = currentUser.current();
        if (user.isPresent() && !user.get().isOnboarded()) {
            return "redirect:/onboarding";
        }
        HomeFeed feed = user.map(homeFeed::forUser).orElseGet(homeFeed::forVisitor);
        model.addAttribute("feed", feed);
        return "index";
    }
}
