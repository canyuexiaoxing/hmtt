-- 仅用于本地开发和接口联调，禁止在生产环境执行。
-- 审核员登录账号：13900002002
-- 审核员登录密码：hmtt123456
INSERT INTO user_account (
    id,
    phone,
    password_hash,
    nickname,
    status,
    role,
    deleted
) VALUES (
    2000000000000000002,
    '13900002002',
    '$2a$10$kPT/siaLN1v1fH2JyVhvd.1ptOyJ/cEE3KOsjGzCyFKFJ1YQGYfCm',
    '本地审核员',
    1,
    'AUDITOR',
    0
)
ON DUPLICATE KEY UPDATE
    password_hash = '$2a$10$kPT/siaLN1v1fH2JyVhvd.1ptOyJ/cEE3KOsjGzCyFKFJ1YQGYfCm',
    nickname = '本地审核员',
    status = 1,
    role = 'AUDITOR',
    deleted = 0;
