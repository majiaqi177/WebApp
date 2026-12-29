package cn.scut.shop;

import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {
    public record Line(long productId, String name, BigDecimal price, int stock, boolean active, int quantity) {
        public BigDecimal subtotal() {
            return price.multiply(BigDecimal.valueOf(quantity));
        }
    }

    private final JdbcClient db;
    private final Catalog catalog;

    public CartService(JdbcClient db, Catalog catalog) {
        this.db = db;
        this.catalog = catalog;
    }

    public List<Line> lines(long accountId) {
        return db.sql("""
                SELECT p.id AS product_id, p.name, p.price, p.stock, p.active, c.quantity
                FROM cart_items c JOIN products p ON p.id = c.product_id
                WHERE c.account_id = ? ORDER BY p.id
                """).param(accountId).query(Line.class).list();
    }

    public BigDecimal total(List<Line> lines) {
        return lines.stream().map(Line::subtotal).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
    }

    @Transactional
    public void update(long accountId, long productId, int quantity, boolean increment) {
        lockAccount(accountId);
        if (quantity == 0 && !increment) {
            db.sql("DELETE FROM cart_items WHERE account_id = ? AND product_id = ?")
                    .params(accountId, productId).update();
            return;
        }
        if (quantity < 1 || quantity > 999) {
            throw new IllegalArgumentException("数量须在 1 到 999 之间。");
        }
        Product product = catalog.find(productId).filter(Product::active)
                .orElseThrow(() -> new IllegalArgumentException("这件商品已下架。"));
        int existing = increment ? db.sql("SELECT quantity FROM cart_items WHERE account_id = ? AND product_id = ?")
                .params(accountId, productId).query(Integer.class).optional().orElse(0) : 0;
        int updated = existing + quantity;
        if (updated > 999 || updated > product.stock()) {
            throw new IllegalArgumentException("所选数量超过可购买库存。");
        }
        db.sql("""
                INSERT INTO cart_items (account_id, product_id, quantity) VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE quantity = ?
                """).params(accountId, productId, updated, updated).update();
    }

    void lockAccount(long accountId) {
        db.sql("SELECT id FROM accounts WHERE id = ? FOR UPDATE").param(accountId).query(Long.class).single();
    }
}
