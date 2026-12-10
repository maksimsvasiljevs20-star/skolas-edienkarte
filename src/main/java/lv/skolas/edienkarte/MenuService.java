package lv.skolas.edienkarte;

import java.sql.SQLException;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.sqlite.SQLiteErrorCode;
import org.sqlite.SQLiteException;

@Service
public class MenuService {
    private static final Pattern DATE_FORMAT = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");
    private static final Set<String> CATEGORIES = Set.of("Brokastis", "Zupa", "Pamatēdiens", "Deserts", "Dzēriens");

    private final MenuRepository repository;

    public MenuService(MenuRepository repository) {
        this.repository = repository;
    }

    public List<Menu> publicMenu(String date, String from, String to) throws SQLException {
        if (from != null || to != null) {
            if (date != null || from == null || to == null) {
                throw badRequest("Norādiet vienu datumu vai perioda sākuma un beigu datumu.");
            }
            var start = parseDate(from);
            var end = parseDate(to);
            long days = ChronoUnit.DAYS.between(start, end);
            if (days < 0 || days > 30) {
                throw badRequest("Izvēlieties periodu līdz 31 dienai pareizā secībā.");
            }
            return repository.findBetween(start, end);
        }

        var day = date == null ? LocalDate.now(Database.SCHOOL_ZONE) : parseDate(date);
        return repository.findBetween(day, day);
    }

    public List<Menu> adminMenu(String date) throws SQLException {
        if (date == null) {
            return repository.findAll();
        }
        var day = parseDate(date);
        return repository.findBetween(day, day);
    }

    public Menu create(DishInput input) throws SQLException {
        var dish = validate(input);
        try {
            return repository.insert(dish);
        } catch (SQLiteException error) {
            throw translateConstraint(error);
        }
    }

    public Menu update(long id, DishInput input) throws SQLException {
        checkId(id);
        var dish = validate(input);
        try {
            return repository.update(id, dish).orElseThrow(this::dishNotFound);
        } catch (SQLiteException error) {
            throw translateConstraint(error);
        }
    }

    public void delete(long id) throws SQLException {
        checkId(id);
        if (!repository.delete(id)) {
            throw dishNotFound();
        }
    }

    private MenuRepository.DishData validate(DishInput input) {
        // Проверка данных повторяется на сервере независимо от интерфейса.
        var date = parseDate(input.date());
        var category = normalize(input.category());
        var name = normalize(input.dishName());
        var allergens = normalize(input.allergens());

        if (!CATEGORIES.contains(category)) {
            throw badRequest("Izvēlieties derīgu ēdiena kategoriju.");
        }
        if (name.isEmpty() || invalidText(name, 150)) {
            throw badRequest("Ēdiena nosaukumam jābūt vienā rindā un 1–150 rakstzīmju garam.");
        }
        if (invalidText(allergens, 250)) {
            throw badRequest("Informācija par alergēniem jāievada vienā rindā līdz 250 rakstzīmēm.");
        }
        return new MenuRepository.DishData(date, category, name, allergens);
    }

    private LocalDate parseDate(String value) {
        var date = normalize(value);
        if (DATE_FORMAT.matcher(date).matches() && !date.startsWith("0000")) {
            try {
                return LocalDate.parse(date);
            } catch (DateTimeParseException error) {
                throw badRequest("Norādiet derīgu datumu formātā GGGG-MM-DD.");
            }
        }
        throw badRequest("Norādiet derīgu datumu formātā GGGG-MM-DD.");
    }

    private String normalize(String value) {
        return value == null ? "" : Normalizer.normalize(value.strip(), Normalizer.Form.NFC);
    }

    private boolean invalidText(String text, int limit) {
        return text.codePointCount(0, text.length()) > limit || text.codePoints().anyMatch(Character::isISOControl);
    }

    private void checkId(long id) {
        if (id < 1) {
            throw badRequest("Ēdiena identifikators nav derīgs.");
        }
    }

    private ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }

    private ResponseStatusException dishNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ēdiens nav atrasts.");
    }

    private SQLException translateConstraint(SQLiteException error) {
        if (error.getResultCode() == SQLiteErrorCode.SQLITE_CONSTRAINT_UNIQUE) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Šis ēdiens izvēlētajā datumā un kategorijā jau ir saglabāts.");
        }
        return error;
    }

    public record DishInput(String date, String category, String dishName, String allergens) {
    }
}
