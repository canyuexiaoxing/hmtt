CREATE DATABASE IF NOT EXISTS hmtt_user
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_user_test
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_article
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_article_test
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_media
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS hmtt_media_test
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

CREATE USER IF NOT EXISTS 'hmtt'@'%' IDENTIFIED BY 'hmtt123456';

GRANT ALL PRIVILEGES ON hmtt_user.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_user_test.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_article.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_article_test.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_media.* TO 'hmtt'@'%';
GRANT ALL PRIVILEGES ON hmtt_media_test.* TO 'hmtt'@'%';

FLUSH PRIVILEGES;
