"use strict";

const byId = (id) => document.getElementById(id);
const startupStatus = byId("startup-status");
const loginView = byId("login-view");
const loginForm = byId("login-form");
const dashboard = byId("dashboard");
const activeUser = byId("active-user");
const filterDate = byId("filter-date");
const dishForm = byId("dish-form");
const dishName = byId("dish-name");
const dishDate = byId("dish-date");
const dishCategory = byId("dish-category");
const dishAllergens = byId("dish-allergens");
const dishSubmit = byId("dish-submit");
const cancelEdit = byId("cancel-edit");
const importForm = byId("import-form");
const csvFile = byId("csv-file");
const deleteDialog = byId("delete-dialog");
const deleteConfirm = byId("delete-confirm");
const deleteCancel = byId("delete-cancel");
const photoDialog = byId("photo-dialog");
const photoForm = byId("photo-form");
const photoFile = byId("photo-file");
const photoPreview = byId("photo-preview");
const photoEmpty = byId("photo-empty");
const photoUpload = byId("photo-upload");
const photoClose = byId("photo-close");
const photoRemove = byId("photo-remove");
const photoRemovePrompt = byId("photo-remove-prompt");
const photoRemoveConfirm = byId("photo-remove-confirm");
const photoRemoveCancel = byId("photo-remove-cancel");
const photoMimeTypes = new Set(["image/jpeg", "image/png"]);
const displayDate = new Intl.DateTimeFormat("lv-LV", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    timeZone: "UTC"
});

let editingId = null;
let deletingDish = null;
let listRequest = 0;
let photoState = null;

function todayInRiga() {
    const parts = new Intl.DateTimeFormat("lv-LV", {
        timeZone: "Europe/Riga",
        day: "2-digit",
        month: "2-digit",
        year: "numeric"
    }).formatToParts(new Date());
    const date = Object.fromEntries(parts.map(({type, value}) => [type, value]));
    return `${date.year}-${date.month}-${date.day}`;
}

function notice(id, message = "", isError = false) {
    const element = byId(id);
    element.textContent = message;
    element.classList.toggle("notice-error", isError);
    element.hidden = !message;
}

function updateFileName() {
    byId("csv-file-name").textContent = csvFile.files[0]?.name || "Fails nav izvēlēts";
}

async function request(path, options = {}) {
    const headers = {Accept: "application/json", ...options.headers};
    let response;
    try {
        response = await fetch(path, {...options, headers, credentials: "same-origin", cache: "no-store"});
    } catch {
        throw new Error("Neizdevās sazināties ar serveri. Mēģiniet vēlreiz.");
    }

    const body = response.status === 204 ? null : await response.json().catch(() => null);
    if (!response.ok) {
        const message = typeof body?.message === "string"
            ? body.message
            : "Pieprasījumu neizdevās izpildīt. Mēģiniet vēlreiz.";
        throw Object.assign(new Error(message), {status: response.status});
    }
    return body;
}

// Берём CSRF-токен из текущей серверной сессии, в том числе после входа.
async function changeData(path, options) {
    const {headerName, token} = await request("/api/csrf");
    const headers = {...options.headers, [headerName]: token};
    return request(path, {...options, headers});
}

function showLogin(message = "", moveFocus = false) {
    listRequest++;
    dashboard.hidden = true;
    startupStatus.hidden = true;
    loginView.hidden = false;
    activeUser.textContent = "";
    byId("dish-list").replaceChildren();
    deleteDialog.close();
    photoDialog.close();
    loginForm.reset();
    resetEditor();
    importForm.reset();
    updateFileName();
    notice("login-status", message, Boolean(message));
    if (moveFocus) byId("username").focus();
}

function showDashboard({username}, moveFocus = false) {
    startupStatus.hidden = true;
    loginView.hidden = true;
    dashboard.hidden = false;
    activeUser.textContent = username;
    filterDate.value = todayInRiga();
    resetEditor();
    notice("account-status");
    notice("import-status");
    notice("records-feedback");
    if (moveFocus) byId("dashboard-title").focus();
    void loadDishes();
}

function showAdminError(id, error) {
    if (dashboard.hidden) return;
    if (error.status === 401) {
        showLogin("Sesija ir beigusies. Pierakstieties vēlreiz.", true);
        return;
    }
    notice(id, error.message, true);
}

// Номер запроса защищает список от устаревшего ответа при смене фильтра.
async function loadDishes() {
    const requestId = ++listRequest;
    const date = filterDate.value;
    const query = date ? `?${new URLSearchParams({date})}` : "";
    const list = byId("dish-list");
    const table = byId("table-wrap");
    const count = byId("result-count");
    byId("clear-filter").disabled = !date;
    table.hidden = true;
    count.textContent = "";
    notice("records-status", "Ielādē ēdienus…");
    try {
        const dishes = await request(`/api/admin/menu${query}`);
        if (requestId !== listRequest) return;

        list.replaceChildren(...dishes.map(dishRow));
        if (dishes.length) {
            const plural = new Intl.PluralRules("lv-LV").select(dishes.length);
            count.textContent = `${dishes.length} ${plural === "one" ? "ieraksts" : "ieraksti"}`;
            table.hidden = false;
            notice("records-status");
        } else {
            notice("records-status", date ? "Šajā datumā ēdienu nav." : "Saglabātu ēdienu nav.");
        }
    } catch (error) {
        if (requestId === listRequest) showAdminError("records-status", error);
    }
}

function makeElement(tag, text, className = "") {
    const element = document.createElement(tag);
    element.className = className;
    element.textContent = text;
    return element;
}

// Названия блюд и аллергены всегда вставляются как текст.
function dishRow(dish) {
    const row = document.createElement("tr");
    const title = document.createElement("td");
    const detail = makeElement("div", dish.category, "dish-detail");
    if (dish.demo) detail.append(makeElement("span", "Paraugs", "demo-label"));
    title.append(makeElement("span", dish.dishName, "dish-name"), detail);

    const time = makeElement("time", displayDate.format(new Date(`${dish.date}T12:00:00Z`)));
    time.dateTime = dish.date;
    const dateCell = document.createElement("td");
    dateCell.append(time);
    const allergens = makeElement("td", dish.allergens || "—", "allergens-cell");

    const actions = document.createElement("td");
    const buttons = makeElement("div", "", "row-actions");
    const edit = makeElement("button", "Labot", "row-button");
    const photo = makeElement("button", "Foto", "row-button");
    const remove = makeElement("button", "Dzēst", "row-button row-button-danger");
    edit.type = photo.type = remove.type = "button";
    edit.setAttribute("aria-label", `Labot ēdienu ${dish.dishName}`);
    photo.setAttribute("aria-label", `Foto ēdienam ${dish.dishName}`);
    photo.setAttribute("aria-haspopup", "dialog");
    photo.dataset.photoDishId = dish.id;
    remove.setAttribute("aria-label", `Dzēst ēdienu ${dish.dishName}`);
    edit.addEventListener("click", () => startEdit(dish));
    photo.addEventListener("click", () => openPhotoDialog(dish));
    remove.addEventListener("click", () => confirmDeletion(dish));
    buttons.append(edit, photo, remove);
    actions.append(buttons);
    row.append(title, dateCell, allergens, actions);
    row.setAttribute("role", "row");
    for (const cell of row.cells) cell.setAttribute("role", "cell");
    return row;
}

function resetEditor(date = filterDate.value || todayInRiga()) {
    editingId = null;
    dishForm.reset();
    dishDate.value = date;
    byId("editor-title").textContent = "Pievienot ēdienu";
    dishSubmit.textContent = "Pievienot";
    cancelEdit.hidden = true;
    notice("dish-status");
}

function startEdit(dish) {
    if (dishSubmit.disabled) return;
    editingId = dish.id;
    dishName.value = dish.dishName;
    dishDate.value = dish.date;
    dishCategory.value = dish.category;
    dishAllergens.value = dish.allergens;
    byId("editor-title").textContent = "Labot ēdienu";
    dishSubmit.textContent = "Saglabāt izmaiņas";
    cancelEdit.hidden = false;
    notice("dish-status");
    dishName.focus();
}

function confirmDeletion(dish) {
    deletingDish = dish;
    byId("delete-description").textContent = `No ēdienkartes tiks noņemts “${dish.dishName}”.`;
    notice("delete-status");
    deleteDialog.showModal();
}

function openPhotoDialog(dish) {
    if (photoState) return;
    const imagePath = `/api/menu/${dish.id}/photo`;
    photoState = {
        dishId: dish.id,
        savedUrl: dish.photoUrl === imagePath ? dish.photoUrl : "",
        draftUrl: "",
        busy: false,
        feedback: ""
    };
    byId("photo-dish").textContent = dish.dishName;
    photoForm.reset();
    photoRemovePrompt.hidden = true;
    notice("photo-status");
    renderPhotoDialog();
    photoDialog.showModal();
}

function renderPhotoDialog() {
    const {savedUrl, draftUrl, busy} = photoState;
    const source = draftUrl || savedUrl;
    if (!source || photoPreview.getAttribute("src") !== source) {
        if (source) photoPreview.src = source;
        else photoPreview.removeAttribute("src");
        photoPreview.alt = draftUrl ? "Izvēlētā fotoattēla priekšskatījums" : "Saglabātais ēdiena fotoattēls";
        photoPreview.hidden = !source;
        photoEmpty.hidden = Boolean(source);
        photoEmpty.textContent = "Šim ēdienam vēl nav fotoattēla.";
    }
    byId("photo-file-name").textContent = photoFile.files[0]?.name || "Fails nav izvēlēts";
    photoUpload.textContent = savedUrl ? "Aizstāt fotoattēlu" : "Saglabāt fotoattēlu";
    photoUpload.disabled = !draftUrl || busy || !photoRemovePrompt.hidden;
    photoClose.disabled = photoFile.disabled = photoRemove.disabled = busy;
    photoRemoveConfirm.disabled = photoRemoveCancel.disabled = busy;
    photoRemove.hidden = !savedUrl || !photoRemovePrompt.hidden;
}

// Освобождаем временный адрес после выбора другого файла или закрытия окна.
function clearPhotoDraft() {
    if (photoState.draftUrl) URL.revokeObjectURL(photoState.draftUrl);
    photoState.draftUrl = "";
}

async function savePhoto(method) {
    if (!photoState || photoState.busy) return;
    const state = photoState;
    const upload = method === "PUT";
    const body = upload ? new FormData(photoForm) : undefined;
    let saved = false;
    state.busy = true;
    renderPhotoDialog();
    notice("photo-status", upload ? "Saglabā fotoattēlu…" : "Dzēš fotoattēlu…");
    try {
        await changeData(`/api/admin/menu/${state.dishId}/photo`, {method, body});
        if (photoState !== state || !photoDialog.open) return;
        state.savedUrl = upload ? `/api/menu/${state.dishId}/photo` : "";
        state.feedback = upload ? "Fotoattēls saglabāts." : "Fotoattēls dzēsts.";
        if (upload) {
            photoForm.reset();
            clearPhotoDraft();
        }
        photoRemovePrompt.hidden = true;
        notice("photo-status", state.feedback);
        saved = true;
    } catch (error) {
        showAdminError("photo-status", error);
    } finally {
        if (photoState === state && photoDialog.open) {
            state.busy = false;
            renderPhotoDialog();
            if (saved) photoClose.focus();
            else (upload ? photoUpload : photoRemoveConfirm).focus();
        }
    }
}

async function restoreSession() {
    try {
        showDashboard(await request("/api/admin/session"));
    } catch (error) {
        showLogin(error.status === 401 ? "" : error.message);
    }
}

loginForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const submit = byId("login-submit");
    if (submit.disabled) return;
    submit.disabled = true;
    notice("login-status");
    try {
        const credentials = new URLSearchParams(new FormData(loginForm));
        await changeData("/api/admin/login", {method: "POST", body: credentials});
        showDashboard(await request("/api/admin/session"), true);
        loginForm.reset();
    } catch (error) {
        notice("login-status", error.message, true);
    } finally {
        submit.disabled = false;
    }
});

byId("logout").addEventListener("click", async (event) => {
    const button = event.currentTarget;
    button.disabled = true;
    notice("account-status");
    try {
        await changeData("/api/admin/logout", {method: "POST"});
        showLogin("", true);
    } catch (error) {
        showAdminError("account-status", error);
    } finally {
        button.disabled = false;
    }
});

filterDate.addEventListener("change", () => {
    filterDate.setCustomValidity("");
    if (!filterDate.validity.valid) {
        filterDate.reportValidity();
        return;
    }
    if (editingId === null && filterDate.value) dishDate.value = filterDate.value;
    notice("records-feedback");
    void loadDishes();
});

byId("clear-filter").addEventListener("click", () => {
    filterDate.value = "";
    filterDate.setCustomValidity("");
    filterDate.focus();
    notice("records-feedback");
    void loadDishes();
});

cancelEdit.addEventListener("click", () => {
    resetEditor();
    dishName.focus();
});

dishForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    if (dishSubmit.disabled) return;
    notice("dish-status");
    const payload = {
        date: dishDate.value,
        category: dishCategory.value,
        dishName: dishName.value.trim(),
        allergens: dishAllergens.value.trim()
    };
    if (!payload.dishName || [...payload.dishName].length > 150) {
        notice("dish-status", "Ievadiet ēdiena nosaukumu līdz 150 rakstzīmēm.", true);
        dishName.focus();
        return;
    }
    if ([...payload.allergens].length > 250) {
        notice("dish-status", "Alergēnu sarakstā drīkst būt līdz 250 rakstzīmēm.", true);
        dishAllergens.focus();
        return;
    }

    const update = editingId !== null;
    const path = update ? `/api/admin/menu/${editingId}` : "/api/admin/menu";
    dishSubmit.disabled = cancelEdit.disabled = true;
    try {
        const saved = await changeData(path, {
            method: update ? "PUT" : "POST",
            headers: {"Content-Type": "application/json"},
            body: JSON.stringify(payload)
        });
        if (dashboard.hidden) return;
        if (filterDate.value) filterDate.value = saved.date;
        resetEditor(saved.date);
        notice("dish-status", update ? "Izmaiņas saglabātas." : "Ēdiens pievienots.");
        notice("records-feedback");
        await loadDishes();
    } catch (error) {
        showAdminError("dish-status", error);
    } finally {
        dishSubmit.disabled = cancelEdit.disabled = false;
    }
});

deleteCancel.addEventListener("click", () => deleteDialog.close());
deleteDialog.addEventListener("cancel", (event) => {
    if (deleteConfirm.disabled) event.preventDefault();
});

deleteConfirm.addEventListener("click", async () => {
    if (!deletingDish || deleteConfirm.disabled) return;
    const {id} = deletingDish;
    deleteConfirm.disabled = deleteCancel.disabled = true;
    notice("delete-status");
    try {
        await changeData(`/api/admin/menu/${id}`, {method: "DELETE"});
        if (dashboard.hidden) return;
        deleteDialog.close();
        if (editingId === id) resetEditor();
        notice("records-feedback", "Ēdiens dzēsts.");
        await loadDishes();
        if (!dashboard.hidden) filterDate.focus();
    } catch (error) {
        showAdminError("delete-status", error);
    } finally {
        deleteConfirm.disabled = deleteCancel.disabled = false;
    }
});

photoFile.addEventListener("change", () => {
    if (!photoState) return;
    clearPhotoDraft();
    notice("photo-status");
    const [file] = photoFile.files;
    if (file) {
        const formatAllowed = !file.type || photoMimeTypes.has(file.type);
        if (file.size === 0 || file.size > 5 * 1024 * 1024 || !formatAllowed) {
            photoFile.value = "";
            notice("photo-status", "Izvēlieties JPG vai PNG failu līdz 5 MiB.", true);
        } else {
            photoState.draftUrl = URL.createObjectURL(file);
        }
    }
    renderPhotoDialog();
});

photoPreview.addEventListener("error", () => {
    if (!photoDialog.open || !photoPreview.hasAttribute("src")) return;
    photoPreview.hidden = true;
    photoEmpty.hidden = false;
    photoEmpty.textContent = "Neizdevās parādīt fotoattēla priekšskatījumu.";
});

photoForm.addEventListener("submit", (event) => {
    event.preventDefault();
    if (!photoUpload.disabled) void savePhoto("PUT");
});

photoRemove.addEventListener("click", () => {
    photoRemovePrompt.hidden = false;
    renderPhotoDialog();
    photoRemoveCancel.focus();
});

photoRemoveCancel.addEventListener("click", () => {
    photoRemovePrompt.hidden = true;
    renderPhotoDialog();
    photoRemove.focus();
});

photoRemoveConfirm.addEventListener("click", () => void savePhoto("DELETE"));
photoClose.addEventListener("click", () => photoDialog.close());
photoDialog.addEventListener("cancel", (event) => {
    if (photoState?.busy) event.preventDefault();
});
photoDialog.addEventListener("close", async () => {
    if (!photoState) return;
    const {dishId, feedback} = photoState;
    clearPhotoDraft();
    photoState = null;
    photoPreview.removeAttribute("src");
    if (dashboard.hidden || !feedback) return;
    notice("records-feedback", feedback);
    await loadDishes();
    if (!dashboard.hidden) {
        const photoButton = document.querySelector(`[data-photo-dish-id="${dishId}"]`);
        (photoButton || filterDate).focus();
    }
});

importForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    const submit = byId("import-submit");
    if (submit.disabled) return;
    const [file] = csvFile.files;
    if (!file || file.size === 0 || file.size > 512 * 1024) {
        notice("import-status", "Izvēlieties netukšu CSV failu līdz 512 KiB.", true);
        return;
    }
    submit.disabled = true;
    notice("import-status", "Importē ēdienus…");
    try {
        const result = await changeData("/api/admin/import", {method: "POST", body: new FormData(importForm)});
        if (dashboard.hidden) return;
        importForm.reset();
        updateFileName();
        filterDate.value = "";
        notice("import-status", `Pievienoti ${result.inserted}, atjaunināti ${result.updated}, bez izmaiņām ${result.unchanged}.`);
        notice("records-feedback");
        await loadDishes();
    } catch (error) {
        showAdminError("import-status", error);
    } finally {
        submit.disabled = false;
    }
});

csvFile.addEventListener("change", updateFileName);

// Сохраняем латышские сообщения об обязательных полях и датах при любом языке браузера.
for (const [field, message] of [
    [byId("username"), "Ievadiet lietotājvārdu."],
    [byId("password"), "Ievadiet paroli."],
    [filterDate, "Ievadiet derīgu datumu."],
    [dishDate, "Ievadiet derīgu datumu."],
    [dishName, "Ievadiet ēdiena nosaukumu."],
    [dishCategory, "Izvēlieties kategoriju."],
    [csvFile, "Izvēlieties CSV failu."]
]) {
    field.addEventListener("invalid", () => field.setCustomValidity(message));
    field.addEventListener("input", () => field.setCustomValidity(""));
    field.addEventListener("change", () => field.setCustomValidity(""));
    field.form?.addEventListener("reset", () => field.setCustomValidity(""));
}

void restoreSession();
