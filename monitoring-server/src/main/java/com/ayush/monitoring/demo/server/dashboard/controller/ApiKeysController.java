package com.ayush.monitoring.demo.server.dashboard.controller;

import com.ayush.monitoring.demo.server.dashboard.repository.ApiKeyRepository;
import com.ayush.monitoring.demo.server.utils.CryptoUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.security.Principal;
import java.security.SecureRandom;
import java.util.HexFormat;

@Controller
@RequestMapping("/dashboard/api-keys")
@RequiredArgsConstructor
public class ApiKeysController {

    private static final int MAX_NAME_LENGTH = 100;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ApiKeyRepository apiKeys;

    @GetMapping
    public String list(Principal principal, Model model) {
        model.addAttribute("namespaces", apiKeys.findNamespacesAdministeredBy(principal.getName()));
        model.addAttribute("keys", apiKeys.findAllForAdmin(principal.getName()));
        return "api-keys";
    }

    @PostMapping
    public String create(@RequestParam("namespaceId") long namespaceId,
                         @RequestParam("name") String name,
                         Principal principal,
                         RedirectAttributes redirect) {
        String keyName = name.strip();
        if (keyName.isEmpty() || keyName.length() > MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name must be 1-100 characters");
        }

        String key = generateKey();
        if (!apiKeys.create(principal.getName(), namespaceId, keyName, CryptoUtils.sha256(key))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        // Flash attributes survive one redirect only, so the key is shown exactly once.
        redirect.addFlashAttribute("newKey", key);
        return "redirect:/dashboard/api-keys";
    }

    @PostMapping("/{id}/revoke")
    public String revoke(@PathVariable("id") long id, Principal principal) {
        if (!apiKeys.revoke(principal.getName(), id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "redirect:/dashboard/api-keys";
    }

    private static String generateKey() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "mon_" + HexFormat.of().formatHex(bytes);
    }
}
