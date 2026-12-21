package com.ayush.monitoring.server.account;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;

/** The way in: the root address and the login page. Spring Security handles the login form itself. */
@Controller
public class LoginController {

    /** The dashboard sends visitors who aren't logged in on to the login page. */
    @GetMapping("/")
    public String getRoot() {
        return "redirect:/dashboard";
    }

    @GetMapping("/login")
    public String getPage(@RequestParam(name = "error", required = false) String error,
                          @RequestParam(name = "logout", required = false) String logout,
                          Principal principal,
                          Model model) {
        if (principal != null) {
            return "redirect:/dashboard";
        }
        model.addAttribute("failed", error != null);
        model.addAttribute("loggedOut", logout != null);
        return "login";
    }
}
