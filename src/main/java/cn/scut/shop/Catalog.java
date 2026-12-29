package cn.scut.shop;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class Catalog {
    public static final List<String> CATEGORIES = List.of("书写用品", "本册纸品", "文件收纳", "桌面工具");
    private final JdbcClient db;

    public Catalog(JdbcClient db) {
        this.db = db;
    }

    public List<Product> browse(String keyword, String category) {
        String pattern = "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return db.sql("""
                SELECT * FROM products WHERE active = TRUE
                AND (name LIKE ? ESCAPE '!' OR specification LIKE ? ESCAPE '!')
                AND (? = '' OR category = ?) ORDER BY id
                """).params(pattern, pattern, category, category).query(Product.class).list();
    }

    public Optional<Product> find(long id) {
        return db.sql("SELECT * FROM products WHERE id = ?").param(id).query(Product.class).optional();
    }
}
