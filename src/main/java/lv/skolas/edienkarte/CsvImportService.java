package lv.skolas.edienkarte;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CsvImportService {
    private static final Logger LOG = LoggerFactory.getLogger(CsvImportService.class);
    private static final long FILE_LIMIT = 512 * 1024;
    private static final long TIMEOUT_SECONDS = 30;

    private final Database database;
    private final ObjectMapper json;
    private final String python;
    private final Path script;

    public CsvImportService(Database database, ObjectMapper json,
                            @Value("${school.menu.python}") String python,
                            @Value("${school.menu.import-script}") String script) {
        this.database = database;
        this.json = json;
        this.python = python;
        this.script = Path.of(script).toAbsolutePath().normalize();
    }

    public ImportSummary importCsv(MultipartFile upload) {
        if (upload.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Izvēlieties CSV failu ar ēdienkartes datiem.");
        }
        if (upload.getSize() > FILE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "CSV faila izmērs nedrīkst pārsniegt 512 KB.");
        }
        try {
            return runImporter(upload);
        } catch (IOException error) {
            LOG.error("Не удалось выполнить импорт из CSV", error);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Importu neizdevās pabeigt.");
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Imports tika pārtraukts.");
        }
    }

    private ImportSummary runImporter(MultipartFile upload) throws IOException, InterruptedException {
        var temp = Files.createTempDirectory("school-menu-import-");
        var csv = temp.resolve("menu.csv");
        var out = temp.resolve("result.json");
        var err = temp.resolve("error.txt");
        Process process = null;
        try {
            upload.transferTo(csv);
            // Аргументы передаются процессу напрямую, без командной оболочки.
            var builder = new ProcessBuilder(python, script.toString(), csv.toString(), "--db", database.path().toString());
            builder.environment().put("PYTHONIOENCODING", "utf-8");
            builder.environment().remove("SCHOOL_ADMIN_PASSWORD");
            builder.redirectOutput(out.toFile());
            builder.redirectError(err.toFile());
            process = builder.start();

            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "CSV imports pārsniedza gaidīšanas laiku.");
            }
            if (process.exitValue() == 2) {
                var message = Files.readString(err).strip();
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message.isEmpty() ? "CSV dati nav derīgi." : message);
            }
            if (process.exitValue() != 0) {
                LOG.warn("Python завершил импорт с кодом {}: {}", process.exitValue(), Files.readString(err).strip());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Importu neizdevās pabeigt.");
            }
            return json.readValue(out.toFile(), ImportSummary.class);
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                try {
                    process.waitFor(2, TimeUnit.SECONDS);
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                }
            }
            deleteTemporaryFiles(List.of(csv, out, err, temp));
        }
    }

    private void deleteTemporaryFiles(List<Path> paths) {
        for (var path : paths) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException error) {
                LOG.warn("Не удалось удалить временный файл {}", path, error);
            }
        }
    }

    public record ImportSummary(int inserted, int updated, int unchanged) {
    }
}
