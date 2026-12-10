"use strict";

const SCHOOL_TIME_ZONE = "Europe/Riga";
const ISO_DATE_OPTIONS = { year: "numeric", month: "2-digit", day: "2-digit" };
const fullDate = new Intl.DateTimeFormat("lv-LV", {
    timeZone: "UTC", day: "numeric", month: "long", year: "numeric"
});
const weekdayDate = new Intl.DateTimeFormat("lv-LV", {
    timeZone: "UTC", weekday: "long", day: "numeric", month: "long"
});
const shortDate = new Intl.DateTimeFormat("lv-LV", {
    timeZone: "UTC", day: "numeric", month: "long"
});
const weekDays = [
    { name: "Pirmdiena", short: "Pr", genitive: "Pirmdienas" },
    { name: "Otrdiena", short: "Ot", genitive: "Otrdienas" },
    { name: "Trešdiena", short: "Tr", genitive: "Trešdienas" },
    { name: "Ceturtdiena", short: "Ce", genitive: "Ceturtdienas" },
    { name: "Piektdiena", short: "Pk", genitive: "Piektdienas" },
    { name: "Sestdiena", short: "Se", genitive: "Sestdienas" },
    { name: "Svētdiena", short: "Sv", genitive: "Svētdienas" }
];
const categories = new Map([
    ["Brokastis", { icon: "breakfast", order: 0, photoDish: "Auzu pārslu putra ar ogām" }],
    ["Zupa", { icon: "soup", order: 1, photoDish: "Ķirbju krēmzupa ar grauzdiņiem" }],
    ["Pamatēdiens", { icon: "main", order: 2, photoDish: "Vistas fileja ar kartupeļu biezeni" }],
    ["Deserts", { icon: "dessert", order: 3, photoDish: "Biezpiena krēms ar ogām" }],
    ["Dzēriens", { icon: "drink", order: 4, photoDish: "Ābolu kompots" }]
]);
const weekRange = document.querySelector("#week-range");
const daySelector = document.querySelector("#week-days");
const menuTitle = document.querySelector("#menu-title");
const menuDate = document.querySelector("#menu-date");
const menuResults = document.querySelector("#menu-results");
const demoLabel = document.querySelector("#demo-label");
const dishTemplate = document.querySelector("#dish-template");
const viewButtons = document.querySelectorAll("[data-view]");

let today = schoolDay();
let selectedDay = today;
let weekStart = mondayOf(today);
let selectedView = "day";
let meals = [];
let loadState = "loading";
let requestController;

// Сегодня определяется по часовому поясу школы. Дальше работаем с календарными
// датами в UTC, чтобы переход на летнее время не сдвигал выбранный день.
function schoolDay() {
    const parts = new Intl.DateTimeFormat("en-CA", {
        timeZone: SCHOOL_TIME_ZONE, ...ISO_DATE_OPTIONS
    }).formatToParts(new Date());
    const dateParts = Object.fromEntries(parts.map(({ type, value }) => [type, value]));
    return new Date(`${dateParts.year}-${dateParts.month}-${dateParts.day}T00:00:00Z`);
}

function addDays(date, count) {
    const result = new Date(date);
    result.setUTCDate(result.getUTCDate() + count);
    return result;
}

function weekdayIndex(date) {
    return (date.getUTCDay() + 6) % 7;
}

function mondayOf(date) {
    return addDays(date, -weekdayIndex(date));
}

function isoDate(date) {
    return date.toISOString().slice(0, 10);
}

function capitalize(value) {
    return value.charAt(0).toLocaleUpperCase("lv-LV") + value.slice(1);
}

function formattedRange(start, end) {
    if (start.getUTCFullYear() !== end.getUTCFullYear()) {
        return `${fullDate.format(start)} – ${fullDate.format(end)}`;
    }
    if (start.getUTCMonth() !== end.getUTCMonth()) {
        return `${shortDate.format(start)} – ${shortDate.format(end)}`;
    }
    return `${start.getUTCDate()}.–${shortDate.format(end)}`;
}

function makeElement(tag, className, value) {
    const element = document.createElement(tag);
    if (className) {
        element.className = className;
    }
    if (value !== undefined) {
        element.textContent = value;
    }
    return element;
}

function icon(name) {
    const namespace = "http://www.w3.org/2000/svg";
    const svg = document.createElementNS(namespace, "svg");
    const use = document.createElementNS(namespace, "use");
    svg.setAttribute("class", "icon");
    svg.setAttribute("aria-hidden", "true");
    use.setAttribute("href", `#icon-${name}`);
    svg.append(use);
    return svg;
}

function renderToday() {
    const display = document.querySelector("#today-date");
    display.dateTime = isoDate(today);
    display.textContent = capitalize(weekdayDate.format(today));
}

function renderCalendar() {
    const sunday = addDays(weekStart, 6);
    weekRange.textContent = formattedRange(weekStart, sunday);
    daySelector.replaceChildren();

    weekDays.forEach(({ name, short }, offset) => {
        const date = addDays(weekStart, offset);
        const button = makeElement("button", "day-button");
        button.type = "button";
        button.dataset.date = isoDate(date);
        button.setAttribute("aria-label", capitalize(weekdayDate.format(date)));
        button.append(
            makeElement("span", "day-label day-label--long", name),
            makeElement("span", "day-label day-label--short", short),
            makeElement("span", "day-number", date.getUTCDate())
        );
        daySelector.append(button);
    });

    markCalendar();
}

function markCalendar() {
    const todayKey = isoDate(today);
    const selectedKey = isoDate(selectedDay);
    for (const button of daySelector.querySelectorAll("button")) {
        button.setAttribute("aria-pressed", String(button.dataset.date === selectedKey));
        if (button.dataset.date === todayKey) {
            button.setAttribute("aria-current", "date");
        } else {
            button.removeAttribute("aria-current");
        }
    }
}

function dishCard(meal, headingTag, mixedMenu) {
    const card = dishTemplate.content.firstElementChild.cloneNode(true);
    const category = categories.get(meal.category);
    const categoryIcon = category?.icon ?? "main";
    const imageHolder = card.querySelector(".dish-image");
    const photo = imageHolder.querySelector("img");
    imageHolder.classList.add(`dish-image--${categoryIcon}`);
    imageHolder.prepend(icon(categoryIcon));

    // Сначала показываем загруженное фото. При ошибке остаются демонстрационное
    // фото соответствующего блюда или значок его категории.
    const sources = [];
    if (typeof meal.photoUrl === "string" && /^\/api\/menu\/[1-9]\d*\/photo(?:\?.*)?$/.test(meal.photoUrl)) {
        sources.push(meal.photoUrl);
    }
    if (category?.photoDish === meal.dishName) {
        sources.push(`/images/${categoryIcon}.webp`);
    }
    const showNextPhoto = () => {
        const source = sources.shift();
        if (source) {
            photo.src = source;
        } else {
            photo.remove();
        }
    };
    photo.addEventListener("error", showNextPhoto);
    showNextPhoto();

    const categoryLabel = card.querySelector(".dish-category");
    categoryLabel.append(icon(categoryIcon), meal.category);
    const name = makeElement(headingTag, "dish-name", meal.dishName);
    card.querySelector(".dish-name").replaceWith(name);

    const list = card.querySelector(".dish-allergens");
    const allergens = meal.allergens?.split(",").map(value => value.trim()).filter(Boolean) ?? [];
    if (allergens.length > 0) {
        list.append(makeElement("span", "sr-only", "Alergēni"));
        for (const allergen of allergens) {
            list.append(makeElement("span", "allergen-chip", allergen));
        }
    } else {
        list.append(makeElement("span", "no-allergens", "Alergēni nav norādīti"));
    }

    if (mixedMenu && meal.demo) {
        list.append(makeElement("span", "demo-label", "Demonstrācijas ēdiens"));
    }
    return card;
}

function statusMessage(value, iconName) {
    const status = makeElement("p", "menu-status");
    if (iconName) {
        status.append(icon(iconName));
    }
    status.append(value);
    return status;
}

function dayMenu(date, headingTag, mixedMenu) {
    const dateKey = isoDate(date);
    const dishes = meals.filter(meal => meal.date === dateKey);
    if (dishes.length === 0) {
        return statusMessage("Šajā datumā ēdienkarte nav pieejama.", "calendar");
    }

    const grid = makeElement("div", "dish-grid");
    for (const dish of dishes) {
        grid.append(dishCard(dish, headingTag, mixedMenu));
    }
    return grid;
}

function weekMenu(mixedMenu) {
    const week = document.createDocumentFragment();
    for (let offset = 0; offset < 7; offset++) {
        const date = addDays(weekStart, offset);
        const section = makeElement("section", "week-menu-day");
        const heading = makeElement("div", "week-menu-heading");
        const title = makeElement("h3", "", capitalize(weekdayDate.format(date)));
        title.id = `day-${isoDate(date)}`;
        section.setAttribute("aria-labelledby", title.id);
        heading.append(title);
        if (isoDate(date) === isoDate(today)) {
            heading.append(makeElement("span", "today-label", "Šodien"));
        }
        section.append(heading, dayMenu(date, "h4", mixedMenu));
        week.append(section);
    }
    return week;
}

function renderMenu() {
    for (const button of viewButtons) {
        button.setAttribute("aria-pressed", String(button.dataset.view === selectedView));
    }

    const showWeek = selectedView === "week";
    const visibleMeals = showWeek ? meals : meals.filter(meal => meal.date === isoDate(selectedDay));
    menuTitle.textContent = showWeek ? "Nedēļas ēdienkarte" : `${weekDays[weekdayIndex(selectedDay)].genitive} ēdienkarte`;
    menuDate.textContent = showWeek ? formattedRange(weekStart, addDays(weekStart, 6)) : fullDate.format(selectedDay);
    demoLabel.hidden = loadState !== "ready" || !visibleMeals.some(meal => meal.demo);
    menuResults.setAttribute("aria-busy", String(loadState === "loading"));

    if (loadState === "loading") {
        menuResults.replaceChildren(statusMessage("Ēdienkarte tiek ielādēta…"));
        return;
    }
    if (loadState === "error") {
        const error = statusMessage("Neizdevās ielādēt ēdienkarti.", "info");
        const retry = makeElement("button", "retry-button", "Mēģināt vēlreiz");
        retry.type = "button";
        retry.addEventListener("click", loadWeek);
        error.append(retry);
        menuResults.replaceChildren(error);
        return;
    }

    const mixedMenu = !demoLabel.hidden && visibleMeals.some(meal => !meal.demo);
    menuResults.replaceChildren(showWeek ? weekMenu(mixedMenu) : dayMenu(selectedDay, "h3", mixedMenu));
}

// Загружаем сразу семь дней. При смене недели отменяем старый запрос,
// поэтому его запоздавший ответ не перезапишет уже выбранную неделю.
async function loadWeek() {
    requestController?.abort();
    const controller = new AbortController();
    requestController = controller;
    meals = [];
    loadState = "loading";
    renderMenu();

    const parameters = new URLSearchParams({
        from: isoDate(weekStart),
        to: isoDate(addDays(weekStart, 6))
    });

    try {
        const response = await fetch(`/api/menu?${parameters}`, {
            headers: { Accept: "application/json" },
            signal: controller.signal,
            cache: "no-store"
        });
        if (!response.ok) {
            throw new Error("Ēdienkartes pieprasījums neizdevās");
        }
        const payload = await response.json();
        if (!Array.isArray(payload)) {
            throw new Error("Nederīgi ēdienkartes dati");
        }
        if (controller.signal.aborted) {
            return;
        }
        const categoryOrder = meal => categories.get(meal.category)?.order ?? categories.size;
        meals = payload.sort((first, second) => categoryOrder(first) - categoryOrder(second));
        loadState = "ready";
    } catch (error) {
        if (controller.signal.aborted) {
            return;
        }
        loadState = "error";
    }
    renderMenu();
}

function changeWeek(direction) {
    weekStart = addDays(weekStart, direction * 7);
    selectedDay = addDays(selectedDay, direction * 7);
    renderCalendar();
    loadWeek();
}

document.querySelector("#previous-week").addEventListener("click", () => changeWeek(-1));
document.querySelector("#next-week").addEventListener("click", () => changeWeek(1));
document.querySelector("#go-today").addEventListener("click", () => {
    today = schoolDay();
    selectedDay = today;
    const targetWeek = mondayOf(today);
    const changedWeek = isoDate(targetWeek) !== isoDate(weekStart);
    weekStart = targetWeek;
    selectedView = "day";
    renderToday();
    if (changedWeek) {
        renderCalendar();
        loadWeek();
    } else {
        markCalendar();
        renderMenu();
    }
});

daySelector.addEventListener("click", event => {
    const button = event.target.closest("button[data-date]");
    if (button) {
        selectedDay = new Date(`${button.dataset.date}T00:00:00Z`);
        selectedView = "day";
        markCalendar();
        renderMenu();
    }
});

for (const button of viewButtons) {
    button.addEventListener("click", () => {
        selectedView = button.dataset.view;
        renderMenu();
    });
}

const allergenDialog = document.querySelector("#allergen-dialog");
for (const button of document.querySelectorAll(".allergen-button")) {
    button.addEventListener("click", () => allergenDialog.showModal());
}

renderToday();
renderCalendar();
loadWeek();
