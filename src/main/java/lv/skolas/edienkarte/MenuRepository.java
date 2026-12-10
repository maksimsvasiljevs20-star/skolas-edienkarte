package lv.skolas.edienkarte;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;

@Repository
public class MenuRepository {
    private static final String COLUMNS = """
            id, date, category, dish_name, allergens, is_demo,
            EXISTS (SELECT 1 FROM menu_photos WHERE dish_id = menu.id) AS has_photo
            """;
    private static final String ORDER = """
             ORDER BY date, CASE category
                 WHEN 'Brokastis' THEN 1
                 WHEN 'Zupa' THEN 2
                 WHEN 'Pamatēdiens' THEN 3
                 WHEN 'Deserts' THEN 4
                 WHEN 'Dzēriens' THEN 5
             END, dish_name, id
            """;

    private final Database database;

    public MenuRepository(Database database) {
        this.database = database;
    }

    public List<Menu> findBetween(LocalDate from, LocalDate to) throws SQLException {
        var sql = "SELECT " + COLUMNS + " FROM menu WHERE date BETWEEN ? AND ?" + ORDER;
        try (var connection = database.open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, from.toString());
            statement.setString(2, to.toString());
            return readAll(statement);
        }
    }

    public List<Menu> findAll() throws SQLException {
        var sql = "SELECT " + COLUMNS + " FROM menu" + ORDER;
        try (var connection = database.open(); var statement = connection.prepareStatement(sql)) {
            return readAll(statement);
        }
    }

    public Menu insert(DishData dish) throws SQLException {
        var sql = """
                INSERT INTO menu (date, category, dish_name, allergens)
                VALUES (?, ?, ?, ?) RETURNING
                """ + COLUMNS;
        return save(sql, dish, null).orElseThrow(() -> new SQLException("Не удалось получить добавленное блюдо"));
    }

    public Optional<Menu> update(long id, DishData dish) throws SQLException {
        var sql = """
                UPDATE menu SET date = ?, category = ?, dish_name = ?, allergens = ?, is_demo = 0
                WHERE id = ? RETURNING
                """ + COLUMNS;
        return save(sql, dish, id);
    }

    public boolean delete(long id) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("DELETE FROM menu WHERE id = ?")) {
            statement.setLong(1, id);
            return statement.executeUpdate() == 1;
        }
    }

    public Optional<DishPhoto> findPhoto(long id) throws SQLException {
        try (var connection = database.open();
             var statement = connection.prepareStatement("SELECT content_type, image_data FROM menu_photos WHERE dish_id = ?")) {
            statement.setLong(1, id);
            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(new DishPhoto(rows.getString(1), rows.getBytes(2))) : Optional.empty();
            }
        }
    }

    public boolean savePhoto(long id, DishPhoto photo) throws SQLException {
        // Запись и проверка существования блюда выполняются в одной команде.
        var sql = """
                INSERT INTO menu_photos (dish_id, content_type, image_data)
                SELECT id, ?, ? FROM menu WHERE id = ?
                ON CONFLICT (dish_id) DO UPDATE SET
                    content_type = excluded.content_type, image_data = excluded.image_data
                """;
        try (var connection = database.open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, photo.contentType());
            statement.setBytes(2, photo.data());
            statement.setLong(3, id);
            return statement.executeUpdate() == 1;
        }
    }

    public boolean deletePhoto(long id) throws SQLException {
        try (var connection = database.open();
             var delete = connection.prepareStatement("DELETE FROM menu_photos WHERE dish_id = ?")) {
            delete.setLong(1, id);
            if (delete.executeUpdate() == 1) {
                return true;
            }
            try (var findDish = connection.prepareStatement("SELECT 1 FROM menu WHERE id = ?")) {
                findDish.setLong(1, id);
                try (var rows = findDish.executeQuery()) {
                    return rows.next();
                }
            }
        }
    }

    private Optional<Menu> save(String sql, DishData dish, Long id) throws SQLException {
        // JDBC передаёт значения отдельно от команды SQL.
        try (var connection = database.open(); var statement = connection.prepareStatement(sql)) {
            statement.setString(1, dish.date().toString());
            statement.setString(2, dish.category());
            statement.setString(3, dish.dishName());
            statement.setString(4, dish.allergens());
            if (id != null) {
                statement.setLong(5, id);
            }
            try (var rows = statement.executeQuery()) {
                return rows.next() ? Optional.of(readMenu(rows)) : Optional.empty();
            }
        }
    }

    private List<Menu> readAll(PreparedStatement statement) throws SQLException {
        var menu = new ArrayList<Menu>();
        try (var rows = statement.executeQuery()) {
            while (rows.next()) {
                menu.add(readMenu(rows));
            }
        }
        return menu;
    }

    private Menu readMenu(ResultSet row) throws SQLException {
        long id = row.getLong("id");
        return new Menu(
                id,
                LocalDate.parse(row.getString("date")),
                row.getString("category"),
                row.getString("dish_name"),
                row.getString("allergens"),
                row.getBoolean("is_demo"),
                row.getBoolean("has_photo") ? "/api/menu/" + id + "/photo" : null
        );
    }

    record DishData(LocalDate date, String category, String dishName, String allergens) {
    }

    record DishPhoto(String contentType, byte[] data) {
    }
}
