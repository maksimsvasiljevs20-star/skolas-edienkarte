package lv.skolas.edienkarte;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteDataSource;

@Component
public class Database {
    static final ZoneId SCHOOL_ZONE = ZoneId.of("Europe/Riga");

    private final Path path;
    private final SQLiteDataSource source;

    public Database(@Value("${school.menu.db}") String databasePath,
                    @Value("${school.menu.demo}") boolean demoEnabled) throws IOException, SQLException {
        path = Path.of(databasePath).toAbsolutePath().normalize();
        Files.createDirectories(path.getParent());

        var configuration = new SQLiteConfig();
        configuration.setBusyTimeout(5000);
        configuration.enforceForeignKeys(true);
        configuration.setTransactionMode(SQLiteConfig.TransactionMode.IMMEDIATE);
        source = new SQLiteDataSource(configuration);
        source.setUrl("jdbc:sqlite:" + path.toUri());

        initialize(demoEnabled);
    }

    public Connection open() throws SQLException {
        return source.getConnection();
    }

    public Path path() {
        return path;
    }

    private void initialize(boolean demoEnabled) throws SQLException, IOException {
        // Схема и демонстрационные записи создаются одной транзакцией.
        try (var connection = open()) {
            connection.setAutoCommit(false);
            var schema = new EncodedResource(new ClassPathResource("database/schema.sql"), StandardCharsets.UTF_8);
            ScriptUtils.executeSqlScript(connection, schema);

            if (!initializationRecorded(connection)) {
                if (demoEnabled && !containsMenu(connection)) {
                    seedDemo(connection);
                }
                try (var statement = connection.createStatement()) {
                    statement.executeUpdate("""
                            INSERT INTO app_metadata (key, value) VALUES ('demo_initialized', '1')
                            """);
                }
            }
            connection.commit();
        }
    }

    private boolean initializationRecorded(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT 1 FROM app_metadata WHERE key = 'demo_initialized'")) {
            return rows.next();
        }
    }

    private boolean containsMenu(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT 1 FROM menu LIMIT 1")) {
            return rows.next();
        }
    }

    private void seedDemo(Connection connection) throws SQLException, IOException {
        var monday = LocalDate.now(SCHOOL_ZONE).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        var demo = new ClassPathResource("database/demo.sql").getContentAsString(StandardCharsets.UTF_8);
        try (var statement = connection.prepareStatement(demo)) {
            statement.setString(1, monday.toString());
            statement.executeUpdate();
        }
    }
}
