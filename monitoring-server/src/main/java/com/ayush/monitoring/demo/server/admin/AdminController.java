package com.ayush.monitoring.demo.server.admin;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Pages for managing users and namespaces. SecurityConfig only lets the service account in. */
@Controller
@RequestMapping("/dashboard/admin")
@RequiredArgsConstructor
public class AdminController {

    private static final int MAX_NAME_LENGTH = 100;

    private final UserRepository users;
    private final NamespaceRepository namespaces;
    private final PasswordEncoder passwords;

    @GetMapping("/users")
    public String getUsers(Model model) {
        model.addAttribute("users", users.findAll());
        return "admin-users";
    }

    @PostMapping("/users")
    public String createUser(@RequestParam("name") String name, @RequestParam("email") String email, Model model) {
        String userName = validName(name);
        String userEmail = email.strip();
        if (!Emails.isValid(userEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid email");
        }
        String password = PasswordGenerator.generate();
        if (users.create(userName, userEmail, passwords.encode(password))) {
            addPassword(model, userEmail, password);
        } else {
            model.addAttribute("problem", "There is already a user with the email " + userEmail + ".");
        }
        return getUsers(model);
    }

    @PostMapping("/users/{id}/password")
    public String resetPassword(@PathVariable("id") long id, Model model) {
        String password = PasswordGenerator.generate();
        String email = users.changePassword(id, passwords.encode(password)).orElseThrow(AdminController::notFound);
        addPassword(model, email, password);
        return getUsers(model);
    }

    @PostMapping("/users/{id}/delete")
    public String deleteUser(@PathVariable("id") long id) {
        if (!users.delete(id)) {
            throw notFound();
        }
        return "redirect:/dashboard/admin/users";
    }

    @GetMapping("/namespaces")
    public String getNamespaces(Model model) {
        model.addAttribute("namespaces", namespaces.findAll());
        return "admin-namespaces";
    }

    @PostMapping("/namespaces")
    public String createNamespace(@RequestParam("name") String name, Model model) {
        String namespace = validName(name);
        if (!namespaces.create(namespace)) {
            model.addAttribute("problem", "There is already a namespace called " + namespace + ".");
            return getNamespaces(model);
        }
        return "redirect:/dashboard/admin/namespaces";
    }

    @GetMapping("/namespaces/{id}")
    public String getNamespace(@PathVariable("id") long id, Model model) {
        List<MemberView> members = namespaces.findMembers(id);
        Set<Long> memberIds = members.stream().map(MemberView::userId).collect(Collectors.toSet());
        model.addAttribute("namespace", namespaces.find(id).orElseThrow(AdminController::notFound));
        model.addAttribute("members", members);
        model.addAttribute("others", users.findAll().stream().filter(u -> !memberIds.contains(u.id())).toList());
        model.addAttribute("roles", Role.values());
        return "admin-namespace";
    }

    @PostMapping("/namespaces/{id}/delete")
    public String deleteNamespace(@PathVariable("id") long id) {
        if (!namespaces.delete(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the namespace still has services");
        }
        return "redirect:/dashboard/admin/namespaces";
    }

    /** Adds a member or changes their role. */
    @PostMapping("/namespaces/{id}/members")
    public String saveMember(@PathVariable("id") long id,
                             @RequestParam("userId") long userId,
                             @RequestParam("role") Role role) {
        namespaces.saveMember(id, userId, role);
        return "redirect:/dashboard/admin/namespaces/{id}";
    }

    @PostMapping("/namespaces/{id}/members/{userId}/remove")
    public String removeMember(@PathVariable("id") long id, @PathVariable("userId") long userId) {
        namespaces.removeMember(id, userId);
        return "redirect:/dashboard/admin/namespaces/" + id;
    }

    /** Shown without a redirect, since passing it on to the next page would save it in the session table. */
    private static void addPassword(Model model, String email, String password) {
        model.addAttribute("passwordEmail", email);
        model.addAttribute("newPassword", password);
    }

    private static String validName(String name) {
        String stripped = name.strip();
        if (stripped.isEmpty() || stripped.length() > MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must be 1-100 characters");
        }
        return stripped;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
