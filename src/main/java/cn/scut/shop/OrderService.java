package cn.scut.shop;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OrderService {
    public record Order(long id, String orderNumber, long accountId, String customer, String recipientEmail,
                        OrderStatus status, BigDecimal total, LocalDateTime createdAt, LocalDateTime paidAt,
                        LocalDateTime shippedAt, LocalDateTime completedAt) {}
    public record Item(long productId, String productName, int quantity, BigDecimal unitPrice) {
        public BigDecimal subtotal() {
            return unitPrice.multiply(BigDecimal.valueOf(quantity));
        }
    }
    public record Mail(String recipient, String subject, String body, LocalDateTime createdAt) {}

    private static final String ORDER_QUERY = """
            SELECT o.id, o.order_number, o.account_id, a.username AS customer, o.recipient_email,
                   o.status, o.total, o.created_at, o.paid_at, o.shipped_at, o.completed_at
            FROM shop_orders o JOIN accounts a ON a.id = o.account_id
            """;
    private final JdbcClient db;
    private final CartService cart;

    public OrderService(JdbcClient db, CartService cart) {
        this.db = db;
        this.cart = cart;
    }

    public List<Order> forCustomer(long accountId) {
        return db.sql(ORDER_QUERY + " WHERE o.account_id = ? ORDER BY o.id DESC")
                .param(accountId).query(Order.class).list();
    }

    public List<Order> allOrders() {
        return db.sql(ORDER_QUERY + " ORDER BY o.id DESC").query(Order.class).list();
    }

    public Order find(String number, Long owner) {
        var query = owner == null
                ? db.sql(ORDER_QUERY + " WHERE o.order_number = ?").param(number)
                : db.sql(ORDER_QUERY + " WHERE o.order_number = ? AND o.account_id = ?").params(number, owner);
        return query.query(Order.class).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "订单不存在。"));
    }

    public List<Item> items(long orderId) {
        return db.sql("SELECT product_id, product_name, quantity, unit_price FROM order_items WHERE order_id = ? ORDER BY product_id")
                .param(orderId).query(Item.class).list();
    }

    public List<Mail> mail(long orderId) {
        return db.sql("SELECT recipient, subject, body, created_at FROM mail_log WHERE order_id = ?")
                .param(orderId).query(Mail.class).list();
    }

    @Transactional
    public String checkout(Account account) {
        cart.lockAccount(account.id());
        List<CartService.Line> lines = cart.lines(account.id());
        if (lines.isEmpty()) {
            throw new IllegalArgumentException("购物车为空。");
        }
        for (CartService.Line line : lines) {
            if (!line.active() || line.stock() < line.quantity()) {
                throw new IllegalArgumentException(line.name() + " 库存不足或已下架，请调整购物车。");
            }
        }
        String number = UUID.randomUUID().toString();
        db.sql("""
                INSERT INTO shop_orders (order_number, account_id, recipient_email, status, total)
                VALUES (?, ?, ?, 'PENDING_PAYMENT', ?)
                """).params(number, account.id(), account.email(), cart.total(lines)).update();
        long orderId = db.sql("SELECT id FROM shop_orders WHERE order_number = ?")
                .param(number).query(Long.class).single();
        for (CartService.Line line : lines) {
            db.sql("""
                    INSERT INTO order_items (order_id, product_id, product_name, quantity, unit_price)
                    VALUES (?, ?, ?, ?, ?)
                    """).params(orderId, line.productId(), line.name(), line.quantity(), line.price()).update();
        }
        db.sql("DELETE FROM cart_items WHERE account_id = ?").param(account.id()).update();
        return number;
    }

    @Transactional
    public void pay(String number, long accountId) {
        Order order = find(number, accountId);
        // Claim the state transition before touching stock. The transaction rolls it back if any item is unavailable.
        int claimed = db.sql("""
                UPDATE shop_orders SET status = 'PAID', paid_at = CURRENT_TIMESTAMP
                WHERE id = ? AND status = 'PENDING_PAYMENT'
                """).param(order.id()).update();
        if (claimed == 0) {
            return;
        }
        // Read items in product ID order so concurrent payments lock stock rows consistently.
        for (Item item : items(order.id())) {
            int changed = db.sql("UPDATE products SET stock = stock - ? WHERE id = ? AND active = TRUE AND stock >= ?")
                    .params(item.quantity(), item.productId(), item.quantity()).update();
            if (changed != 1) {
                throw new IllegalArgumentException(item.productName() + " 库存不足或已下架，模拟付款未完成。");
            }
        }
        db.sql("INSERT INTO activity_log (account_id, event_type, detail) VALUES (?, 'PURCHASE', ?)")
                .params(accountId, "订单 " + number).update();
    }

    @Transactional
    public void ship(String number) {
        Order order = find(number, null);
        int changed = db.sql("UPDATE shop_orders SET status = 'SHIPPED', shipped_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'PAID'")
                .param(order.id()).update();
        if (changed == 0) {
            if (order.status() == OrderStatus.PENDING_PAYMENT) {
                throw new IllegalArgumentException("订单付款后才能发货。");
            }
            return;
        }
        db.sql("INSERT INTO mail_log (order_id, recipient, subject, body) VALUES (?, ?, ?, ?)")
                .params(order.id(), order.recipientEmail(), "华工文具店发货确认",
                        "你的订单 " + number + " 已发货。收到商品后，请在订单详情页确认收货。").update();
    }

    @Transactional
    public void receive(String number, long accountId) {
        Order order = find(number, accountId);
        int changed = db.sql("""
                UPDATE shop_orders SET status = 'COMPLETED', completed_at = CURRENT_TIMESTAMP
                WHERE id = ? AND status = 'SHIPPED'
                """).param(order.id()).update();
        if (changed == 0 && (order.status() == OrderStatus.PENDING_PAYMENT || order.status() == OrderStatus.PAID)) {
            throw new IllegalArgumentException("订单发货后才能确认收货。");
        }
    }
}
