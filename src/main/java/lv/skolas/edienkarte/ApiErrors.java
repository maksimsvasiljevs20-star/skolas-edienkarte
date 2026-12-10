package lv.skolas.edienkarte;

import java.sql.SQLException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class ApiErrors {
    private static final Logger LOG = LoggerFactory.getLogger(ApiErrors.class);

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> requestError(ResponseStatusException error) {
        return reply(error.getStatusCode(), error.getReason() == null ? "Pieprasījumu neizdevās izpildīt." : error.getReason());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Map<String, String>> unreadableRequest() {
        return reply(HttpStatus.BAD_REQUEST, "Pieprasījuma dati nav derīgi.");
    }

    @ExceptionHandler({MultipartException.class, MissingServletRequestPartException.class})
    public ResponseEntity<Map<String, String>> unreadableUpload(HttpServletRequest request) {
        return reply(HttpStatus.BAD_REQUEST, photoUpload(request)
                ? "Neizdevās saņemt fotoattēlu." : "Neizdevās saņemt CSV failu.");
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> largeUpload(HttpServletRequest request) {
        return reply(HttpStatus.PAYLOAD_TOO_LARGE, photoUpload(request)
                ? "Fotoattēla izmērs nedrīkst pārsniegt 5 MB." : "CSV faila izmērs nedrīkst pārsniegt 512 KB.");
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Map<String, String>> unsupportedFormat() {
        return reply(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Pieprasījuma formāts netiek atbalstīts.");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Map<String, String>> unsupportedMethod() {
        return reply(HttpStatus.METHOD_NOT_ALLOWED, "Pieprasījuma metode nav atļauta.");
    }

    @ExceptionHandler(SQLException.class)
    public ResponseEntity<Map<String, String>> databaseError(SQLException error) {
        LOG.error("Ошибка SQLite", error);
        return reply(HttpStatus.INTERNAL_SERVER_ERROR, "Radās datu bāzes kļūda. Mēģiniet vēlreiz.");
    }

    private ResponseEntity<Map<String, String>> reply(HttpStatusCode status, String message) {
        return ResponseEntity.status(status).body(Map.of("message", message));
    }

    private boolean photoUpload(HttpServletRequest request) {
        return request.getRequestURI().endsWith("/photo");
    }
}
