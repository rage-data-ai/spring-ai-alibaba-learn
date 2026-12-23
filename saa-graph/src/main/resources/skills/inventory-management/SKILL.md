---
name: inventory-management
description: 库存域表结构与口径：商品、仓库、现存量、补货点。写库存 SQL 前先读本技能。
---

# 库存管理

## 表

### products
- product_id, product_name, reorder_point, discontinued

### inventory
- product_id, warehouse_id, quantity_on_hand

## 口径

- 需补货：各仓 `quantity_on_hand` 合计 `<= products.reorder_point`
- 默认排除 `discontinued = true`

## 示例

```sql
SELECT p.product_id, p.product_name, p.reorder_point,
       SUM(i.quantity_on_hand) AS total_stock
FROM products p
JOIN inventory i ON p.product_id = i.product_id
WHERE p.discontinued = false
GROUP BY p.product_id, p.product_name, p.reorder_point
HAVING SUM(i.quantity_on_hand) <= p.reorder_point;
```
