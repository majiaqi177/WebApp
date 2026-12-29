package cn.scut.shop;

import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AccountService {
    private static final String FIELDS = "id, username, email, role, enabled, created_at";
    private final JdbcClient db;
    private final PasswordEncoder passwords;

    public AccountService(JdbcClient db, PasswordEncoder passwords) {
        this.db = db;
        this.passwords = passwords;
    }

    public Optional<Account> find(String username) {
        return db.sql("SELECT " + FIELDS + " FROM accounts WHERE username = ?")
                .param(username).query(Account.class).optional();
    }

    public List<Account> customers() {
        return db.sql("SELECT " + FIELDS + " FROM accounts WHERE role = 'CUSTOMER' ORDER BY id DESC")
                .query(Account.class).list();
    }

    public boolean setCustomerEnabled(long id, boolean enabled) {
        return db.sql("UPDATE accounts SET enabled = ? WHERE id = ? AND role = 'CUSTOMER'")
                .params(enabled, id).update() == 1;
    }

    public void register(String username, String email, String password) {
        if (!username.matches("[a-zA-Z0-9_]{3,30}")) {
            throw new IllegalArgumentException("用户名须为 3–30 位字母、数字或下划线。");
        }
        if (email.length() > 254 || !email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("请输入有效的电子邮箱。");
        }
        if (password.length() < 8 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("密码至少 8 个字符，最多 72 字节。");
        }
        try {
            create(username, email, password, "CUSTOMER");
        } catch (DuplicateKeyException ex) {
            throw new IllegalArgumentException("这个用户名已被使用。");
        }
    }

    public void createDemo(String username, String password, String role) {
        if (username.isBlank() && password.isBlank()) {
            return;
        }
        if (!username.matches("[a-zA-Z0-9_]{3,30}") || password.length() < 12
                || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("Demo account requires a valid username and a 12–72 byte password.");
        }
        if (find(username).isEmpty()) {
            create(username, username + "@example.test", password, role);
        } else if (!find(username).orElseThrow().role().equals(role)) {
            throw new IllegalStateException("Demo account name is assigned to another role.");
        }
    }

    private void create(String username, String email, String password, String role) {
        db.sql("INSERT INTO accounts (username, email, password_hash, role) VALUES (?, ?, ?, ?)")
                .params(username, email, passwords.encode(password), role).update();
    }
}
