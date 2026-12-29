package cn.scut.shop;

import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/sales")
public class SalesController {
    private final SalesService sales;
    private final AccountService accounts;
    private final Catalog catalog;
    private final OrderService orders;

    public SalesController(SalesService sales, AccountService accounts, Catalog catalog, OrderService orders) {
        this.sales = sales;
        this.accounts = accounts;
        this.catalog = catalog;
        this.orders = orders;
    }

    @GetMapping({"", "/reports"})
    String reports(@RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to, Model model) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Shanghai"));
        LocalDate last = to == null ? today : to;
        LocalDate first = from == null ? last.minusDays(29) : from;
        model.addAttribute("from", first);
        model.addAttribute("to", last);
        if (last.isBefore(first) || last.isAfter(today) || first.isBefore(last.minusDays(365))) {
            model.addAttribute("error", "请选不晚于今天、跨度不超过 366 天的日期范围。");
            return "sales/reports";
        }
        var start = first.atStartOfDay();
        var end = last.plusDays(1).atStartOfDay();
        model.addAttribute("totals", sales.totals(start, end));
        model.addAttribute("daily", sales.daily(start, end));
        model.addAttribute("productSales", sales.productSales(start, end));
        return "sales/reports";
    }

    @GetMapping("/products")
    String products(Model model) {
        model.addAttribute("products", sales.products());
        return "sales/products";
    }

    @GetMapping("/products/new")
    String newProduct(Model model) {
        return productForm(null, new SalesService.ProductForm("", Catalog.CATEGORIES.getFirst(), "", "", null, null), model);
    }

    @GetMapping("/products/{id}/edit")
    String editProduct(@PathVariable long id, Model model) {
        Product product = catalog.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return productForm(id, SalesService.ProductForm.from(product), model);
    }

    @PostMapping({"/products", "/products/{id}"})
    String saveProduct(@PathVariable(required = false) Long id, @ModelAttribute SalesService.ProductForm form,
                       Model model, RedirectAttributes feedback) {
        try {
            sales.save(id, form);
            feedback.addFlashAttribute("message", id == null ? "商品已添加。" : "商品已更新。");
            return "redirect:/sales/products";
        } catch (IllegalArgumentException ex) {
            model.addAttribute("error", ex.getMessage());
            return productForm(id, form, model);
        }
    }

    @PostMapping("/products/{id}/availability")
    String productAvailability(@PathVariable long id, @RequestParam boolean active, RedirectAttributes feedback) {
        sales.setActive(id, active);
        feedback.addFlashAttribute("message", active ? "商品已重新上架。" : "商品已从目录移除。");
        return "redirect:/sales/products";
    }

    @GetMapping("/orders")
    String orders(Model model) {
        model.addAttribute("orders", orders.allOrders());
        return "sales/orders";
    }

    @GetMapping("/orders/{number}")
    String order(@PathVariable String number, Model model) {
        var order = orders.find(number, null);
        model.addAttribute("order", order);
        model.addAttribute("items", orders.items(order.id()));
        model.addAttribute("mails", orders.mail(order.id()));
        model.addAttribute("salesView", true);
        return "order";
    }

    @PostMapping("/orders/{number}/ship")
    String ship(@PathVariable String number, RedirectAttributes feedback) {
        try {
            orders.ship(number);
            feedback.addFlashAttribute("message", "已处理发货，可查看发货通知。");
        } catch (IllegalArgumentException ex) {
            feedback.addFlashAttribute("error", ex.getMessage());
        }
        return "redirect:/sales/orders/" + number;
    }

    @GetMapping("/customers")
    String customers(Model model) {
        model.addAttribute("customers", accounts.customers());
        return "sales/customers";
    }

    @GetMapping("/customers/{id}")
    String customer(@PathVariable long id, Model model) {
        model.addAttribute("customer", sales.customer(id));
        model.addAttribute("activity", sales.activity(id));
        return "sales/customer";
    }

    @PostMapping("/customers/{id}/availability")
    String customerAvailability(@PathVariable long id, @RequestParam boolean enabled, RedirectAttributes feedback) {
        if (!accounts.setCustomerEnabled(id, enabled)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        feedback.addFlashAttribute("message", enabled ? "顾客账号已启用。" : "顾客账号已停用。");
        return "redirect:/sales/customers/" + id;
    }

    private String productForm(Long id, SalesService.ProductForm form, Model model) {
        model.addAttribute("productId", id);
        model.addAttribute("form", form);
        model.addAttribute("categories", Catalog.CATEGORIES);
        return "sales/product-form";
    }
}
