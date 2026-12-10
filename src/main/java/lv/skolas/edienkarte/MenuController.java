package lv.skolas.edienkarte;

import java.net.URI;
import java.security.Principal;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api")
public class MenuController {
    private final MenuService menu;
    private final CsvImportService importer;
    private final MenuPhotoService photos;

    public MenuController(MenuService menu, CsvImportService importer, MenuPhotoService photos) {
        this.menu = menu;
        this.importer = importer;
        this.photos = photos;
    }

    @GetMapping("/menu")
    public List<Menu> publicMenu(@RequestParam(required = false) String date,
                                 @RequestParam(required = false) String from,
                                 @RequestParam(required = false) String to) throws SQLException {
        return menu.publicMenu(date, from, to);
    }

    @GetMapping("/menu/{id}/photo")
    public ResponseEntity<byte[]> photo(@PathVariable long id) throws SQLException {
        var photo = photos.find(id);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(photo.contentType()))
                .body(photo.data());
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken csrf) {
        return Map.of("headerName", csrf.getHeaderName(), "token", csrf.getToken());
    }

    @GetMapping("/admin/session")
    public Map<String, String> currentAdmin(Principal principal) {
        return Map.of("username", principal.getName());
    }

    @GetMapping("/admin/menu")
    public List<Menu> savedMenu(@RequestParam(required = false) String date) throws SQLException {
        return menu.adminMenu(date);
    }

    @PostMapping("/admin/menu")
    public ResponseEntity<Menu> add(@RequestBody MenuService.DishInput input) throws SQLException {
        var dish = menu.create(input);
        return ResponseEntity.created(URI.create("/api/admin/menu/" + dish.id())).body(dish);
    }

    @PutMapping("/admin/menu/{id}")
    public Menu edit(@PathVariable long id, @RequestBody MenuService.DishInput input) throws SQLException {
        return menu.update(id, input);
    }

    @DeleteMapping("/admin/menu/{id}")
    public ResponseEntity<Void> remove(@PathVariable long id) throws SQLException {
        menu.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping(value = "/admin/menu/{id}/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> uploadPhoto(@PathVariable long id, @RequestPart("file") MultipartFile file) throws SQLException {
        photos.save(id, file);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/admin/menu/{id}/photo")
    public ResponseEntity<Void> removePhoto(@PathVariable long id) throws SQLException {
        photos.remove(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/admin/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public CsvImportService.ImportSummary importMenu(@RequestPart("file") MultipartFile file) {
        return importer.importCsv(file);
    }
}
