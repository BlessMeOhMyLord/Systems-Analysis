"use strict";

const byId = id => document.getElementById(id);
const money = new Intl.NumberFormat("ru-RU", { style: "currency", currency: "RUB", maximumFractionDigits: 2 });
const dateTime = new Intl.DateTimeFormat("ru-RU", { dateStyle: "short", timeStyle: "short" });
const statuses = {
    NEW: "Новый", PREPARING: "Готовится", READY: "Готов", COMPLETED: "Выдан", CANCELLED: "Отменён"
};
const nextStatus = {
    NEW: ["PREPARING", "Начать готовить"],
    PREPARING: ["READY", "Отметить готовность"],
    READY: ["COMPLETED", "Отметить выдачу"]
};

let session = null;
let menu = [];
let cart = new Map();
let placingOrder = false;
let ordersRequest = 0;
let cancelOrderId = null;
const changingOrders = new Set();

function node(tag, text, className) {
    const element = document.createElement(tag);
    if (text !== undefined) element.textContent = text;
    if (className) element.className = className;
    return element;
}

function button(text, onClick, className) {
    const element = node("button", text, className);
    element.type = "button";
    element.addEventListener("click", onClick);
    return element;
}

function feedback(message = "", isError = false) {
    const element = byId("feedback");
    element.textContent = message;
    element.hidden = !message;
    element.classList.toggle("error", isError);
}

async function api(path, { method = "GET", body, auth = session?.auth } = {}) {
    const headers = { Authorization: auth, "X-Requested-With": "XMLHttpRequest" };
    if (body !== undefined) headers["Content-Type"] = "application/json";

    let response;
    try {
        response = await fetch(path, {
            method, headers, body: body === undefined ? undefined : JSON.stringify(body), credentials: "omit"
        });
    } catch {
        throw new Error("Не удалось связаться с сервером. Повторите попытку.");
    }
    if (response.ok) return response.json();

    const problem = await response.json().catch(() => ({}));
    const messages = { 401: "Проверьте логин и пароль.", 403: "У этой учётной записи нет доступа." };
    throw new Error(messages[response.status] || problem.detail || "Запрос завершился ошибкой.");
}

function toggleScreen(screen) {
    for (const name of ["login", "menu", "orders"]) byId(name + "-screen").hidden = name !== screen;
    for (const name of ["menu", "orders"]) {
        const tab = byId("show-" + name);
        if (name === screen) tab.setAttribute("aria-current", "page");
        else tab.removeAttribute("aria-current");
    }
    byId("navigation").hidden = !session;
    byId("show-menu").hidden = session?.role === "EMPLOYEE";
}

byId("login-form").addEventListener("submit", async event => {
    event.preventDefault();
    const submit = byId("login-submit");
    const error = byId("login-error");
    submit.disabled = true;
    error.hidden = true;
    try {
        const login = byId("login").value.trim();
        if (login.includes(":")) throw new Error("Проверьте логин.");
        const bytes = new TextEncoder().encode(login + ":" + byId("password").value);
        const auth = "Basic " + btoa(Array.from(bytes, byte => String.fromCharCode(byte)).join(""));
        const profile = await api("/api/me", { auth });
        session = { ...profile, auth };
        byId("login-form").reset();
        const staff = session.role === "EMPLOYEE";
        byId("show-orders").textContent = staff ? "Заказы кафе" : "Мои заказы";
        byId("orders-title").textContent = byId("show-orders").textContent;
        if (staff) openOrders();
        else openMenu();
    } catch (e) {
        error.textContent = e.message;
        error.hidden = false;
    } finally {
        submit.disabled = false;
    }
});

byId("logout").addEventListener("click", () => {
    session = null;
    cart = new Map();
    menu = [];
    placingOrder = false;
    changingOrders.clear();
    byId("orders-list").replaceChildren();
    byId("cancel-dialog").close();
    feedback();
    toggleScreen("login");
    byId("login").focus();
});

async function openMenu() {
    const user = session;
    feedback();
    toggleScreen("menu");
    byId("menu-list").replaceChildren(node("p", "Загружаем меню…", "muted"));
    renderCart();
    try {
        const available = await api("/api/menu");
        if (session !== user) return;
        menu = available;
        const ids = new Set(menu.map(item => item.id));
        for (const id of cart.keys()) if (!ids.has(id)) cart.delete(id);
        renderMenu();
        renderCart();
    } catch (e) {
        if (session !== user) return;
        byId("menu-list").replaceChildren(button("Повторить загрузку меню", openMenu, "secondary"));
        feedback(e.message, true);
    }
}

function renderMenu() {
    const cards = menu.map(item => {
        const heading = node("div");
        heading.append(node("h3", item.name), node("p", money.format(item.price), "muted"));

        const quantity = node("div", undefined, "quantity");
        const minus = button("−", () => change(-1), "secondary");
        const plus = button("+", () => change(1), "secondary");
        const count = node("span");
        count.setAttribute("aria-live", "polite");
        minus.setAttribute("aria-label", "Убрать: " + item.name);
        plus.setAttribute("aria-label", "Добавить: " + item.name);

        function update() {
            const value = cart.get(item.id) ?? 0;
            count.textContent = value;
            minus.disabled = value === 0 || placingOrder;
            plus.disabled = value === 99 || placingOrder;
        }

        function change(delta) {
            const value = (cart.get(item.id) ?? 0) + delta;
            if (value === 0) cart.delete(item.id);
            else cart.set(item.id, value);
            update();
            renderCart();
        }

        update();
        quantity.append(minus, count, plus);
        const card = node("article", undefined, "meal");
        card.append(heading, quantity);
        return card;
    });
    byId("menu-list").replaceChildren(...(cards.length ? cards : [node("p", "Сейчас меню пусто.", "muted")]));
}

function renderCart() {
    const lines = [];
    let totalKopecks = 0;
    for (const item of menu) {
        const quantity = cart.get(item.id);
        if (!quantity) continue;
        const kopecks = Math.round(item.price * 100) * quantity;
        const line = node("li");
        line.append(node("span", item.name + " × " + quantity), node("span", money.format(kopecks / 100)));
        lines.push(line);
        totalKopecks += kopecks;
    }
    byId("cart-items").replaceChildren(...(lines.length ? lines : [node("li", "Корзина пуста.", "muted")]));
    byId("cart-total").textContent = money.format(totalKopecks / 100);
    byId("place-order").disabled = !lines.length || placingOrder;
}

byId("place-order").addEventListener("click", async () => {
    const user = session;
    placingOrder = true;
    feedback();
    renderMenu();
    renderCart();
    try {
        const items = Array.from(cart, ([menuId, quantity]) => ({ menuId, quantity }));
        const order = await api("/api/orders", { method: "POST", body: { items } });
        if (session !== user) return;
        cart.clear();
        openOrders();
        feedback("Заказ " + shortId(order.id) + " оформлен.");
    } catch (e) {
        if (session === user) feedback(e.message, true);
    } finally {
        if (session === user) {
            placingOrder = false;
            renderMenu();
            renderCart();
        }
    }
});

function shortId(id) {
    return "№ " + id.slice(0, 8).toUpperCase();
}

function openOrders() {
    feedback();
    toggleScreen("orders");
    byId("notification-error").hidden = true;
    byId("orders-list").replaceChildren(node("p", "Загружаем заказы…", "muted"));
    byId("orders-title").focus();
    loadOrders();
}

async function loadOrders() {
    const user = session;
    const requestId = ++ordersRequest;
    const staff = user.role === "EMPLOYEE";
    const [orders, notifications] = await Promise.allSettled([
        api("/api/orders"), staff ? Promise.resolve([]) : api("/api/notifications")
    ]);
    if (session !== user || requestId !== ordersRequest || byId("orders-screen").hidden) return;

    if (orders.status === "rejected") {
        byId("orders-list").replaceChildren(node("p", orders.reason.message, "error"));
        return;
    }
    const error = byId("notification-error");
    error.hidden = notifications.status === "fulfilled";
    error.textContent = error.hidden ? "" : notifications.reason.message;

    const byOrder = new Map((notifications.value ?? []).map(item => [item.orderId, item]));
    const cards = orders.value.map(order => renderOrder(order, byOrder.get(order.id), staff));
    byId("orders-list").replaceChildren(...(cards.length ? cards : [node("p", "Заказов пока нет.", "muted")]));
}

function renderOrder(order, notification, staff) {
    const card = node("article", undefined, "order");
    const header = node("div", undefined, "order-head");
    const title = node("h2", "Заказ " + shortId(order.id));
    title.title = order.id;
    const badge = node("span", statuses[order.status], "status");
    badge.dataset.status = order.status;
    header.append(title, badge);

    const stamp = node("time", dateTime.format(new Date(order.createdAt)), "muted");
    stamp.dateTime = order.createdAt;
    const summary = node("div", undefined, "order-summary");
    const items = node("ul", undefined, "order-items");
    items.append(...order.items.map(item =>
        node("li", item.name + " × " + item.quantity + " · " + money.format(item.unitPrice * item.quantity))));
    summary.append(items, node("strong", money.format(order.totalAmount)));
    card.append(header, stamp, summary);

    const note = notification?.message || order.cancellationReason;
    if (note) {
        const text = notification ? note : "Причина отмены: " + note;
        card.append(node("p", text, "order-note" + (order.status === "CANCELLED" ? " cancelled" : "")));
    }

    if (staff && nextStatus[order.status]) {
        const [status, label] = nextStatus[order.status];
        const actions = node("div", undefined, "actions");
        actions.append(button(label, () => changeStatus(order.id, status)));
        if (order.status === "NEW" || order.status === "PREPARING") {
            actions.append(button("Отменить", () => openCancel(order.id), "secondary cancel-action"));
        }
        for (const action of actions.children) action.disabled = changingOrders.has(order.id);
        card.append(actions);
    }
    return card;
}

function openCancel(id) {
    cancelOrderId = id;
    byId("cancel-title").textContent = "Отмена заказа " + shortId(id);
    byId("cancel-form").reset();
    byId("reason").setCustomValidity("");
    byId("cancel-submit").disabled = false;
    byId("cancel-error").hidden = true;
    byId("cancel-dialog").showModal();
    byId("reason").focus();
}

async function changeStatus(id, status, reason) {
    if (changingOrders.has(id)) return;
    const user = session;
    const cancelling = status === "CANCELLED";
    changingOrders.add(id);
    if (cancelling) byId("cancel-submit").disabled = true;
    feedback();
    try {
        await api("/api/orders/" + id + "/status", { method: "PATCH", body: { status, reason } });
        if (session !== user) return;
        if (cancelling) byId("cancel-dialog").close();
        feedback("Статус заказа " + shortId(id) + " обновлён.");
    } catch (e) {
        if (session !== user) return;
        if (cancelling && byId("cancel-dialog").open && cancelOrderId === id) {
            byId("cancel-error").textContent = e.message;
            byId("cancel-error").hidden = false;
        } else {
            feedback(e.message, true);
        }
    } finally {
        if (session === user) {
            changingOrders.delete(id);
            byId("cancel-submit").disabled = false;
            loadOrders();
        }
    }
}

byId("cancel-form").addEventListener("submit", event => {
    event.preventDefault();
    const reason = byId("reason");
    if (!reason.value.trim()) {
        reason.setCustomValidity("Укажите причину отмены.");
        reason.reportValidity();
        return;
    }
    changeStatus(cancelOrderId, "CANCELLED", reason.value.trim());
});

byId("reason").addEventListener("input", event => event.target.setCustomValidity(""));
byId("cancel-back").addEventListener("click", () => byId("cancel-dialog").close());
byId("show-menu").addEventListener("click", openMenu);
byId("show-orders").addEventListener("click", openOrders);
byId("refresh").addEventListener("click", loadOrders);
setInterval(() => {
    if (session?.role === "CUSTOMER" && !byId("orders-screen").hidden) loadOrders();
}, 5000);
