-- ============================================================
-- 用户表与演示账号（console_2）
-- 说明：sql/ 下的脚本只在 MySQL 数据卷首次创建时执行，顺序按文件名字典序
--       （console_1.sql = 传感器表 → console_2.sql = 用户表）
-- 演示账号（密码均为 BCrypt 哈希，明文仅用于本地开发）：
--   admin    / admin123    ADMIN     管理员
--   operator / operator123 OPERATOR  操作员
--   user     / user123     USER      普通用户
-- ============================================================
use greenhouse;

-- 防止客户端字符集不是 utf8mb4（如 docker exec 默认 latin1）时中文被双重编码成乱码
SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS sys_user (
    id          BIGINT PRIMARY KEY AUTO_INCREMENT,
    username    VARCHAR(50)  NOT NULL UNIQUE,
    password    VARCHAR(255) NOT NULL,
    nickname    VARCHAR(50),
    role        VARCHAR(30)  NOT NULL DEFAULT 'USER',
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    create_time DATETIME     DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 幂等写入：已存在的用户名只更新昵称/密码/角色/启用状态，方便重复执行
INSERT INTO sys_user (username, password, nickname, role, enabled) VALUES
('admin',    '$2a$10$FgGCvcAbv4YECmcx2Ayts.XyEBM87xFL35gA2OwgCXsLTAYHXmQly', '系统管理员', 'ADMIN',    TRUE),
('operator', '$2a$10$0j7Xnlefm.slAqef0L5slOTJmPm268qHSo.3MI.Eg6zk5CgDhblnu', '温室操作员', 'OPERATOR', TRUE),
('user',     '$2a$10$7BR5GpOaHUApORqo1vtI..Ybo.0UQPCDw0KBy2hD/D8BXjzUnT4ey', '普通用户',   'USER',     TRUE)
ON DUPLICATE KEY UPDATE
    password = VALUES(password),
    nickname = VALUES(nickname),
    role     = VALUES(role),
    enabled  = VALUES(enabled);
