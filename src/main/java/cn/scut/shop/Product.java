package cn.scut.shop;

import java.math.BigDecimal;

public record Product(long id, String name, String category, String specification, String description,
                      BigDecimal price, int stock, boolean active) {}
