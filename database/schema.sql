-- Храним даты в формате ISO, чтобы фильтровать и сортировать меню обычными запросами SQLite.
CREATE TABLE IF NOT EXISTS menu (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    date TEXT NOT NULL CHECK (
        date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'
        AND substr(date, 1, 4) <> '0000'
        AND date = coalesce(date(date, '+0 days'), '')
    ),
    category TEXT NOT NULL CHECK (
        category IN ('Brokastis', 'Zupa', 'Pamatēdiens', 'Deserts', 'Dzēriens')
    ),
    dish_name TEXT NOT NULL CHECK (length(trim(dish_name)) BETWEEN 1 AND 150),
    allergens TEXT NOT NULL DEFAULT '' CHECK (length(allergens) <= 250),
    is_demo INTEGER NOT NULL DEFAULT 0 CHECK (is_demo IN (0, 1)),
    UNIQUE (date, category, dish_name)
);

-- Фотографии хранятся отдельно, чтобы выдача списка блюд не загружала данные изображений.
CREATE TABLE IF NOT EXISTS menu_photos (
    dish_id INTEGER PRIMARY KEY REFERENCES menu(id) ON DELETE CASCADE,
    content_type TEXT NOT NULL CHECK (content_type IN ('image/jpeg', 'image/png')),
    image_data BLOB NOT NULL CHECK (length(image_data) > 0)
);

-- Вместо пароля сохраняется только его хеш, который создаёт Java-приложение.
CREATE TABLE IF NOT EXISTS admins (
    id INTEGER PRIMARY KEY,
    username TEXT NOT NULL UNIQUE,
    password_hash TEXT NOT NULL
);

-- Метка инициализации предотвращает повторную загрузку уже удалённых демоданных.
CREATE TABLE IF NOT EXISTS app_metadata (
    key TEXT NOT NULL PRIMARY KEY,
    value TEXT NOT NULL
);
