package cn.scut.shop;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SalesService {
    public record ProductForm(String name, String category, String specification, String description,
                              BigDecimal price, Integer stock) {
        static ProductForm from(Product product) {
            return new ProductForm(product.name(), product.category(), product.specification(),
                    product.description(), product.price(), product.stock());
        }
    }

    public record Totals(long orders, BigDecimal revenue) {}
    public record Daily(LocalDate day, long orders, BigDecimal revenue) {}
    public record ProductSales(String productName, long units, BigDecimal revenue) {}
    public record Activity(String eventType, String detail, LocalDateTime createdAt) {
        public String label() {
            return eventType.equals("BROWSE") ? "浏览商品" : "购买";
        }
    }

    private final JdbcClient db;

    public SalesService(JdbcClient db) {
        this.db = db;
    }

    public List<Product> products() {
        return db.sql("SELECT * FROM products ORDER BY active DESC, id").query(Product.class).list();
    }

    public void save(Long id, ProductForm form) {
        String name = required(form.name(), 100, "商品名");
        String specification = required(form.specification(), 120, "规格");
        String description = required(form.description(), 1000, "描述");
        if (!Catalog.CATEGORIES.contains(form.category())) {
            throw new IllegalArgumentException("请选择有效的分类。");
        }
        if (form.price() == null || form.price().signum() <= 0 || form.price().scale() > 2
                || form.price().compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new IllegalArgumentException("请输入有效的价格，最多两位小数。");
        }
        if (form.stock() == null || form.stock() < 0 || form.stock() > 1000000) {
            throw new IllegalArgumentException("库存须在 0 到 1,000,000 之间。");
        }
        if (id == null) {
            db.sql("INSERT INTO products (name, category, specification, description, price, stock) VALUES (?, ?, ?, ?, ?, ?)")
                    .params(name, form.category(), specification, description, form.price(), form.stock()).update();
        } else {
            int changed = db.sql("""
                    UPDATE products SET name = ?, category = ?, specification = ?, description = ?, price = ?, stock = ?
                    WHERE id = ?
                    """).params(name, form.category(), specification, description, form.price(), form.stock(), id).update();
            verifyFound(changed, "商品不存在。");
        }
    }

    public void setActive(long id, boolean active) {
        // Hide discontinued items while preserving the product references in historical orders.
        verifyFound(db.sql("UPDATE products SET active = ? WHERE id = ?").params(active, id).update(), "商品不存在。");
    }

    public Totals totals(LocalDateTime start, LocalDateTime end) {
        return db.sql("""
                SELECT COUNT(*) AS orders, COALESCE(SUM(total), 0.00) AS revenue
                FROM shop_orders WHERE paid_at >= ? AND paid_at < ?
                """).params(start, end).query(Totals.class).single();
    }

    public List<Daily> daily(LocalDateTime start, LocalDateTime end) {
        return db.sql("""
                SELECT DATE(paid_at) AS day, COUNT(*) AS orders, SUM(total) AS revenue
                FROM shop_orders WHERE paid_at >= ? AND paid_at < ?
                GROUP BY DATE(paid_at) ORDER BY day DESC
                """).params(start, end).query(Daily.class).list();
    }

    public List<ProductSales> productSales(LocalDateTime start, LocalDateTime end) {
        return db.sql("""
                SELECT i.product_name, SUM(i.quantity) AS units, SUM(i.unit_price * i.quantity) AS revenue
                FROM order_items i JOIN shop_orders o ON o.id = i.order_id
                WHERE o.paid_at >= ? AND o.paid_at < ?
                GROUP BY i.product_id, i.product_name ORDER BY units DESC, i.product_name
                """).params(start, end).query(ProductSales.class).list();
    }

    public Account customer(long id) {
        return db.sql("SELECT id, username, email, role, enabled, created_at FROM accounts WHERE id = ? AND role = 'CUSTOMER'")
                .param(id).query(Account.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "顾客不存在。"));
    }

    public List<Activity> activity(long id) {
        return db.sql("""
                SELECT event_type, detail, created_at FROM activity_log WHERE account_id = ?
                ORDER BY created_at DESC, id DESC LIMIT 100
                """).param(id).query(Activity.class).list();
    }

    private static String required(String field, int max, String label) {
        if (field == null || field.isBlank() || field.strip().length() > max) {
            throw new IllegalArgumentException(label + "不能为空，且不能超过 " + max + " 个字符。");
        }
        return field.strip();
    }

    private static void verifyFound(int changed, String message) {
        if (changed != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, message);
        }
    }
}
