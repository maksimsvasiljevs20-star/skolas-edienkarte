package lv.skolas.edienkarte;

import java.time.LocalDate;

public record Menu(long id, LocalDate date, String category, String dishName, String allergens, boolean demo,
                   String photoUrl) {
}
