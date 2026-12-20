package com.ayush.monitoring.demo.server.account;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;

/** Shows the login page. Spring Security handles the form itself. */
@Controller
public class LoginController {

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
