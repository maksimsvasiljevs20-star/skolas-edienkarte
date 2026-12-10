package lv.skolas.edienkarte;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MenuApplicationTests {
    private static final String USERNAME = "school-test";
    private static final String PASSWORD = "test-only-menu-password";
    private static final String CSV_HEADER = "date,category,dish_name,allergens\n";

    @TempDir
    static Path databaseDirectory;

    @DynamicPropertySource
    static void useTestDatabase(DynamicPropertyRegistry properties) {
        // Тесты обращаются к отдельной базе, с которой работает и процесс Python.
        properties.add("school.menu.db", () -> databaseFile().toString());
        properties.add("school.menu.demo", () -> "true");
        properties.add("school.menu.admin-username", () -> USERNAME);
        properties.add("school.menu.admin-password", () -> PASSWORD);
        properties.add("school.menu.import-script", () -> Path.of("python", "import_menu.py").toAbsolutePath().toString());
        properties.add("school.menu.python", MenuApplicationTests::pythonExecutable);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    void publicMenuReturnsTwoDemoWeeksAndAnEmptyWeekend() throws Exception {
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Riga"));
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        String firstDay = monday.toString();
        String secondFriday = monday.plusDays(11).toString();

        JsonNode rows = read(mvc.perform(get("/api/menu")
                        .param("from", firstDay)
                        .param("to", monday.plusDays(13).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(50))
                .andExpect(jsonPath("$[0].date").value(firstDay))
                .andExpect(jsonPath("$[0].category").value("Brokastis"))
                .andExpect(jsonPath("$[49].date").value(secondFriday))
                .andExpect(jsonPath("$[49].category").value("Dzēriens"))
                .andReturn());
        assertThat(rows).allSatisfy(row -> assertThat(row.path("demo").asBoolean()).isTrue());

        mvc.perform(get("/api/menu").param("date", firstDay))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
        mvc.perform(get("/api/menu").param("date", monday.plusDays(5).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        JsonNode byDefault = read(mvc.perform(get("/api/menu")).andExpect(status().isOk()).andReturn());
        JsonNode todayByDate = read(mvc.perform(get("/api/menu").param("date", today.toString()))
                .andExpect(status().isOk()).andReturn());
        assertThat(byDefault).isEqualTo(todayByDate);
    }

    @Test
    void apiRejectsInvalidDatesAndRanges() throws Exception {
        mvc.perform(get("/api/menu").param("date", "2088-02-30"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(get("/api/menu").param("from", "2088-01-03").param("to", "2088-01-02"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(get("/api/menu").param("from", "2088-01-03"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminAuthenticationRequiresPasswordAndCsrfAndSupportsLogout() throws Exception {
        mvc.perform(get("/api/admin/menu")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/session")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/menu").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dish("2088-02-01", "Zupa", "Sakņu zupa", "")))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/admin/login")
                        .param("username", USERNAME).param("password", PASSWORD))
                .andExpect(status().isForbidden());

        CsrfSession anonymous = getCsrf(null);
        mvc.perform(post("/api/admin/login").session(anonymous.session())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(anonymous.headerName(), anonymous.token())
                        .param("username", USERNAME)
                        .param("password", "incorrect-test-password"))
                .andExpect(status().isUnauthorized());

        MockHttpSession session = login();
        mvc.perform(get("/api/admin/session").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(USERNAME));
        mvc.perform(post("/api/admin/logout").session(session))
                .andExpect(status().isForbidden());

        CsrfSession authenticated = getCsrf(session);
        mvc.perform(post("/api/admin/logout").session(session)
                        .header(authenticated.headerName(), authenticated.token()))
                .andExpect(status().isNoContent());
        assertThat(session.isInvalid()).isTrue();
        mvc.perform(get("/api/admin/session")).andExpect(status().isUnauthorized());
    }

    @Test
    void administratorPasswordIsStoredAsBcryptHash() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile());
             var query = connection.prepareStatement("SELECT password_hash FROM admins WHERE username = ?")) {
            query.setString(1, USERNAME);
            try (var result = query.executeQuery()) {
                assertThat(result.next()).isTrue();
                String hash = result.getString("password_hash");
                assertThat(hash).isNotEqualTo(PASSWORD);
                assertThat(new BCryptPasswordEncoder().matches(PASSWORD, hash)).isTrue();
            }
        }
    }

    @Test
    void administratorCanCreateEditAndDeleteAValidatedDish() throws Exception {
        MockHttpSession session = login();
        String chosenDate = "2088-03-04";
        String create = dish(chosenDate, "Zupa", "Dārzeņu zupa", "Selerijas");

        mvc.perform(post("/api/admin/menu").session(session).contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/menu").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(dish(chosenDate, "Uzkodas", "Dārzeņu zupa", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(post("/api/admin/menu").session(session).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(dish(chosenDate, "Zupa", "   ", "")))
                .andExpect(status().isBadRequest());

        MvcResult created = mvc.perform(post("/api/admin/menu").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.dishName").value("Dārzeņu zupa"))
                .andExpect(jsonPath("$.demo").value(false))
                .andReturn();
        long id = read(created).path("id").asLong();
        assertThat(id).isPositive();

        mvc.perform(post("/api/admin/menu").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/admin/menu").session(session).param("date", chosenDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
        mvc.perform(put("/api/admin/menu/{id}", id).session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dish(chosenDate, "Pamatēdiens", "Vistas sautējums", "Piens")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("Pamatēdiens"));
        mvc.perform(get("/api/menu").param("date", chosenDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dishName").value("Vistas sautējums"))
                .andExpect(jsonPath("$[0].allergens").value("Piens"));

        mvc.perform(delete("/api/admin/menu/{id}", id).session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/admin/menu/{id}", id).session(session).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/menu").param("date", chosenDate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void csvImportIsIdempotentAndRejectsAnInvalidFileAtomically() throws Exception {
        MockHttpSession session = login();
        String date = "2088-04-04";
        String csv = "\uFEFF" + CSV_HEADER + date + ",Deserts,Biezpiena krēms,\"Piens, olas\"\n";

        mvc.perform(multipart("/api/admin/import").file(csvFile(csv)).session(session))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/admin/import").file(csvFile(csv)).session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(1))
                .andExpect(jsonPath("$.updated").value(0))
                .andExpect(jsonPath("$.unchanged").value(0));
        mvc.perform(multipart("/api/admin/import").file(csvFile(csv)).session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.unchanged").value(1));

        String revised = CSV_HEADER + date + ",Deserts,Biezpiena krēms,Piens\n";
        mvc.perform(multipart("/api/admin/import").file(csvFile(revised)).session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].allergens").value("Piens"));

        String invalid = CSV_HEADER + date + ",Dzēriens,Tēja,\n2088-02-30,Zupa,Sakņu zupa,\n";
        mvc.perform(multipart("/api/admin/import").file(csvFile(invalid)).session(session).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void dishPhotoCanBeDisplayedReplacedAndRemoved() throws Exception {
        MockHttpSession session = login();
        String date = "2088-05-04";
        long id = createPhotoDish(session, date);
        String photoPath = "/api/menu/" + id + "/photo";
        String adminPhotoPath = "/api/admin/menu/" + id + "/photo";

        mvc.perform(get(photoPath)).andExpect(status().isNotFound());
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].photoUrl").value(nullValue()));

        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(photoFile("png", Color.RED, 12, 8))
                        .session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].photoUrl").value(photoPath));
        assertPhoto(photoPath, MediaType.IMAGE_PNG, 12, 8);

        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(photoFile("jpeg", Color.BLUE, 16, 10))
                        .session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/admin/menu").param("date", date).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].photoUrl").value(photoPath));
        assertPhoto(photoPath, MediaType.IMAGE_JPEG, 16, 10);

        // CSV обновляет поля блюда, не затрагивая отдельно загруженную фотографию.
        String csv = CSV_HEADER + date + ",Zupa,Tomātu zupa,Selerijas\n";
        mvc.perform(multipart("/api/admin/import").file(csvFile(csv)).session(session).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(1));
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].photoUrl").value(photoPath))
                .andExpect(jsonPath("$[0].allergens").value("Selerijas"));

        mvc.perform(delete(adminPhotoPath).session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(photoPath)).andExpect(status().isNotFound());
        mvc.perform(get("/api/menu").param("date", date))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].photoUrl").value(nullValue()))
                .andExpect(jsonPath("$[0].dishName").value("Tomātu zupa"));

        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(photoFile("png", Color.RED, 12, 8))
                        .session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/admin/menu/{id}", id).session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get(photoPath)).andExpect(status().isNotFound());

        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + databaseFile());
             var query = connection.prepareStatement("SELECT 1 FROM menu_photos WHERE dish_id = ?")) {
            query.setLong(1, id);
            try (var result = query.executeQuery()) {
                assertThat(result.next()).isFalse();
            }
        }
    }

    @Test
    void photoUploadRequiresAuthorizationAndValidatedImageBytes() throws Exception {
        MockHttpSession session = login();
        long id = createPhotoDish(session, "2088-05-05");
        String adminPhotoPath = "/api/admin/menu/" + id + "/photo";
        MockMultipartFile valid = photoFile("png", Color.GREEN, 10, 10);
        MockMultipartFile fake = new MockMultipartFile("file", "menu.png", "image/png",
                "plain text instead of image bytes".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile oversized = new MockMultipartFile("file", "large.png", "image/png",
                new byte[5 * 1024 * 1024 + 1]);

        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(valid).with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(valid).session(session))
                .andExpect(status().isForbidden());
        mvc.perform(delete(adminPhotoPath).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(delete(adminPhotoPath).session(session)).andExpect(status().isForbidden());

        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(valid).session(session).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(fake).session(session).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(multipart(HttpMethod.PUT, adminPhotoPath).file(oversized).session(session).with(csrf()))
                .andExpect(status().isPayloadTooLarge());
        assertPhoto("/api/menu/" + id + "/photo", MediaType.IMAGE_PNG, 10, 10);
    }

    private static Path databaseFile() {
        return databaseDirectory.resolve("school_menu.db");
    }

    private static String pythonExecutable() {
        boolean windows = System.getProperty("os.name").toLowerCase(Locale.ROOT).startsWith("windows");
        return System.getenv().getOrDefault("SCHOOL_MENU_PYTHON", windows ? "python" : "python3");
    }

    private MockHttpSession login() throws Exception {
        // Как и браузер, тест получает CSRF-токен и отправляет его вместе с формой.
        CsrfSession csrf = getCsrf(null);
        MvcResult loggedIn = mvc.perform(post("/api/admin/login").session(csrf.session())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(csrf.headerName(), csrf.token())
                        .param("username", USERNAME)
                        .param("password", PASSWORD))
                .andExpect(status().isNoContent())
                .andReturn();
        return (MockHttpSession) loggedIn.getRequest().getSession(false);
    }

    private CsrfSession getCsrf(MockHttpSession session) throws Exception {
        var request = get("/api/csrf");
        if (session != null) {
            request.session(session);
        }
        MvcResult result = mvc.perform(request).andExpect(status().isOk()).andReturn();
        JsonNode token = read(result);
        return new CsrfSession((MockHttpSession) result.getRequest().getSession(false),
                token.path("headerName").asText(), token.path("token").asText());
    }

    private JsonNode read(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private String dish(String date, String category, String name, String allergens) throws Exception {
        return json.writeValueAsString(Map.of("date", date, "category", category, "dishName", name,
                "allergens", allergens));
    }

    private MockMultipartFile csvFile(String content) {
        return new MockMultipartFile("file", "menu.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }

    private long createPhotoDish(MockHttpSession session, String date) throws Exception {
        MvcResult created = mvc.perform(post("/api/admin/menu").session(session).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(dish(date, "Zupa", "Tomātu zupa", "")))
                .andExpect(status().isCreated())
                .andReturn();
        return read(created).path("id").asLong();
    }

    private MockMultipartFile photoFile(String format, Color color, int width, int height) throws IOException {
        // Генерируем небольшую картинку без внешних файлов для проверки декодирования.
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        var bytes = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, format, bytes)).isTrue();
        return new MockMultipartFile("file", "dish." + format, "image/" + format, bytes.toByteArray());
    }

    private void assertPhoto(String url, MediaType mediaType, int width, int height) throws Exception {
        MvcResult result = mvc.perform(get(url))
                .andExpect(status().isOk())
                .andExpect(content().contentType(mediaType))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andReturn();
        byte[] bytes = result.getResponse().getContentAsByteArray();
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
        assertThat(image).isNotNull();
        assertThat(image.getWidth()).isEqualTo(width);
        assertThat(image.getHeight()).isEqualTo(height);
    }

    private record CsrfSession(MockHttpSession session, String headerName, String token) {
    }
}
