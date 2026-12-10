package lv.skolas.edienkarte;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AdminAccounts implements UserDetailsService {
    private final Database database;

    public AdminAccounts(Database database, PasswordEncoder encoder,
                         @Value("${school.menu.admin-username}") String username,
                         @Value("${school.menu.admin-password}") String password) throws SQLException {
        this.database = database;
        bootstrap(encoder, username.strip(), password);
    }

    private void bootstrap(PasswordEncoder encoder, String username, String password) throws SQLException {
        if (username.isEmpty() && password.isEmpty()) {
            return;
        }
        if (!username.matches("[A-Za-z0-9._-]{3,48}")) {
            throw new IllegalStateException("SCHOOL_ADMIN_USERNAME должен содержать 3–48 символов A–Z, a–z, 0–9, ._-");
        }
        if (password.codePointCount(0, password.length()) < 12
                || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalStateException("SCHOOL_ADMIN_PASSWORD должен содержать от 12 символов до 72 байт UTF-8");
        }

        // База хранит только хеш. Повторный запуск сохраняет пароль существующей записи.
        try (var connection = database.open();
             var statement = connection.prepareStatement("""
                     INSERT INTO admins (username, password_hash) VALUES (?, ?)
                     ON CONFLICT (username) DO NOTHING
                     """)) {
            statement.setString(1, username);
            statement.setString(2, encoder.encode(password));
            statement.executeUpdate();
        }
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        try (var connection = database.open();
             var statement = connection.prepareStatement("SELECT password_hash FROM admins WHERE username = ?")) {
            statement.setString(1, username);
            try (var rows = statement.executeQuery()) {
                if (rows.next()) {
                    return User.withUsername(username).password(rows.getString("password_hash")).roles("ADMIN").build();
                }
            }
        } catch (SQLException error) {
            throw new InternalAuthenticationServiceException("Не удалось прочитать учётную запись", error);
        }
        throw new UsernameNotFoundException("Lietotājs nav atrasts.");
    }
}
