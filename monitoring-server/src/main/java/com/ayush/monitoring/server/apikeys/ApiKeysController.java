package com.ayush.monitoring.server.apikeys;

import com.ayush.monitoring.server.support.CryptoUtils;
import com.ayush.monitoring.server.support.Names;
import com.ayush.monitoring.server.support.Secrets;
import com.ayush.monitoring.server.web.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;

@Controller
@RequestMapping("/dashboard/api-keys")
@RequiredArgsConstructor
public class ApiKeysController {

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
                         Model model) {
        String keyName = Names.valid(name);
        String key = Secrets.apiKey();
        if (!apiKeys.create(principal.getName(), namespaceId, keyName, CryptoUtils.sha256(key))) {
            throw new NotFoundException();
        }

        // No redirect, since passing the key on to the next page would save it in the session table.
        model.addAttribute("newKey", key);
        return list(principal, model);
    }

    @PostMapping("/{id}/revoke")
    public String revoke(@PathVariable("id") long id, Principal principal) {
        if (!apiKeys.revoke(principal.getName(), id)) {
            throw new NotFoundException();
        }
        return "redirect:/dashboard/api-keys";
    }
}
