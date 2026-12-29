package cn.scut.shop;

import java.security.Principal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
public class PurchaseController {
    private final AccountService accounts;
    private final CartService cart;
    private final OrderService orders;

    public PurchaseController(AccountService accounts, CartService cart, OrderService orders) {
        this.accounts = accounts;
        this.cart = cart;
        this.orders = orders;
    }

    @GetMapping("/cart")
    String cart(Principal principal, Model model) {
        var lines = cart.lines(customer(principal).id());
        model.addAttribute("lines", lines);
        model.addAttribute("total", cart.total(lines));
        return "cart";
    }

    @PostMapping("/cart/items/{productId}")
    String updateCart(@PathVariable long productId, @RequestParam int quantity,
                      @RequestParam(defaultValue = "false") boolean increment,
                      Principal principal, RedirectAttributes feedback) {
        try {
            cart.update(customer(principal).id(), productId, quantity, increment);
            feedback.addFlashAttribute("message", increment ? "已加入购物车。" : "购物车已更新。");
        } catch (IllegalArgumentException ex) {
            feedback.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/cart";
    }

    @PostMapping("/orders")
    String checkout(Principal principal, RedirectAttributes feedback) {
        try {
            return "redirect:/orders/" + orders.checkout(customer(principal));
        } catch (IllegalArgumentException ex) {
            feedback.addFlashAttribute("error", ex.getMessage());
            return "redirect:/cart";
        }
    }

    @GetMapping("/orders")
    String orders(Principal principal, Model model) {
        model.addAttribute("orders", orders.forCustomer(customer(principal).id()));
        return "orders";
    }

    @GetMapping("/orders/{number}")
    String detail(@PathVariable String number, Principal principal, Model model) {
        var order = orders.find(number, customer(principal).id());
        model.addAttribute("order", order);
        model.addAttribute("items", orders.items(order.id()));
        model.addAttribute("mails", orders.mail(order.id()));
        return "order";
    }

    @PostMapping("/orders/{number}/pay")
    String pay(@PathVariable String number, Principal principal, RedirectAttributes feedback) {
        try {
            orders.pay(number, customer(principal).id());
            feedback.addFlashAttribute("message", "模拟付款已处理。");
        } catch (IllegalArgumentException ex) {
            feedback.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/orders/" + number;
    }

    @PostMapping("/orders/{number}/receive")
    String receive(@PathVariable String number, Principal principal, RedirectAttributes feedback) {
        try {
            orders.receive(number, customer(principal).id());
            feedback.addFlashAttribute("message", "收货状态已更新。");
        } catch (IllegalArgumentException ex) {
            feedback.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/orders/" + number;
    }

    private Account customer(Principal principal) {
        return accounts.find(principal.getName()).orElseThrow();
    }
}
