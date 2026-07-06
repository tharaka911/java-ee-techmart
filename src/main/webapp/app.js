const api = "api";
let currentUser = null;

async function request(path, options = {}) {
    const response = await fetch(`${api}${path}`, options);
    const responseText = await response.text();
    let data = {};

    if (responseText) {
        try {
            data = JSON.parse(responseText);
        } catch (error) {
            throw new Error(`Server returned an invalid response (HTTP ${response.status})`);
        }
    }

    if (!response.ok) {
        // An expired session returns 401. Move the interface back to guest mode.
        if (response.status === 401 && path !== "/auth/login") {
            currentUser = null;
            renderAuthentication();
        }
        throw new Error(data.error || `Request failed with HTTP ${response.status}`);
    }
    return data;
}

function jsonRequest(body) {
    return {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(body)
    };
}

function money(value) {
    return `$${Number(value).toFixed(2)}`;
}

// Escape database text before inserting it into an HTML template.
function escapeHtml(value) {
    const element = document.createElement("span");
    element.textContent = value ?? "";
    return element.innerHTML;
}

function showMessage(text) {
    const element = document.querySelector("#message");
    element.textContent = text;
    element.style.display = "block";
    setTimeout(() => element.style.display = "none", 3500);
}

function renderAuthentication() {
    const authenticated = currentUser !== null;
    document.querySelector("#auth-panel").hidden = authenticated;
    document.querySelector("#protected-content").hidden = !authenticated;
    document.querySelector("#session-state").innerHTML = authenticated
        ? `<span>Signed in as <strong>${escapeHtml(currentUser.username)}</strong></span><button id="logout">Logout</button>`
        : "<span>Browsing as guest</span>";

    if (authenticated) {
        document.querySelector("#logout").addEventListener("click", logout);
    }
}

async function loadSession() {
    const session = await request("/auth/me");
    currentUser = session.authenticated ? session : null;
    renderAuthentication();
}

async function login(event) {
    event.preventDefault();
    // Save the form before await. The browser clears event.currentTarget after
    // the synchronous event handler finishes.
    const formElement = event.currentTarget;
    const form = new FormData(formElement);

    try {
        currentUser = await request("/auth/login", jsonRequest({
            username: form.get("username"),
            password: form.get("password")
        }));
        formElement.reset();
        renderAuthentication();
        await Promise.all([loadProducts(), loadProtectedContent()]);
        document.querySelector("#protected-content").scrollIntoView({ behavior: "smooth" });
        showMessage(`Welcome, ${currentUser.username}`);
    } catch (error) {
        showMessage(error.message);
    }
}

async function register(event) {
    event.preventDefault();
    // Keep the form reference for use after the asynchronous API request.
    const formElement = event.currentTarget;
    const form = new FormData(formElement);

    try {
        currentUser = await request("/auth/register", jsonRequest({
            username: form.get("username"),
            email: form.get("email"),
            password: form.get("password")
        }));
        formElement.reset();
        renderAuthentication();
        await Promise.all([loadProducts(), loadProtectedContent()]);
        document.querySelector("#protected-content").scrollIntoView({ behavior: "smooth" });
        showMessage(`Account created for ${currentUser.username}`);
    } catch (error) {
        showMessage(error.message);
    }
}

async function logout() {
    try {
        await request("/auth/logout", { method: "POST" });
        currentUser = null;
        renderAuthentication();
        await loadProducts();
        showMessage("You are logged out");
    } catch (error) {
        showMessage(error.message);
    }
}

async function loadProducts() {
    const products = await request("/products");
    document.querySelector("#products").innerHTML = products.map(product => `
        <article class="card">
            <h3>${escapeHtml(product.name)}</h3>
            <p>${escapeHtml(product.description)}</p>
            <p><strong>${money(product.price)}</strong> · ${product.stockQuantity} in stock</p>
            <button onclick="addToCart(${product.id})"
                    ${product.stockQuantity === 0 ? "disabled" : ""}>
                ${currentUser ? "Add to cart" : "Login to buy"}
            </button>
        </article>`).join("");
}

async function addToCart(productId) {
    if (!currentUser) {
        document.querySelector("#auth-panel").scrollIntoView({ behavior: "smooth" });
        showMessage("Please log in before using the cart");
        return;
    }

    try {
        await request(`/cart/items/${productId}?quantity=1`, { method: "POST" });
        await loadCart();
        showMessage("Item added to the stateful cart");
    } catch (error) {
        showMessage(error.message);
    }
}

async function removeFromCart(productId) {
    try {
        await request(`/cart/items/${productId}`, { method: "DELETE" });
        await loadCart();
    } catch (error) {
        showMessage(error.message);
    }
}

async function loadCart() {
    const cart = await request("/cart");
    document.querySelector("#cart").innerHTML = cart.items.length === 0
        ? "Cart is empty."
        : `<table><thead><tr><th>Product</th><th>Qty</th><th>Subtotal</th><th></th></tr></thead><tbody>
           ${cart.items.map(item => `<tr><td>${escapeHtml(item.name)}</td><td>${item.quantity}</td><td>${money(item.subtotal)}</td><td><button class="secondary" onclick="removeFromCart(${item.productId})">Remove</button></td></tr>`).join("")}
           </tbody><tfoot><tr><th colspan="2">Total</th><th>${money(cart.total)}</th><th></th></tr></tfoot></table>`;
}

async function checkout() {
    const button = document.querySelector("#checkout");
    button.disabled = true;
    try {
        const order = await request("/cart/checkout", { method: "POST" });
        showMessage(`Order ${order.id} was queued. Waiting for asynchronous processing…`);
        await Promise.all([loadCart(), loadProducts()]);
        await waitForOrderCompletion(order.id);
        await loadMetrics();
        showMessage(`Order ${order.id} completed successfully`);
    } catch (error) {
        showMessage(error.message);
    } finally {
        button.disabled = false;
    }
}

async function loadOrders() {
    const orders = await request("/orders");
    document.querySelector("#orders").innerHTML = orders.length === 0
        ? "No orders yet."
        : `<table><thead><tr><th>ID</th><th>Status</th><th>Total</th><th>Created</th></tr></thead><tbody>
           ${orders.map(order => `<tr><td>${order.id}</td><td>${renderOrderStatus(order.status)}</td><td>${money(order.total)}</td><td>${escapeHtml(order.createdAt)}</td></tr>`).join("")}
           </tbody></table>`;
    return orders;
}

function renderOrderStatus(status) {
    const safeStatus = escapeHtml(status);
    const processing = status === "QUEUED" || status === "PROCESSING";
    return processing
        ? `<span class="order-status"><span class="spinner" aria-hidden="true"></span>${safeStatus}</span>`
        : `<span class="order-status">${safeStatus}</span>`;
}

function delay(milliseconds) {
    return new Promise(resolve => setTimeout(resolve, milliseconds));
}

/** Polls briefly so the UI can display the real database status transition. */
async function waitForOrderCompletion(orderId) {
    for (let attempt = 0; attempt < 20; attempt++) {
        const orders = await loadOrders();
        const order = orders.find(candidate => candidate.id === orderId);

        if (order?.status === "COMPLETED") {
            return;
        }
        if (order?.status === "FAILED") {
            throw new Error(`Order ${orderId} processing failed`);
        }

        await delay(500);
    }

    throw new Error(`Order ${orderId} is still processing. Use Refresh to check it again.`);
}

async function loadMetrics() {
    document.querySelector("#metrics").textContent = JSON.stringify(await request("/monitoring"), null, 2);
}

async function loadJndi() {
    document.querySelector("#jndi").textContent = JSON.stringify(await request("/jndi"), null, 2);
}

async function loadProtectedContent() {
    await Promise.all([loadCart(), loadOrders(), loadMetrics(), loadJndi()]);
}

async function refreshOrders() {
    try {
        await Promise.all([loadOrders(), loadMetrics()]);
    } catch (error) {
        showMessage(error.message);
    }
}

async function start() {
    try {
        await loadSession();
        await loadProducts();
        if (currentUser) {
            await loadProtectedContent();
        }
    } catch (error) {
        showMessage(error.message);
    }
}

document.querySelector("#login-form").addEventListener("submit", login);
document.querySelector("#register-form").addEventListener("submit", register);
document.querySelector("#checkout").addEventListener("click", checkout);
document.querySelector("#refresh-orders").addEventListener("click", refreshOrders);
start();
