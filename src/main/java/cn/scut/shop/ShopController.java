package cn.scut.shop;

import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
public class ShopController {
    private final Catalog catalog;
    private final AccountService accounts;
    private final JdbcClient db;

    public ShopController(Catalog catalog, AccountService accounts, JdbcClient db) {
        this.catalog = catalog;
        this.accounts = accounts;
        this.db = db;
    }

    @GetMapping("/")
    String home(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "") String category,
                Model model) {
        model.addAttribute("q", q.strip());
        model.addAttribute("category", category);
        model.addAttribute("categories", Catalog.CATEGORIES);
        model.addAttribute("products", catalog.browse(q.strip(), category));
        return "home";
    }

    @GetMapping("/products/{id}")
    String product(@PathVariable long id, Principal principal, Model model) {
        Product product = catalog.find(id).filter(Product::active)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (principal != null) {
            accounts.find(principal.getName()).filter(account -> account.role().equals("CUSTOMER")).ifPresent(account ->
                    db.sql("INSERT INTO activity_log (account_id, event_type, detail) VALUES (?, 'BROWSE', ?)")
                            .params(account.id(), product.name()).update());
        }
        model.addAttribute("product", product);
        return "product";
    }

    @GetMapping("/login")
    String login() {
        return "login";
    }

    @GetMapping("/register")
    String register() {
        return "register";
    }

    @PostMapping("/register")
    String register(@RequestParam String username, @RequestParam String email, @RequestParam String password,
                    Model model) {
        try {
            accounts.register(username.strip(), email.strip(), password);
            return "redirect:/login?registered";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            model.addAttribute("username", username);
            model.addAttribute("email", email);
            return "register";
        }
    }
}
