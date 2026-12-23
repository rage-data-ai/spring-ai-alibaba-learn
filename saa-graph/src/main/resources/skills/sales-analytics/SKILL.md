---
name: sales-analytics
description: 销售域表结构与口径：客户、订单、营收。写销售 SQL 前先读本技能。
---

# 销售分析

## 表

### customers
- customer_id, name, status (active/inactive), customer_tier

### orders
- order_id, customer_id, order_date, status (pending/completed/cancelled), total_amount

## 口径

- 营收只统计 `orders.status = 'completed'`
- 高价值订单：`total_amount > 1000`

## 示例

```sql
SELECT c.customer_id, c.name, SUM(o.total_amount) AS revenue
FROM customers c
JOIN orders o ON c.customer_id = o.customer_id
WHERE o.status = 'completed'
GROUP BY c.customer_id, c.name
ORDER BY revenue DESC
LIMIT 10;
```
