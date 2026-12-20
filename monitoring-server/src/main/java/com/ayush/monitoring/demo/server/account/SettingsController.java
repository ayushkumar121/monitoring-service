package com.ayush.monitoring.demo.server.account;

import com.ayush.monitoring.demo.server.utils.PasswordRules;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;

/** The logged-in user's own settings. */
@Controller
@RequestMapping("/dashboard/settings")
@RequiredArgsConstructor
public class SettingsController {

    private final PasswordRepository users;
    private final PasswordEncoder passwords;

    @GetMapping
    public String getPage(@RequestParam(name = "saved", required = false) String saved, Principal principal, Model model) {
        model.addAttribute("saved", saved != null);
        return showPage(principal, model);
    }

    /** Not for the service account, whose password is an environment variable. */
    @PostMapping
    public String changePassword(@RequestParam("current") String current,
                         @RequestParam("password") String password,
                         @RequestParam("repeated") String repeated,
                         Principal principal,
                         HttpSession session,
                         Model model) {
        if (Boolean.TRUE.equals(model.getAttribute("serviceAccount"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String problem = findProblem(principal.getName(), current, password, repeated);
        if (problem != null) {
            model.addAttribute("problem", problem);
            return showPage(principal, model);
        }
        users.change(principal.getName(), passwords.encode(password), session.getId());
        return "redirect:/dashboard/settings?saved";
    }

    private String findProblem(String email, String current, String password, String repeated) {
        if (!passwords.matches(current, users.findHash(email))) {
            return "The current password is wrong.";
        }
        if (!PasswordRules.isValid(password)) {
            return "The new password must be %d-%d characters.".formatted(PasswordRules.MIN_LENGTH, PasswordRules.MAX_BYTES);
        }
        if (!password.equals(repeated)) {
            return "The new passwords don't match.";
        }
        return password.equals(current) ? "The new password must be different from the current one." : null;
    }

    private static String showPage(Principal principal, Model model) {
        model.addAttribute("email", principal.getName());
        model.addAttribute("minLength", PasswordRules.MIN_LENGTH);
        return "settings";
    }
}
