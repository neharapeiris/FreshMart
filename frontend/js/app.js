(() => {
    "use strict";

    const pageTitle = document.querySelector("#page-title");
    const pageDescription = document.querySelector("#page-description");
    const dashboardView = document.querySelector('[data-page="dashboard"]');
    const productsView = document.querySelector('[data-page="products"]');
    const catalogueView = document.querySelector('[data-page="catalogue"]');
    const customersView = document.querySelector('[data-page="customers"]');
    const ordersView = document.querySelector('[data-page="orders"]');
    const notificationsView = document.querySelector('[data-page="notifications"]');
    const placeholderView = document.querySelector('[data-page="placeholder"]');
    const placeholderTitle = document.querySelector("#placeholder-title");
    const placeholderDescription = document.querySelector("#placeholder-description");
    const navItems = [...document.querySelectorAll("[data-view]")];
    const sidebar = document.querySelector("#sidebar");
    const menuToggle = document.querySelector("[data-menu-toggle]");
    const notificationToggle = document.querySelector("[data-notification-toggle]");
    const notificationPopover = document.querySelector("#notification-popover");
    const toastRegion = document.querySelector("[data-toast]");
    const searchForm = document.querySelector("[data-search-form]");
    const searchInput = document.querySelector("#global-search");

    const views = {
        dashboard: {
            title: "Dashboard",
            description: "A clear view of your grocery delivery operations."
        },
        products: {
            title: "Products",
            description: "Manage product details, pricing, and stock availability."
        },
        catalogue: {
            title: "Shop catalogue",
            description: "Browse products and prepare a stock-aware shopping cart."
        },
        customers: {
            title: "Customers",
            description: "Register and maintain FreshMart customer accounts."
        },
        orders: {
            title: "Orders",
            description: "Review and update order status through the permitted lifecycle."
        },
        inventory: {
            title: "Inventory",
            description: "Stock information will appear when inventory data is available."
        },
        notifications: {
            title: "Notifications",
            description: "Review saved order status updates for a selected customer account."
        },
        settings: {
            title: "Settings",
            description: "Store settings are not connected to the backend yet."
        }
    };

    let toastTimer;

    function showToast(message) {
        window.clearTimeout(toastTimer);
        toastRegion.replaceChildren();
        const toast = document.createElement("div");
        toast.className = "toast";
        toast.setAttribute("role", "status");
        toast.textContent = message;
        toastRegion.append(toast);
        toastTimer = window.setTimeout(() => toast.remove(), 3600);
    }

    function closeSidebar() {
        document.body.classList.remove("sidebar-open");
        menuToggle.setAttribute("aria-expanded", "false");
        menuToggle.setAttribute("aria-label", "Open navigation");
    }

    function closeNotifications() {
        notificationPopover.hidden = true;
        notificationToggle.setAttribute("aria-expanded", "false");
    }

    function selectView(viewName) {
        const view = views[viewName];
        if (!view) return;

        pageTitle.textContent = view.title;
        pageDescription.textContent = view.description;
        dashboardView.hidden = viewName !== "dashboard";
        productsView.hidden = viewName !== "products";
        catalogueView.hidden = viewName !== "catalogue";
        customersView.hidden = viewName !== "customers";
        ordersView.hidden = viewName !== "orders";
        notificationsView.hidden = viewName !== "notifications";
        placeholderView.hidden = viewName === "dashboard"
            || viewName === "products" || viewName === "catalogue"
            || viewName === "customers" || viewName === "orders"
            || viewName === "notifications";

        if (viewName !== "dashboard" && viewName !== "products"
                && viewName !== "catalogue" && viewName !== "customers"
                && viewName !== "orders" && viewName !== "notifications") {
            placeholderTitle.textContent = `${view.title} is not connected yet`;
            placeholderDescription.textContent =
                "The backend currently provides a health check only. No store records are being displayed here.";
        }

        navItems.forEach((item) => {
            const isActive = item.dataset.view === viewName;
            item.classList.toggle("is-active", isActive && item.classList.contains("nav-link"));
            if (isActive && item.classList.contains("nav-link")) {
                item.setAttribute("aria-current", "page");
            } else {
                item.removeAttribute("aria-current");
            }
        });

        if (window.location.hash !== `#${viewName}`) {
            window.history.replaceState(null, "", `#${viewName}`);
        }
        closeSidebar();
        closeNotifications();
        if (viewName === "dashboard") loadDashboard();
        if (viewName === "products") loadProducts();
        if (viewName === "catalogue") loadCatalogue();
        if (viewName === "customers") loadCustomers();
        if (viewName === "orders") loadOrders();
        if (viewName === "notifications") loadNotifications();
    }

    navItems.forEach((item) => {
        item.addEventListener("click", (event) => {
            event.preventDefault();
            selectView(item.dataset.view);
        });
    });

    menuToggle.addEventListener("click", () => {
        const isOpen = document.body.classList.toggle("sidebar-open");
        menuToggle.setAttribute("aria-expanded", String(isOpen));
        menuToggle.setAttribute("aria-label", isOpen ? "Close navigation" : "Open navigation");
    });

    document.querySelector("[data-close-sidebar]").addEventListener("click", closeSidebar);

    notificationToggle.addEventListener("click", (event) => {
        event.stopPropagation();
        const isOpening = notificationPopover.hidden;
        notificationPopover.hidden = !isOpening;
        notificationToggle.setAttribute("aria-expanded", String(isOpening));
    });

    document.querySelector("[data-open-notifications]").addEventListener("click", () => {
        selectView("notifications");
    });

    document.addEventListener("click", (event) => {
        if (!notificationPopover.hidden
                && !notificationPopover.contains(event.target)
                && !notificationToggle.contains(event.target)) {
            closeNotifications();
        }
    });

    document.addEventListener("keydown", (event) => {
        if (event.key === "Escape") {
            closeNotifications();
            closeSidebar();
            searchInput.blur();
        }
        if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === "k") {
            event.preventDefault();
            searchInput.focus();
        }
    });

    searchForm.addEventListener("submit", (event) => {
        event.preventDefault();
        if (searchInput.value.trim()) {
            showToast("Search is unavailable until a data search API is connected.");
        }
    });

    document.querySelector(".profile-button").addEventListener("click", () => {
        showToast("Administrator profile options are not connected yet.");
    });

    async function checkBackend() {
        const statusPill = document.querySelector("#health-status");
        const statusText = statusPill.querySelector("[data-health-text]");

        try {
            const response = await fetch("/api/health", {
                method: "GET",
                headers: { Accept: "application/json" },
                cache: "no-store"
            });
            if (!response.ok) throw new Error("Health endpoint did not return success.");

            const health = await response.json();
            if (health.status !== "UP" || health.application !== "FreshMart") {
                throw new Error("Unexpected health response.");
            }

            statusPill.classList.remove("is-checking", "is-offline");
            statusPill.classList.add("is-online");
            statusText.textContent = "Backend connected";
        } catch {
            statusPill.classList.remove("is-checking", "is-online");
            statusPill.classList.add("is-offline");
            statusText.textContent = "Backend unavailable";
        }
    }

    checkBackend();
    document.addEventListener("visibilitychange", () => {
        if (document.visibilityState === "visible") checkBackend();
    });

    // Product management uses only the product API exposed by the Java server.
    const productTableBody = document.querySelector("#product-table-body");
    const productFeedback = document.querySelector("#product-feedback");
    const productResultCount = document.querySelector("#product-result-count");
    const productSearchForm = document.querySelector("[data-product-search]");
    const productSearchInput = document.querySelector("#product-search-input");
    const categoryFilter = document.querySelector("#product-category-filter");
    const productDialog = document.querySelector("#product-dialog");
    const productForm = document.querySelector("#product-form");
    const stockDialog = document.querySelector("#stock-dialog");
    const stockForm = document.querySelector("#stock-form");
    const productFormError = document.querySelector("#product-form-error");
    const stockFormError = document.querySelector("#stock-form-error");
    const productQuantityInput = document.querySelector("#product-quantity");
    const productStatusSelect = document.querySelector("#product-status");
    const stockQuantityInput = document.querySelector("#stock-quantity");
    const stockStatusSelect = document.querySelector("#stock-status");
    const products = new Map();
    const currencyFormatter = new Intl.NumberFormat("en-LK", {
        style: "currency",
        currency: "LKR",
        minimumFractionDigits: 2,
        maximumFractionDigits: 2
    });
    const categoryNames = {
        VEGETABLES: "Vegetables",
        FRUITS: "Fruits",
        DAIRY: "Dairy",
        HOUSEHOLD_ESSENTIALS: "Household Essentials"
    };
    const stockNames = {
        IN_STOCK: "In stock",
        LOW_STOCK: "Low stock",
        OUT_OF_STOCK: "Out of stock"
    };
    let productLoadVersion = 0;
    let productSearchTimer;
    let selectedStockProductId = null;

    function setProductFeedback(message, state = "info") {
        productFeedback.textContent = message;
        productFeedback.className = `product-feedback ${state}`;
        productFeedback.hidden = !message;
    }

    function productEmptyRow(message, detail, state = "empty") {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 6;
        const empty = document.createElement("div");
        empty.className = `product-empty ${state}`;
        const icon = document.createElement("span");
        icon.className = "empty-icon";
        icon.setAttribute("aria-hidden", "true");
        icon.innerHTML = '<svg viewBox="0 0 24 24"><path d="M4 8.5 12 4l8 4.5v9L12 22l-8-4.5v-9Z"/><path d="m4.5 8.8 7.5 4.3 7.5-4.3M12 13v8.5"/></svg>';
        const heading = document.createElement("strong");
        heading.textContent = message;
        const description = document.createElement("p");
        description.textContent = detail;
        empty.append(icon, heading, description);
        cell.append(empty);
        row.append(cell);
        return row;
    }

    async function productApi(url, options = {}) {
        const headers = new Headers(options.headers || {});
        if (options.body) headers.set("Content-Type", "application/json");
        headers.set("Accept", "application/json");
        const response = await fetch(url, { ...options, headers });
        if (response.status === 204) return null;

        const contentType = response.headers.get("content-type") || "";
        const payload = contentType.includes("application/json")
            ? await response.json()
            : null;
        if (!response.ok) {
            throw new Error(payload?.error || `Request failed (${response.status}).`);
        }
        return payload;
    }

    const dashboardFeedback = document.querySelector("#dashboard-feedback");
    const dashboardSourceStatus = document.querySelector("#dashboard-source-status");
    const dashboardRecentBody = document.querySelector("#dashboard-recent-orders-body");
    const dashboardRecentCount = document.querySelector("#dashboard-recent-count");
    const dashboardInventorySummary = document.querySelector("#dashboard-inventory-summary");
    let dashboardLoadVersion = 0;

    function dashboardCount(value, label) {
        if (!Number.isSafeInteger(value) || value < 0) {
            throw new Error(`Dashboard returned an invalid ${label} count.`);
        }
        return value.toLocaleString();
    }

    function renderDashboardOrders(orders) {
        dashboardRecentBody.replaceChildren();
        if (orders.length === 0) {
            const row = document.createElement("tr");
            const cell = document.createElement("td");
            cell.colSpan = 5;
            const empty = document.createElement("div");
            empty.className = "empty-state table-empty";
            const title = document.createElement("strong");
            title.textContent = "No orders yet";
            const detail = document.createElement("p");
            detail.textContent = "New orders will appear here after checkout.";
            empty.append(title, detail);
            cell.append(empty);
            row.append(cell);
            dashboardRecentBody.append(row);
            return;
        }

        orders.forEach((order) => {
            const row = document.createElement("tr");
            row.append(
                makeCell(`#${order.orderId}`, "dashboard-order-id"),
                makeCell(order.customerName || "Customer unavailable"),
                makeCell(orderDateLabel(order.orderDate)),
                makeCell(""),
                makeCell(order.invoiceAvailable
                    ? currencyFormatter.format(Number(order.finalAmount))
                    : "Invoice unavailable")
            );
            row.cells[3].append(orderStatusBadge(order.status));
            dashboardRecentBody.append(row);
        });
    }

    function setDashboardUnavailable(message) {
        dashboardFeedback.textContent = message;
        dashboardFeedback.className = "dashboard-feedback error";
        dashboardFeedback.hidden = false;
        dashboardSourceStatus.lastChild.textContent = " Dashboard data unavailable";
        ["#dashboard-total-products", "#dashboard-total-customers", "#dashboard-total-orders",
            "#dashboard-out-of-stock", "#dashboard-in-stock", "#dashboard-low-stock",
            "#dashboard-inventory-out-of-stock", "#dashboard-total-units"]
            .forEach((selector) => {
                const element = document.querySelector(selector);
                element.textContent = "—";
                element.classList.add("pending");
            });
        document.querySelector("#dashboard-products-note").textContent = "Data unavailable";
        document.querySelector("#dashboard-customers-note").textContent = "Data unavailable";
        document.querySelector("#dashboard-orders-note").textContent = "Order status data unavailable";
        document.querySelector("#dashboard-stock-note").textContent = "Data unavailable";
        document.querySelectorAll("[data-dashboard-category]")
            .forEach((element) => { element.textContent = "Unavailable"; });
        dashboardRecentCount.textContent = "Unavailable";
        dashboardRecentBody.replaceChildren();
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 5;
        const error = document.createElement("div");
        error.className = "product-empty error";
        error.textContent = "Recent orders could not be loaded. Use Refresh to try again.";
        cell.append(error);
        row.append(cell);
        dashboardRecentBody.append(row);
        dashboardInventorySummary.setAttribute("aria-busy", "false");
        document.querySelector("#dashboard-inventory-status").lastChild.textContent =
            " Inventory data unavailable";
    }

    async function loadDashboard() {
        const requestVersion = ++dashboardLoadVersion;
        dashboardFeedback.hidden = true;
        dashboardSourceStatus.lastChild.textContent = " Loading database overview";
        ["#dashboard-total-products", "#dashboard-total-customers", "#dashboard-total-orders",
            "#dashboard-out-of-stock", "#dashboard-in-stock", "#dashboard-low-stock",
            "#dashboard-inventory-out-of-stock", "#dashboard-total-units"]
            .forEach((selector) => {
                const element = document.querySelector(selector);
                element.textContent = "…";
                element.classList.add("pending");
            });
        document.querySelectorAll("[data-dashboard-category]")
            .forEach((element) => { element.textContent = "Loading…"; });
        document.querySelector("#dashboard-inventory-status").lastChild.textContent =
            " Loading inventory";
        dashboardRecentCount.textContent = "Loading…";
        dashboardRecentBody.replaceChildren();
        const loadingRow = document.createElement("tr");
        const loadingCell = document.createElement("td");
        loadingCell.colSpan = 5;
        loadingCell.textContent = "Loading recent orders…";
        loadingRow.append(loadingCell);
        dashboardRecentBody.append(loadingRow);
        dashboardInventorySummary.setAttribute("aria-busy", "true");

        try {
            const overview = await productApi("/api/dashboard/overview");
            if (requestVersion !== dashboardLoadVersion) return;
            const stockCounts = overview.productCountsByStockStatus;
            const orderCounts = overview.orderCountsByStatus;
            const categoryCounts = overview.productCountsByCategory;
            if (!stockCounts || !orderCounts || !categoryCounts
                    || !Array.isArray(overview.recentOrders)) {
                throw new Error("Dashboard response is incomplete.");
            }

            const values = [
                ["#dashboard-total-products", overview.totalProducts, "product"],
                ["#dashboard-total-customers", overview.totalCustomers, "customer"],
                ["#dashboard-total-orders", overview.totalOrders, "order"],
                ["#dashboard-out-of-stock", stockCounts.OUT_OF_STOCK, "out-of-stock product"],
                ["#dashboard-in-stock", stockCounts.IN_STOCK, "in-stock product"],
                ["#dashboard-low-stock", stockCounts.LOW_STOCK, "low-stock product"],
                ["#dashboard-inventory-out-of-stock", stockCounts.OUT_OF_STOCK, "out-of-stock product"],
                ["#dashboard-total-units", overview.totalInventoryQuantity, "inventory unit"]
            ];
            values.forEach(([selector, value, label]) => {
                const element = document.querySelector(selector);
                element.textContent = dashboardCount(value, label);
                element.classList.remove("pending");
            });

            document.querySelector("#dashboard-products-note").textContent = "Across all categories";
            document.querySelector("#dashboard-customers-note").textContent = "Registered customer accounts";
            const placed = dashboardCount(orderCounts.PLACED, "placed order");
            const dispatched = dashboardCount(orderCounts.OUT_FOR_DELIVERY, "out-for-delivery order");
            document.querySelector("#dashboard-orders-note").textContent =
                `${placed} placed · ${dispatched} out for delivery`;
            document.querySelector("#dashboard-stock-note").textContent = "Not available for ordering";
            document.querySelectorAll("[data-dashboard-category]").forEach((element) => {
                const count = dashboardCount(categoryCounts[element.dataset.dashboardCategory],
                    "category product");
                element.textContent = `${count} ${Number(categoryCounts[element.dataset.dashboardCategory]) === 1
                    ? "product" : "products"}`;
            });

            const inventoryStatus = document.querySelector("#dashboard-inventory-status");
            inventoryStatus.lastChild.textContent = " Live database stock";
            dashboardInventorySummary.setAttribute("aria-busy", "false");
            dashboardRecentCount.textContent = `${overview.recentOrders.length} recent`;
            renderDashboardOrders(overview.recentOrders);
            dashboardSourceStatus.lastChild.textContent = " Live database data";
        } catch (error) {
            if (requestVersion !== dashboardLoadVersion) return;
            setDashboardUnavailable(error.message || "Dashboard data could not be loaded.");
        }
    }

    function refreshDashboardIfVisible() {
        if (!dashboardView.hidden) loadDashboard();
    }

    document.querySelector("#refresh-dashboard-button").addEventListener("click", loadDashboard);

    function makeCell(text, className = "") {
        const cell = document.createElement("td");
        if (className) cell.className = className;
        cell.textContent = text;
        return cell;
    }

    function renderProduct(product) {
        const row = document.createElement("tr");
        row.dataset.productId = product.productId;

        const identity = document.createElement("td");
        identity.className = "product-identity";
        const name = document.createElement("strong");
        name.textContent = product.productName;
        const id = document.createElement("span");
        id.textContent = product.productId;
        identity.append(name, id);

        const stockCell = document.createElement("td");
        stockCell.className = "product-stock-quantity";
        const quantity = document.createElement("strong");
        quantity.textContent = String(product.stockQuantity);
        const unit = document.createElement("span");
        unit.textContent = product.stockQuantity === 1 ? "unit" : "units";
        stockCell.append(quantity, unit);

        const statusCell = document.createElement("td");
        const status = document.createElement("span");
        status.className = `stock-badge ${product.stockStatus.toLowerCase().replaceAll("_", "-")}`;
        const dot = document.createElement("i");
        dot.setAttribute("aria-hidden", "true");
        const statusText = document.createElement("span");
        statusText.textContent = stockNames[product.stockStatus] || product.stockStatus;
        status.append(dot, statusText);
        statusCell.append(status);

        const actions = document.createElement("td");
        actions.className = "product-actions-cell";
        const actionGroup = document.createElement("div");
        actionGroup.className = "row-actions";
        actionGroup.append(
            actionButton("Edit details", "edit", product.productId, pencilIcon()),
            actionButton("Update stock", "stock", product.productId, stockIcon()),
            actionButton("Delete product", "delete", product.productId, deleteIcon())
        );
        actions.append(actionGroup);

        row.append(
            identity,
            makeCell(categoryNames[product.category] || product.category),
            makeCell(currencyFormatter.format(Number(product.unitPrice)), "price-cell"),
            stockCell,
            statusCell,
            actions
        );
        return row;
    }

    function actionButton(label, action, productId, iconMarkup) {
        const button = document.createElement("button");
        button.type = "button";
        button.className = `row-action ${action}`;
        button.dataset.productAction = action;
        button.dataset.productId = productId;
        button.setAttribute("aria-label", `${label}: ${productId}`);
        button.title = label;
        button.innerHTML = iconMarkup;
        return button;
    }

    function pencilIcon() {
        return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m15 5 4 4M4 20l4-.8L19 8a2.1 2.1 0 0 0-3-3L5 16l-1 4Z"/></svg>';
    }

    function stockIcon() {
        return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7.5 12 3l8 4.5v9L12 21l-8-4.5v-9Z"/><path d="m4.5 7.8 7.5 4.2 7.5-4.2M12 12v9"/></svg>';
    }

    function deleteIcon() {
        return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M10 11v6M14 11v6M5 7l1 14h12l1-14M9 7V4h6v3"/></svg>';
    }

    function historyIcon() {
        return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 12a8 8 0 1 0 2.3-5.7L4 8.5"/><path d="M4 4v4.5h4.5M12 7v5l3.5 2"/></svg>';
    }

    async function loadProducts() {
        const version = ++productLoadVersion;
        const parameters = new URLSearchParams();
        const search = productSearchInput.value.trim();
        const category = categoryFilter.value;
        if (search) parameters.set("search", search);
        if (category) parameters.set("category", category);
        const query = parameters.toString();
        const endpoint = query ? `/api/products?${query}` : "/api/products";

        setProductFeedback("Loading product catalogue…", "loading");
        productResultCount.textContent = "Loading products";
        document.querySelector(".product-table").classList.remove("has-products");
        productTableBody.replaceChildren(productEmptyRow(
            "Loading products", "Fetching the latest catalogue data.", "loading"));

        try {
            const response = await productApi(endpoint);
            if (version !== productLoadVersion) return;
            if (!Array.isArray(response)) throw new Error("The product API returned an unexpected response.");

            products.clear();
            response.forEach((product) => products.set(product.productId, product));
            document.querySelector(".product-table").classList.toggle(
                "has-products", response.length > 0);
            productTableBody.replaceChildren();
            if (response.length === 0) {
                const filtered = Boolean(search || category);
                productTableBody.append(productEmptyRow(
                    filtered ? "No matching products" : "No products have been added yet",
                    filtered ? "Try a different search or category filter." : "Add a product to begin building the catalogue."
                ));
            } else {
                response.forEach((product) => productTableBody.append(renderProduct(product)));
            }
            productResultCount.textContent = `${response.length} ${response.length === 1 ? "product" : "products"}`;
            setProductFeedback("Product catalogue loaded.", "success");
            window.setTimeout(() => {
                if (productFeedback.textContent === "Product catalogue loaded.") {
                    productFeedback.hidden = true;
                }
            }, 1800);
        } catch (error) {
            if (version !== productLoadVersion) return;
            products.clear();
            productTableBody.replaceChildren(productEmptyRow(
                "Could not load products", error.message, "error"));
            productResultCount.textContent = "Catalogue unavailable";
            setProductFeedback(error.message, "error");
        }
    }

    function setStockOptions(quantityInput, statusSelect) {
        if (quantityInput.value === "") return;
        const isZero = Number(quantityInput.value) === 0;
        const outOfStockOption = statusSelect.querySelector('option[value="OUT_OF_STOCK"]');
        const availableOptions = [...statusSelect.options]
            .filter((option) => option.value !== "OUT_OF_STOCK");
        outOfStockOption.disabled = !isZero;
        availableOptions.forEach((option) => { option.disabled = isZero; });
        if (isZero) statusSelect.value = "OUT_OF_STOCK";
        else if (statusSelect.value === "OUT_OF_STOCK") statusSelect.value = "IN_STOCK";
    }

    function showFormError(element, message) {
        element.textContent = message;
        element.hidden = !message;
    }

    function openProductDialog(product = null) {
        productForm.reset();
        showFormError(productFormError, "");
        const isEditing = Boolean(product);
        productForm.dataset.mode = isEditing ? "edit" : "create";
        productForm.dataset.productId = product?.productId || "";
        document.querySelector("#product-dialog-title").textContent = isEditing
            ? "Edit product" : "Add product";
        document.querySelector("#product-dialog-description").textContent = isEditing
            ? "Update the catalogue details for this product."
            : "Enter the product details and current stock.";
        document.querySelector("#product-submit-button").textContent = isEditing
            ? "Save changes" : "Save product";
        const idInput = document.querySelector("#product-id");
        idInput.disabled = isEditing;
        idInput.required = !isEditing;
        document.querySelector("#product-id-field").hidden = isEditing;

        if (product) {
            document.querySelector("#product-name").value = product.productName;
            document.querySelector("#product-category").value = product.category;
            document.querySelector("#product-price").value = product.unitPrice;
            productQuantityInput.value = product.stockQuantity;
            productStatusSelect.value = product.stockStatus;
        } else {
            productStatusSelect.value = "IN_STOCK";
        }
        setStockOptions(productQuantityInput, productStatusSelect);
        productDialog.showModal();
        document.querySelector("#product-name").focus();
    }

    function openStockDialog(product) {
        selectedStockProductId = product.productId;
        stockForm.reset();
        showFormError(stockFormError, "");
        document.querySelector("#stock-product-label").textContent =
            `${product.productName} · ${product.productId}`;
        stockQuantityInput.value = product.stockQuantity;
        stockStatusSelect.value = product.stockStatus;
        setStockOptions(stockQuantityInput, stockStatusSelect);
        stockDialog.showModal();
        stockQuantityInput.focus();
    }

    function validStockForm(quantityInput, statusSelect) {
        const quantity = Number(quantityInput.value);
        if (!Number.isSafeInteger(quantity) || quantity < 0) {
            return "Stock quantity must be a nonnegative whole number.";
        }
        if (quantity === 0 && statusSelect.value !== "OUT_OF_STOCK") {
            return "A zero quantity must use Out of stock status.";
        }
        if (quantity > 0 && statusSelect.value === "OUT_OF_STOCK") {
            return "Out of stock status requires a zero quantity.";
        }
        return "";
    }

    document.querySelector("[data-add-product]").addEventListener("click", () => openProductDialog());
    document.querySelectorAll("[data-close-product-dialog]").forEach((button) => {
        button.addEventListener("click", () => productDialog.close());
    });
    document.querySelectorAll("[data-close-stock-dialog]").forEach((button) => {
        button.addEventListener("click", () => stockDialog.close());
    });

    productQuantityInput.addEventListener("input", () =>
        setStockOptions(productQuantityInput, productStatusSelect));
    stockQuantityInput.addEventListener("input", () =>
        setStockOptions(stockQuantityInput, stockStatusSelect));

    productForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        showFormError(productFormError, "");
        if (!productForm.reportValidity()) return;

        const quantityError = validStockForm(productQuantityInput, productStatusSelect);
        if (quantityError) {
            showFormError(productFormError, quantityError);
            return;
        }
        const price = Number(document.querySelector("#product-price").value);
        if (!Number.isFinite(price) || price <= 0) {
            showFormError(productFormError, "Unit price must be greater than zero.");
            return;
        }

        const isEditing = productForm.dataset.mode === "edit";
        const payload = {
            productName: document.querySelector("#product-name").value.trim(),
            category: document.querySelector("#product-category").value,
            unitPrice: Number(document.querySelector("#product-price").value),
            stockQuantity: Number(productQuantityInput.value),
            stockStatus: productStatusSelect.value
        };
        if (!isEditing) {
            payload.productId = document.querySelector("#product-id").value.trim();
        }
        const productId = productForm.dataset.productId;
        const submitButton = document.querySelector("#product-submit-button");
        submitButton.disabled = true;
        submitButton.textContent = "Saving…";
        try {
            await productApi(isEditing
                ? `/api/products/${encodeURIComponent(productId)}`
                : "/api/products", {
                    method: isEditing ? "PUT" : "POST",
                    body: JSON.stringify(payload)
                });
            productDialog.close();
            showToast(isEditing ? "Product updated." : "Product created.");
            await loadProducts();
            refreshDashboardIfVisible();
        } catch (error) {
            showFormError(productFormError, error.message);
        } finally {
            submitButton.disabled = false;
            submitButton.textContent = isEditing ? "Save changes" : "Save product";
        }
    });

    stockForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        showFormError(stockFormError, "");
        if (!stockForm.reportValidity()) return;
        const quantityError = validStockForm(stockQuantityInput, stockStatusSelect);
        if (quantityError) {
            showFormError(stockFormError, quantityError);
            return;
        }

        const button = document.querySelector("#stock-submit-button");
        button.disabled = true;
        button.textContent = "Saving…";
        try {
            await productApi(
                `/api/products/${encodeURIComponent(selectedStockProductId)}/stock`, {
                    method: "PATCH",
                    body: JSON.stringify({
                        stockQuantity: Number(stockQuantityInput.value),
                        stockStatus: stockStatusSelect.value
                    })
                }
            );
            stockDialog.close();
            showToast("Stock details updated.");
            await loadProducts();
            refreshDashboardIfVisible();
        } catch (error) {
            showFormError(stockFormError, error.message);
        } finally {
            button.disabled = false;
            button.textContent = "Save stock";
        }
    });

    productTableBody.addEventListener("click", async (event) => {
        const button = event.target.closest("[data-product-action]");
        if (!button) return;
        const product = products.get(button.dataset.productId);
        if (!product) return;

        if (button.dataset.productAction === "edit") {
            openProductDialog(product);
        } else if (button.dataset.productAction === "stock") {
            openStockDialog(product);
        } else if (button.dataset.productAction === "delete") {
            const confirmed = window.confirm(
                `Delete “${product.productName}” (${product.productId})? This cannot be undone.`);
            if (!confirmed) return;
            button.disabled = true;
            try {
                await productApi(`/api/products/${encodeURIComponent(product.productId)}`, {
                    method: "DELETE"
                });
                showToast("Product deleted.");
                await loadProducts();
                refreshDashboardIfVisible();
            } catch (error) {
                setProductFeedback(error.message, "error");
            } finally {
                button.disabled = false;
            }
        }
    });

    productSearchForm.addEventListener("submit", (event) => event.preventDefault());
    productSearchInput.addEventListener("input", () => {
        window.clearTimeout(productSearchTimer);
        productSearchTimer = window.setTimeout(loadProducts, 250);
    });
    categoryFilter.addEventListener("change", loadProducts);
    document.querySelector("[data-clear-product-filters]").addEventListener("click", () => {
        window.clearTimeout(productSearchTimer);
        productSearchInput.value = "";
        categoryFilter.value = "";
        loadProducts();
    });
    document.querySelector("[data-refresh-products]").addEventListener("click", loadProducts);

    // Customer account management uses the customer API on the same Java server.
    const customerTableBody = document.querySelector("#customer-table-body");
    const customerFeedback = document.querySelector("#customer-feedback");
    const customerResultCount = document.querySelector("#customer-result-count");
    const customerSearchForm = document.querySelector("[data-customer-search]");
    const customerSearchInput = document.querySelector("#customer-search-input");
    const customerDialog = document.querySelector("#customer-dialog");
    const customerForm = document.querySelector("#customer-form");
    const customerFormError = document.querySelector("#customer-form-error");
    const customers = new Map();
    let customerLoadVersion = 0;
    let customerSearchTimer;

    function setCustomerFeedback(message, state = "info") {
        customerFeedback.textContent = message;
        customerFeedback.className = `product-feedback ${state}`;
        customerFeedback.hidden = !message;
    }

    function customerEmptyRow(title, detail, state = "empty") {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 7;
        const empty = document.createElement("div");
        empty.className = `product-empty ${state}`;
        const heading = document.createElement("strong");
        heading.textContent = title;
        const description = document.createElement("p");
        description.textContent = detail;
        empty.append(heading, description);
        cell.append(empty);
        row.append(cell);
        return row;
    }

    function renderCustomer(customer) {
        const row = document.createElement("tr");
        row.dataset.customerId = String(customer.customerId);
        row.append(
            makeCell(String(customer.customerId), "customer-id-cell"),
            makeCell(customer.nic),
            makeCell(customer.fullName, "customer-name-cell"),
            makeCell(customer.contactNumber),
            makeCell(customer.email),
            makeCell(customer.deliveryAddress, "customer-address-cell")
        );
        const actions = document.createElement("td");
        actions.className = "product-actions-cell";
        const actionGroup = document.createElement("div");
        actionGroup.className = "row-actions";
        actionGroup.append(
            actionButton("Edit customer", "edit", String(customer.customerId), pencilIcon()),
            actionButton("View order history", "history", String(customer.customerId), historyIcon()),
            actionButton("Delete customer", "delete", String(customer.customerId), deleteIcon())
        );
        actions.append(actionGroup);
        row.append(actions);
        return row;
    }

    async function loadCustomers() {
        const version = ++customerLoadVersion;
        const search = customerSearchInput.value.trim();
        const endpoint = search
            ? `/api/customers?search=${encodeURIComponent(search)}`
            : "/api/customers";
        setCustomerFeedback("Loading customer accounts…", "loading");
        customerResultCount.textContent = "Loading customers";
        customerTableBody.replaceChildren(customerEmptyRow(
            "Loading customers", "Fetching customer account data.", "loading"));
        try {
            const response = await productApi(endpoint);
            if (version !== customerLoadVersion) return;
            if (!Array.isArray(response)) {
                throw new Error("The customer API returned an unexpected response.");
            }
            customers.clear();
            response.forEach((customer) => customers.set(String(customer.customerId), customer));
            customerTableBody.replaceChildren();
            if (response.length === 0) {
                const filtered = Boolean(search);
                customerTableBody.append(customerEmptyRow(
                    filtered ? "No matching customers" : "No customers have registered yet",
                    filtered ? "Try another search term." : "Register a customer to begin building the account list."
                ));
            } else {
                response.forEach((customer) => customerTableBody.append(renderCustomer(customer)));
            }
            customerResultCount.textContent = `${response.length} ${response.length === 1 ? "customer" : "customers"}`;
            setCustomerFeedback("Customer accounts loaded.", "success");
            window.setTimeout(() => {
                if (customerFeedback.textContent === "Customer accounts loaded.") {
                    customerFeedback.hidden = true;
                }
            }, 1800);
        } catch (error) {
            if (version !== customerLoadVersion) return;
            customers.clear();
            customerTableBody.replaceChildren(customerEmptyRow(
                "Could not load customers", error.message, "error"));
            customerResultCount.textContent = "Customer API unavailable";
            setCustomerFeedback(error.message, "error");
        }
    }

    function openCustomerDialog(customer = null) {
        customerForm.reset();
        customerFormError.textContent = "";
        customerFormError.hidden = true;
        customerForm.dataset.mode = customer ? "edit" : "create";
        customerForm.dataset.customerId = customer ? String(customer.customerId) : "";
        document.querySelector("#customer-dialog-title").textContent =
            customer ? "Edit customer" : "Register customer";
        document.querySelector("#customer-dialog-description").textContent = customer
            ? "Update the selected customer’s account and delivery information."
            : "Add the customer’s contact and delivery information.";
        document.querySelector("#customer-submit-button").textContent =
            customer ? "Save changes" : "Register customer";
        if (customer) {
            document.querySelector("#customer-nic").value = customer.nic;
            document.querySelector("#customer-name").value = customer.fullName;
            document.querySelector("#customer-contact").value = customer.contactNumber;
            document.querySelector("#customer-email").value = customer.email;
            document.querySelector("#customer-address").value = customer.deliveryAddress;
        }
        customerDialog.showModal();
        document.querySelector("#customer-nic").focus();
    }

    document.querySelector("[data-add-customer]").addEventListener("click", () => openCustomerDialog());
    document.querySelectorAll("[data-close-customer-dialog]").forEach((button) => {
        button.addEventListener("click", () => customerDialog.close());
    });
    customerSearchForm.addEventListener("submit", (event) => event.preventDefault());
    customerSearchInput.addEventListener("input", () => {
        window.clearTimeout(customerSearchTimer);
        customerSearchTimer = window.setTimeout(loadCustomers, 250);
    });
    document.querySelector("[data-clear-customer-search]").addEventListener("click", () => {
        window.clearTimeout(customerSearchTimer);
        customerSearchInput.value = "";
        loadCustomers();
    });
    document.querySelector("[data-refresh-customers]").addEventListener("click", loadCustomers);

    customerForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        customerFormError.textContent = "";
        customerFormError.hidden = true;
        if (!customerForm.reportValidity()) return;
        const contact = document.querySelector("#customer-contact").value.trim();
        const digitCount = (contact.match(/[0-9]/g) || []).length;
        if (!/^\+?[0-9][0-9() -]*$/.test(contact) || digitCount < 7 || digitCount > 15) {
            customerFormError.textContent = "Contact number must contain 7 to 15 digits and valid phone characters.";
            customerFormError.hidden = false;
            return;
        }
        const isEditing = customerForm.dataset.mode === "edit";
        const payload = {
            nic: document.querySelector("#customer-nic").value.trim(),
            fullName: document.querySelector("#customer-name").value.trim(),
            contactNumber: contact,
            deliveryAddress: document.querySelector("#customer-address").value.trim(),
            email: document.querySelector("#customer-email").value.trim()
        };
        const customerId = customerForm.dataset.customerId;
        const button = document.querySelector("#customer-submit-button");
        button.disabled = true;
        button.textContent = "Saving…";
        try {
            await productApi(isEditing
                ? `/api/customers/${encodeURIComponent(customerId)}`
                : "/api/customers", {
                    method: isEditing ? "PUT" : "POST",
                    body: JSON.stringify(payload)
                });
            customerDialog.close();
            showToast(isEditing ? "Customer updated." : "Customer registered.");
            await loadCustomers();
            refreshDashboardIfVisible();
        } catch (error) {
            customerFormError.textContent = error.message;
            customerFormError.hidden = false;
        } finally {
            button.disabled = false;
            button.textContent = isEditing ? "Save changes" : "Register customer";
        }
    });

    customerTableBody.addEventListener("click", async (event) => {
        const button = event.target.closest("[data-product-action]");
        if (!button) return;
        const customer = customers.get(button.dataset.productId);
        if (!customer) return;
        if (button.dataset.productAction === "history") {
            openCustomerHistory(customer);
            return;
        }
        if (button.dataset.productAction === "edit") {
            openCustomerDialog(customer);
            return;
        }
        if (button.dataset.productAction !== "delete") return;
        const confirmed = window.confirm(
            `Delete customer “${customer.fullName}” (ID ${customer.customerId})? Customers with existing orders cannot be deleted.`);
        if (!confirmed) return;
        button.disabled = true;
        try {
            await productApi(`/api/customers/${encodeURIComponent(customer.customerId)}`, {
                method: "DELETE"
            });
            showToast("Customer deleted.");
            await loadCustomers();
            refreshDashboardIfVisible();
        } catch (error) {
            setCustomerFeedback(error.message, "error");
        } finally {
            button.disabled = false;
        }
    });

    // Customer-facing browsing and cart preparation; this view never submits orders.
    const catalogueGrid = document.querySelector("#catalogue-grid");
    const catalogueFeedback = document.querySelector("#catalogue-feedback");
    const catalogueSearchForm = document.querySelector("[data-catalogue-search]");
    const catalogueSearchInput = document.querySelector("#catalogue-search-input");
    const catalogueCategoryButtons = [...document.querySelectorAll("[data-catalogue-category]")];
    const cartItems = document.querySelector("#cart-items");
    const cartEmpty = document.querySelector("#cart-empty");
    const cartItemCount = document.querySelector("#cart-item-count");
    const cartSubtotal = document.querySelector("#cart-subtotal");
    const openCheckoutButton = document.querySelector("#open-checkout-button");
    const productDetailsDialog = document.querySelector("#product-details-dialog");
    const catalogueProducts = new Map();
    const shoppingCart = new window.K2703107Cart();
    let catalogueCategory = "";
    let catalogueLoadVersion = 0;
    let catalogueSearchTimer;

    function setCatalogueFeedback(message, state = "info") {
        catalogueFeedback.textContent = message;
        catalogueFeedback.className = `product-feedback ${state}`;
        catalogueFeedback.hidden = !message;
    }

    function catalogueEmptyState(title, description, state = "empty") {
        const empty = document.createElement("div");
        empty.className = `product-empty ${state}`;
        const heading = document.createElement("strong");
        heading.textContent = title;
        const detail = document.createElement("p");
        detail.textContent = description;
        empty.append(heading, detail);
        return empty;
    }

    function productAvailable(product) {
        return product.stockStatus === "IN_STOCK" && product.stockQuantity > 0;
    }

    function catalogueCard(product) {
        const card = document.createElement("article");
        card.className = `catalogue-card${productAvailable(product) ? "" : " is-unavailable"}`;
        const placeholder = document.createElement("div");
        placeholder.className = "catalogue-placeholder";
        placeholder.setAttribute("aria-hidden", "true");
        placeholder.innerHTML = '<svg viewBox="0 0 48 48"><path d="M9 17h30l2 25H7l2-25Z"/><path d="M17 18v-5a7 7 0 0 1 14 0v5M16 28h16M18 34h12"/></svg>';
        const category = document.createElement("span");
        category.className = "catalogue-category-label";
        category.textContent = categoryNames[product.category] || product.category;
        const stock = document.createElement("span");
        stock.className = `stock-badge ${product.stockStatus.toLowerCase().replaceAll("_", "-")}`;
        stock.textContent = productAvailable(product)
            ? `In stock · ${product.stockQuantity} available`
            : product.stockStatus === "OUT_OF_STOCK" || product.stockQuantity === 0
                ? "Out of stock" : "Low stock · unavailable";
        const title = document.createElement("h3");
        title.textContent = product.productName;
        const id = document.createElement("p");
        id.className = "catalogue-product-id";
        id.textContent = product.productId;
        const price = document.createElement("strong");
        price.className = "catalogue-price";
        price.textContent = currencyFormatter.format(Number(product.unitPrice));
        const actions = document.createElement("div");
        actions.className = "catalogue-card-actions";
        const details = document.createElement("button");
        details.type = "button";
        details.className = "secondary-button catalogue-details-button";
        details.dataset.catalogueAction = "details";
        details.dataset.productId = product.productId;
        details.textContent = "Details";
        const add = document.createElement("button");
        add.type = "button";
        add.className = "primary-button catalogue-add-button";
        add.dataset.catalogueAction = "add";
        add.dataset.productId = product.productId;
        const quantity = shoppingCart.get(product.productId)?.quantity || 0;
        add.disabled = !productAvailable(product) || quantity >= product.stockQuantity;
        add.textContent = !productAvailable(product) ? "Unavailable"
            : quantity >= product.stockQuantity ? "Stock limit reached" : "Add to cart";
        actions.append(details, add);
        card.append(placeholder, category, stock, title, id, price, actions);
        return card;
    }

    async function loadCatalogue() {
        const version = ++catalogueLoadVersion;
        const parameters = new URLSearchParams();
        const search = catalogueSearchInput.value.trim();
        if (catalogueCategory) parameters.set("category", catalogueCategory);
        if (search) parameters.set("search", search);
        const query = parameters.toString();
        setCatalogueFeedback("Loading catalogue…", "loading");
        catalogueGrid.replaceChildren(catalogueEmptyState(
            "Loading products", "Fetching current product and stock information.", "loading"));
        try {
            const products = await productApi(query ? `/api/catalogue?${query}` : "/api/catalogue");
            if (version !== catalogueLoadVersion) return;
            if (!Array.isArray(products)) throw new Error("The catalogue API returned an unexpected response.");
            catalogueProducts.clear();
            products.forEach((product) => {
                catalogueProducts.set(product.productId, product);
                shoppingCart.syncProduct(product);
            });
            catalogueGrid.replaceChildren();
            if (products.length === 0) {
                catalogueGrid.append(catalogueEmptyState(
                    search || catalogueCategory ? "No matching products" : "No products are listed yet",
                    "Try another search or category. Products appear here when they are added to the catalogue."
                ));
            } else {
                products.forEach((product) => catalogueGrid.append(catalogueCard(product)));
            }
            setCatalogueFeedback("Catalogue updated with current stock availability.", "success");
            window.setTimeout(() => {
                if (catalogueFeedback.textContent === "Catalogue updated with current stock availability.") {
                    catalogueFeedback.hidden = true;
                }
            }, 1800);
            renderCart();
        } catch (error) {
            if (version !== catalogueLoadVersion) return;
            catalogueGrid.replaceChildren(catalogueEmptyState(
                "Could not load the catalogue", error.message, "error"));
            setCatalogueFeedback(error.message, "error");
        }
    }

    function updateCatalogueAddButtons() {
        catalogueGrid.querySelectorAll('[data-catalogue-action="add"]').forEach((button) => {
            const product = catalogueProducts.get(button.dataset.productId);
            if (!product) return;
            const quantity = shoppingCart.get(product.productId)?.quantity || 0;
            button.disabled = !productAvailable(product) || quantity >= product.stockQuantity;
            button.textContent = !productAvailable(product) ? "Unavailable"
                : quantity >= product.stockQuantity ? "Stock limit reached" : "Add to cart";
        });
    }

    function renderCart() {
        const items = shoppingCart.items();
        const count = items.reduce((total, item) => total + item.quantity, 0);
        cartItemCount.textContent = `${count} ${count === 1 ? "item" : "items"}`;
        openCheckoutButton.disabled = count === 0;
        cartItems.replaceChildren();
        cartEmpty.hidden = items.length > 0;
        items.forEach(({ product, quantity }) => {
            const row = document.createElement("div");
            row.className = "cart-item";
            const info = document.createElement("div");
            info.className = "cart-item-info";
            const name = document.createElement("strong");
            name.textContent = product.productName;
            const price = document.createElement("span");
            price.textContent = currencyFormatter.format(Number(product.unitPrice));
            info.append(name, price);
            const controls = document.createElement("div");
            controls.className = "cart-item-controls";
            const decrease = document.createElement("button");
            decrease.type = "button";
            decrease.className = "cart-quantity-button";
            decrease.dataset.cartAction = "decrease";
            decrease.dataset.productId = product.productId;
            decrease.setAttribute("aria-label", `Decrease ${product.productName} quantity`);
            decrease.textContent = "−";
            const amount = document.createElement("span");
            amount.className = "cart-quantity";
            amount.textContent = String(quantity);
            const increase = document.createElement("button");
            increase.type = "button";
            increase.className = "cart-quantity-button";
            increase.dataset.cartAction = "increase";
            increase.dataset.productId = product.productId;
            increase.disabled = quantity >= product.stockQuantity;
            increase.setAttribute("aria-label", `Increase ${product.productName} quantity`);
            increase.textContent = "+";
            const remove = document.createElement("button");
            remove.type = "button";
            remove.className = "cart-remove-button";
            remove.dataset.cartAction = "remove";
            remove.dataset.productId = product.productId;
            remove.textContent = "Remove";
            controls.append(decrease, amount, increase, remove);
            row.append(info, controls);
            cartItems.append(row);
        });
        cartSubtotal.textContent = currencyFormatter.format(shoppingCart.getSubtotalCents() / 100);
        updateCatalogueAddButtons();
    }

    function showProductDetails(product) {
        document.querySelector("#product-details-title").textContent = product.productName;
        document.querySelector("#product-details-id").textContent = `Product ID ${product.productId}`;
        const list = document.querySelector("#product-details-list");
        list.replaceChildren();
        const details = [
            ["Category", categoryNames[product.category] || product.category],
            ["Unit price", currencyFormatter.format(Number(product.unitPrice))],
            ["Stock quantity", String(product.stockQuantity)],
            ["Availability", productAvailable(product)
                ? `Available · ${product.stockQuantity} in stock`
                : product.stockStatus === "OUT_OF_STOCK" || product.stockQuantity === 0
                    ? "Out of stock · cannot be selected"
                    : "Low stock · cannot be selected"]
        ];
        details.forEach(([label, value]) => {
            const term = document.createElement("dt");
            term.textContent = label;
            const description = document.createElement("dd");
            description.textContent = value;
            list.append(term, description);
        });
        productDetailsDialog.showModal();
    }

    catalogueSearchForm.addEventListener("submit", (event) => event.preventDefault());
    catalogueSearchInput.addEventListener("input", () => {
        window.clearTimeout(catalogueSearchTimer);
        catalogueSearchTimer = window.setTimeout(loadCatalogue, 250);
    });
    catalogueCategoryButtons.forEach((button) => {
        button.addEventListener("click", () => {
            catalogueCategory = button.dataset.catalogueCategory;
            if (!catalogueCategory) catalogueSearchInput.value = "";
            catalogueCategoryButtons.forEach((item) => {
                item.classList.toggle("is-selected", item === button);
            });
            loadCatalogue();
        });
    });
    document.querySelector("[data-refresh-catalogue]").addEventListener("click", loadCatalogue);
    document.querySelectorAll("[data-close-product-details]").forEach((button) => {
        button.addEventListener("click", () => productDetailsDialog.close());
    });
    catalogueGrid.addEventListener("click", (event) => {
        const button = event.target.closest("[data-catalogue-action]");
        if (!button) return;
        const product = catalogueProducts.get(button.dataset.productId);
        if (!product) return;
        if (button.dataset.catalogueAction === "details") {
            showProductDetails(product);
        } else {
            try {
                shoppingCart.add(product);
                renderCart();
                setCatalogueFeedback(`${product.productName} added to your cart.`, "success");
            } catch (error) {
                setCatalogueFeedback(error.message, "error");
            }
        }
    });
    cartItems.addEventListener("click", (event) => {
        const button = event.target.closest("[data-cart-action]");
        if (!button) return;
        const productId = button.dataset.productId;
        try {
            if (button.dataset.cartAction === "increase") shoppingCart.increment(productId);
            else if (button.dataset.cartAction === "decrease") shoppingCart.decrement(productId);
            else shoppingCart.remove(productId);
            renderCart();
        } catch (error) {
            setCatalogueFeedback(error.message, "error");
        }
    });

    // Order checkout and lifecycle UI. All prices and transition results come from the API.
    const checkoutDialog = document.querySelector("#checkout-dialog");
    const checkoutForm = document.querySelector("#checkout-form");
    const checkoutCustomerSelect = document.querySelector("#checkout-customer");
    const checkoutDateInput = document.querySelector("#checkout-date");
    const checkoutTimeInput = document.querySelector("#checkout-time-slot");
    const checkoutError = document.querySelector("#checkout-error");
    const checkoutPricing = document.querySelector("#checkout-pricing");
    const checkoutPricingLines = document.querySelector("#checkout-pricing-lines");
    const checkoutProductSummary = document.querySelector("#checkout-product-summary");
    const placeOrderButton = document.querySelector("#place-order-button");
    let checkoutCustomers = [];
    let quotedOrderSignature = "";
    let orderLoadVersion = 0;
    let historyCustomer = null;
    let selectedNotificationCustomerId = "";
    let notificationLoadVersion = 0;
    const orderTableBody = document.querySelector("#orders-table-body");
    const ordersFeedback = document.querySelector("#orders-feedback");
    const orderStatusFilter = document.querySelector("#order-status-filter");
    const orderDetailsDialog = document.querySelector("#order-details-dialog");
    const customerHistoryDialog = document.querySelector("#customer-history-dialog");
    const customerHistoryList = document.querySelector("#customer-history-list");
    const customerInvoiceList = document.querySelector("#customer-invoice-list");
    const customerHistoryFeedback = document.querySelector("#customer-history-feedback");
    const notificationCustomerSelect = document.querySelector("#notifications-customer");
    const notificationList = document.querySelector("#customer-notification-list");
    const notificationsFeedback = document.querySelector("#notifications-feedback");
    const invoiceDialog = document.querySelector("#invoice-dialog");
    const invoiceContent = document.querySelector("#invoice-content");
    let currentOrderDetailId = null;

    function orderStatusLabel(status) {
        return ({
            PLACED: "Placed",
            OUT_FOR_DELIVERY: "Out for delivery",
            DELIVERED: "Delivered",
            CANCELLED: "Cancelled"
        })[status] || status;
    }

    function setNotificationsFeedback(message, state = "info") {
        notificationsFeedback.textContent = message;
        notificationsFeedback.className = `product-feedback ${state}`;
        notificationsFeedback.hidden = !message;
    }

    function notificationEmptyState(title, detail, state = "empty") {
        const empty = document.createElement("div");
        empty.className = `product-empty ${state}`;
        const heading = document.createElement("strong");
        heading.textContent = title;
        const description = document.createElement("p");
        description.textContent = detail;
        empty.append(heading, description);
        return empty;
    }

    function formatNotificationDate(value) {
        const date = new Date(value);
        if (Number.isNaN(date.getTime())) return value || "Date unavailable";
        return new Intl.DateTimeFormat("en-LK", {
            dateStyle: "medium",
            timeStyle: "short"
        }).format(date);
    }

    function renderNotification(notification) {
        const card = document.createElement("article");
        card.className = "customer-notification-card";
        const icon = document.createElement("span");
        icon.className = "customer-notification-icon";
        icon.setAttribute("aria-hidden", "true");
        icon.textContent = "•";
        const content = document.createElement("div");
        content.className = "customer-notification-content";
        const message = document.createElement("strong");
        message.textContent = notification.message;
        const details = document.createElement("p");
        details.textContent = `Order #${notification.orderId} · ${orderStatusLabel(notification.newStatus)}`;
        const date = document.createElement("time");
        date.dateTime = notification.changedAt;
        date.textContent = formatNotificationDate(notification.changedAt);
        content.append(message, details, date);
        card.append(icon, content);
        return card;
    }

    function setNotificationCustomerContext(customerId) {
        selectedNotificationCustomerId = customerId ? String(customerId) : "";
        if ([...notificationCustomerSelect.options]
                .some((option) => option.value === selectedNotificationCustomerId)) {
            notificationCustomerSelect.value = selectedNotificationCustomerId;
        }
    }

    async function loadNotifications() {
        const version = ++notificationLoadVersion;
        setNotificationsFeedback("Loading customer accounts…", "loading");
        notificationList.replaceChildren(notificationEmptyState(
            "Loading notifications", "Retrieving customer accounts and order updates.", "loading"));
        try {
            const customers = await productApi("/api/customers");
            if (version !== notificationLoadVersion) return;
            if (!Array.isArray(customers)) {
                throw new Error("The customer API returned an unexpected response.");
            }
            checkoutCustomers = customers;
            const selectedId = selectedNotificationCustomerId;
            notificationCustomerSelect.replaceChildren(new Option(
                customers.length ? "Choose a customer account" : "No customer accounts", ""));
            customers.forEach((customer) => notificationCustomerSelect.append(new Option(
                `${customer.fullName} · ${customer.nic} (ID ${customer.customerId})`,
                String(customer.customerId))));
            if (customers.some((customer) => String(customer.customerId) === selectedId)) {
                notificationCustomerSelect.value = selectedId;
            } else {
                selectedNotificationCustomerId = "";
            }
            if (!notificationCustomerSelect.value) {
                notificationList.replaceChildren(notificationEmptyState(
                    customers.length ? "Select a customer account" : "No customer accounts",
                    customers.length
                        ? "Choose an account to view its saved order updates."
                        : "Register a customer before viewing order notifications."));
                setNotificationsFeedback("");
                return;
            }
            await loadNotificationsForCustomer(notificationCustomerSelect.value, version);
        } catch (error) {
            if (version !== notificationLoadVersion) return;
            notificationList.replaceChildren(notificationEmptyState(
                "Could not load notifications", error.message, "error"));
            setNotificationsFeedback(error.message, "error");
        }
    }

    async function loadNotificationsForCustomer(customerId, parentVersion = null) {
        if (!customerId) return;
        const version = parentVersion ?? ++notificationLoadVersion;
        selectedNotificationCustomerId = String(customerId);
        setNotificationsFeedback("Loading order notifications…", "loading");
        notificationList.replaceChildren(notificationEmptyState(
            "Loading notifications", "Fetching saved order updates.", "loading"));
        try {
            const notifications = await productApi(
                `/api/customers/${encodeURIComponent(customerId)}/notifications`);
            if (version !== notificationLoadVersion) return;
            if (!Array.isArray(notifications)) {
                throw new Error("The notifications API returned an unexpected response.");
            }
            if (notifications.some((notification) =>
                String(notification.customerId) !== String(customerId))) {
                throw new Error("The notifications API returned another customer’s data.");
            }
            notificationList.replaceChildren();
            if (notifications.length === 0) {
                notificationList.append(notificationEmptyState(
                    "No order updates yet", "Status notifications for this customer will appear here."));
            } else {
                notifications.forEach((notification) =>
                    notificationList.append(renderNotification(notification)));
            }
            setNotificationsFeedback(`${notifications.length} ${notifications.length === 1
                ? "notification" : "notifications"} loaded.`, "success");
        } catch (error) {
            if (version !== notificationLoadVersion) return;
            notificationList.replaceChildren(notificationEmptyState(
                "Could not load notifications", error.message, "error"));
            setNotificationsFeedback(error.message, "error");
        }
    }

    notificationCustomerSelect.addEventListener("change", () => {
        setNotificationCustomerContext(notificationCustomerSelect.value);
        if (selectedNotificationCustomerId) {
            loadNotificationsForCustomer(selectedNotificationCustomerId);
        } else {
            notificationList.replaceChildren(notificationEmptyState(
                "Select a customer account", "Choose an account to view its saved order updates."));
            setNotificationsFeedback("");
        }
    });
    document.querySelector("[data-refresh-notifications]").addEventListener("click", loadNotifications);
    checkoutCustomerSelect.addEventListener("change", () => {
        if (checkoutCustomerSelect.value) {
            setNotificationCustomerContext(checkoutCustomerSelect.value);
        }
    });

    function orderDateLabel(value) {
        if (!value) return "—";
        const date = new Date(value);
        return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
    }

    function orderProductSummary(order) {
        return order.items.map((item) => `${item.productName} × ${item.quantity}`).join(", ");
    }

    function orderStatusBadge(status) {
        const badge = document.createElement("span");
        badge.className = `order-status-badge ${status.toLowerCase().replaceAll("_", "-")}`;
        badge.textContent = orderStatusLabel(status);
        return badge;
    }

    function setOrdersFeedback(message, state = "info") {
        ordersFeedback.textContent = message;
        ordersFeedback.className = `product-feedback ${state}`;
        ordersFeedback.hidden = !message;
    }

    function orderEmptyRow(title, description, state = "empty") {
        const row = document.createElement("tr");
        const cell = document.createElement("td");
        cell.colSpan = 8;
        const empty = document.createElement("div");
        empty.className = `product-empty ${state}`;
        const heading = document.createElement("strong");
        heading.textContent = title;
        const detail = document.createElement("p");
        detail.textContent = description;
        empty.append(heading, detail);
        cell.append(empty);
        row.append(cell);
        return row;
    }

    function renderOrderRow(view) {
        const order = view.order;
        const row = document.createElement("tr");
        row.append(
            makeCell(`#${order.orderId}`, "order-id-cell"),
            makeCell(`${order.customer.fullName} · ${order.customer.customerId}`),
            makeCell(orderDateLabel(order.orderDate)),
            makeCell(`${order.deliveryDate} · ${order.deliveryTimeSlot}`),
            makeCell(orderProductSummary(order), "order-products-cell")
        );
        const status = document.createElement("td");
        status.append(orderStatusBadge(order.status));
        row.append(status, makeCell(view.pricing
            ? currencyFormatter.format(Number(view.pricing.productTotal)) : "—"));
        const actions = document.createElement("td");
        const group = document.createElement("div");
        group.className = "row-actions order-row-actions";
        const detailButton = document.createElement("button");
        detailButton.type = "button";
        detailButton.className = "secondary-button order-action-button";
        detailButton.dataset.orderAction = "details";
        detailButton.dataset.orderId = String(order.orderId);
        detailButton.textContent = "Details";
        group.append(detailButton);
        const nextStatus = order.status === "PLACED" ? "OUT_FOR_DELIVERY"
            : order.status === "OUT_FOR_DELIVERY" ? "DELIVERED" : "";
        if (nextStatus) {
            const transitionButton = document.createElement("button");
            transitionButton.type = "button";
            transitionButton.className = "primary-button order-action-button";
            transitionButton.dataset.orderAction = "transition";
            transitionButton.dataset.orderId = String(order.orderId);
            transitionButton.dataset.nextStatus = nextStatus;
            transitionButton.textContent = nextStatus === "OUT_FOR_DELIVERY" ? "Dispatch" : "Mark delivered";
            group.append(transitionButton);
        }
        actions.append(group);
        row.append(actions);
        row.dataset.orderId = String(order.orderId);
        return row;
    }

    async function loadOrders() {
        const version = ++orderLoadVersion;
        const status = orderStatusFilter.value;
        const endpoint = status ? `/api/orders?status=${encodeURIComponent(status)}` : "/api/orders";
        setOrdersFeedback("Loading orders…", "loading");
        orderTableBody.replaceChildren(orderEmptyRow(
            "Loading orders", "Fetching saved order records.", "loading"));
        try {
            const response = await productApi(endpoint);
            if (version !== orderLoadVersion) return;
            if (!Array.isArray(response)) throw new Error("The orders API returned an unexpected response.");
            orderTableBody.replaceChildren();
            if (response.length === 0) {
                orderTableBody.append(orderEmptyRow(
                    status ? "No orders with this status" : "No orders have been placed yet",
                    "Orders appear here after checkout.", "empty"));
            } else {
                response.forEach((view) => orderTableBody.append(renderOrderRow(view)));
            }
            setOrdersFeedback(`${response.length} ${response.length === 1 ? "order" : "orders"} loaded.`, "success");
            window.setTimeout(() => {
                if (!ordersFeedback.hidden && ordersFeedback.textContent.endsWith("loaded.")) {
                    ordersFeedback.hidden = true;
                }
            }, 1600);
        } catch (error) {
            if (version !== orderLoadVersion) return;
            orderTableBody.replaceChildren(orderEmptyRow(
                "Could not load orders", error.message, "error"));
            setOrdersFeedback(error.message, "error");
        }
    }

    function renderOrderDetails(view) {
        const order = view.order;
        currentOrderDetailId = order.orderId;
        document.querySelector("#order-details-title").textContent = `Order #${order.orderId}`;
        document.querySelector("#order-details-subtitle").textContent =
            `${orderStatusLabel(order.status)} · placed ${orderDateLabel(order.orderDate)}`;
        const content = document.querySelector("#order-details-content");
        content.replaceChildren();
        const customer = document.createElement("p");
        customer.className = "order-detail-customer";
        customer.textContent = `Customer ${order.customer.customerId}: ${order.customer.fullName} · ${order.customer.email}`;
        const delivery = document.createElement("p");
        delivery.className = "order-detail-customer";
        delivery.textContent = `Delivery: ${order.deliveryDate}, ${order.deliveryTimeSlot}`;
        const table = document.createElement("table");
        table.className = "order-detail-table";
        const body = document.createElement("tbody");
        order.items.forEach((item) => {
            const row = document.createElement("tr");
            row.append(
                makeCell(`${item.productName} (${item.productId})`),
                makeCell(String(item.quantity)),
                makeCell(currencyFormatter.format(Number(item.unitPrice))),
                makeCell(currencyFormatter.format(Number(item.unitPrice) * item.quantity))
            );
            body.append(row);
        });
        table.innerHTML = "<thead><tr><th>Product</th><th>Qty</th><th>Unit price</th><th>Line subtotal</th></tr></thead>";
        table.append(body);
        content.append(customer, delivery, table);
        if (view.pricing) {
            const pricing = document.createElement("dl");
            pricing.className = "order-pricing-details";
            [
                ["Product subtotal", view.pricing.productTotal],
                ["Discount", view.pricing.discountTotal],
                ["Delivery fee", view.pricing.deliveryFee],
                ["Tax", view.pricing.taxTotal],
                ["Minimum order", view.pricing.minimumOrderValue]
            ].forEach(([label, value]) => {
                const term = document.createElement("dt");
                term.textContent = label;
                const detail = document.createElement("dd");
                detail.textContent = currencyFormatter.format(Number(value));
                pricing.append(term, detail);
            });
            content.append(pricing);
        }
        orderDetailsDialog.showModal();
    }

    function checkoutRequestBody() {
        return {
            customerId: Number(checkoutCustomerSelect.value),
            items: shoppingCart.items().map(({ product, quantity }) => ({
                productId: product.productId,
                quantity
            })),
            deliveryDate: checkoutDateInput.value,
            deliveryTimeSlot: checkoutTimeInput.value.trim()
        };
    }

    function invalidateCheckoutQuote() {
        quotedOrderSignature = "";
        placeOrderButton.disabled = true;
        checkoutPricing.hidden = true;
    }

    function renderCheckoutProducts() {
        checkoutProductSummary.replaceChildren();
        shoppingCart.items().forEach(({ product, quantity }) => {
            const row = document.createElement("div");
            row.className = "checkout-product-line";
            const label = document.createElement("span");
            label.textContent = `${product.productName} × ${quantity}`;
            const amount = document.createElement("strong");
            amount.textContent = currencyFormatter.format(Number(product.unitPrice) * quantity);
            row.append(label, amount);
            checkoutProductSummary.append(row);
        });
    }

    async function openCheckout() {
        if (shoppingCart.items().length === 0) return;
        checkoutError.textContent = "";
        checkoutError.hidden = true;
        invalidateCheckoutQuote();
        renderCheckoutProducts();
        checkoutCustomerSelect.replaceChildren(new Option("Loading customer accounts…", ""));
        checkoutDialog.showModal();
        try {
            const customers = await productApi("/api/customers");
            if (!Array.isArray(customers)) throw new Error("Customer data is unavailable.");
            checkoutCustomers = customers;
            checkoutCustomerSelect.replaceChildren(new Option(
                customers.length ? "Select a customer account" : "No registered customers", ""));
            customers.forEach((customer) => {
                checkoutCustomerSelect.append(new Option(
                    `${customer.fullName} · ${customer.nic} (ID ${customer.customerId})`,
                    String(customer.customerId)));
            });
            if (customers.length === 0) {
                checkoutError.textContent = "Register a customer account before placing an order.";
                checkoutError.hidden = false;
            }
        } catch (error) {
            checkoutCustomerSelect.replaceChildren(new Option("Customer accounts could not be loaded", ""));
            checkoutError.textContent = error.message;
            checkoutError.hidden = false;
        }
    }

    async function requestOrderQuote() {
        checkoutError.textContent = "";
        checkoutError.hidden = true;
        invalidateCheckoutQuote();
        if (!checkoutForm.reportValidity()) return false;
        if (shoppingCart.items().length === 0) {
            checkoutError.textContent = "Your cart is empty.";
            checkoutError.hidden = false;
            return false;
        }
        const body = checkoutRequestBody();
        try {
            const pricing = await productApi("/api/orders/quote", {
                method: "POST",
                body: JSON.stringify(body)
            });
            checkoutPricingLines.replaceChildren();
            [
                ["Product subtotal", pricing.productTotal],
                ["Discount", pricing.discountTotal],
                ["Delivery fee", pricing.deliveryFee],
                ["Tax", pricing.taxTotal],
                ["Minimum order requirement", pricing.minimumOrderValue]
            ].forEach(([label, amount]) => {
                const term = document.createElement("dt");
                term.textContent = label;
                const value = document.createElement("dd");
                value.textContent = currencyFormatter.format(Number(amount));
                checkoutPricingLines.append(term, value);
            });
            checkoutPricing.hidden = false;
            quotedOrderSignature = JSON.stringify(body);
            placeOrderButton.disabled = false;
            return true;
        } catch (error) {
            checkoutError.textContent = error.message;
            checkoutError.hidden = false;
            return false;
        }
    }

    document.querySelector("[data-open-checkout]").addEventListener("click", openCheckout);
    document.querySelectorAll("[data-close-checkout]").forEach((button) => {
        button.addEventListener("click", () => checkoutDialog.close());
    });
    checkoutForm.addEventListener("input", invalidateCheckoutQuote);
    checkoutForm.addEventListener("change", invalidateCheckoutQuote);
    document.querySelector("#quote-order-button").addEventListener("click", requestOrderQuote);
    checkoutForm.addEventListener("submit", async (event) => {
        event.preventDefault();
        if (!checkoutForm.reportValidity()) return;
        const body = checkoutRequestBody();
        if (!quotedOrderSignature || quotedOrderSignature !== JSON.stringify(body)) {
            if (!await requestOrderQuote()) return;
        }
        placeOrderButton.disabled = true;
        placeOrderButton.textContent = "Placing order…";
        try {
            const response = await productApi("/api/orders", {
                method: "POST",
                body: JSON.stringify(body)
            });
            const orderId = response.order.orderId;
            setNotificationCustomerContext(body.customerId);
            checkoutDialog.close();
            checkoutForm.reset();
            shoppingCart.clear();
            renderCart();
            showToast(`Order #${orderId} placed successfully.`);
            await loadCatalogue();
            await loadOrders();
            await loadNotificationsForCustomer(body.customerId);
            refreshDashboardIfVisible();
        } catch (error) {
            checkoutError.textContent = error.message;
            checkoutError.hidden = false;
        } finally {
            placeOrderButton.disabled = !quotedOrderSignature;
            placeOrderButton.textContent = "Place order";
        }
    });

    document.querySelectorAll("[data-close-order-details]").forEach((button) => {
        button.addEventListener("click", () => orderDetailsDialog.close());
    });
    document.querySelector("#view-order-invoice-button").addEventListener("click", async (event) => {
        const button = event.currentTarget;
        if (!currentOrderDetailId) return;
        button.disabled = true;
        try {
            const invoice = await productApi(
                `/api/orders/${encodeURIComponent(currentOrderDetailId)}/invoice`);
            orderDetailsDialog.close();
            renderInvoice(invoice);
        } catch (error) {
            showToast(error.message);
        } finally {
            button.disabled = false;
        }
    });
    orderTableBody.addEventListener("click", async (event) => {
        const button = event.target.closest("[data-order-action]");
        if (!button) return;
        const orderId = button.dataset.orderId;
        button.disabled = true;
        try {
            if (button.dataset.orderAction === "details") {
                renderOrderDetails(await productApi(`/api/orders/${encodeURIComponent(orderId)}`));
            } else {
                const response = await productApi(`/api/orders/${encodeURIComponent(orderId)}/status`, {
                    method: "PATCH",
                    body: JSON.stringify({ status: button.dataset.nextStatus })
                });
                showToast(`Order #${orderId} updated to ${orderStatusLabel(response.order.status)}.`);
                const customerId = response.order.customer.customerId;
                setNotificationCustomerContext(customerId);
                await loadOrders();
                await loadNotificationsForCustomer(customerId);
                refreshDashboardIfVisible();
            }
        } catch (error) {
            setOrdersFeedback(error.message, "error");
        } finally {
            button.disabled = false;
        }
    });
    orderStatusFilter.addEventListener("change", loadOrders);
    document.querySelector("[data-refresh-orders]").addEventListener("click", loadOrders);

    function setHistoryFeedback(message, state = "info") {
        customerHistoryFeedback.textContent = message;
        customerHistoryFeedback.className = `product-feedback ${state}`;
        customerHistoryFeedback.hidden = !message;
    }

    async function openCustomerHistory(customer) {
        historyCustomer = customer;
        setNotificationCustomerContext(customer.customerId);
        document.querySelector("#customer-history-title").textContent = `${customer.fullName}’s orders`;
        document.querySelector("#customer-history-subtitle").textContent =
            `Customer ID ${customer.customerId} · ${customer.nic}`;
        customerHistoryList.replaceChildren();
        setHistoryFeedback("Loading order history…", "loading");
        customerHistoryDialog.showModal();
        await loadCustomerHistory();
    }

    async function loadCustomerHistory() {
        if (!historyCustomer) return;
        try {
            const customerId = encodeURIComponent(historyCustomer.customerId);
            const [orders, invoices] = await Promise.all([
                productApi(`/api/customers/${customerId}/orders`),
                productApi(`/api/customers/${customerId}/invoices`)
            ]);
            customerHistoryList.replaceChildren();
            if (orders.length === 0) {
                const empty = document.createElement("div");
                empty.className = "product-empty empty";
                const heading = document.createElement("strong");
                heading.textContent = "No orders yet";
                const description = document.createElement("p");
                description.textContent = "Orders placed by this customer will appear here.";
                empty.append(heading, description);
                customerHistoryList.append(empty);
            } else {
                orders.forEach((view) => customerHistoryList.append(renderHistoryOrder(view)));
            }
            customerInvoiceList.replaceChildren();
            if (invoices.length === 0) {
                const emptyInvoices = document.createElement("p");
                emptyInvoices.className = "history-empty-note";
                emptyInvoices.textContent = "No saved invoices for this customer.";
                customerInvoiceList.append(emptyInvoices);
            } else {
                invoices.forEach((invoice) => customerInvoiceList.append(renderInvoiceHistoryItem(invoice)));
            }
            setHistoryFeedback(`${orders.length} ${orders.length === 1 ? "order" : "orders"} found.`, "success");
        } catch (error) {
            customerHistoryList.replaceChildren();
            customerInvoiceList.replaceChildren();
            setHistoryFeedback(error.message, "error");
        }
    }

    function renderInvoiceHistoryItem(invoice) {
        const row = document.createElement("article");
        row.className = "invoice-history-row";
        const information = document.createElement("div");
        const title = document.createElement("strong");
        title.textContent = invoice.invoiceNumber;
        const detail = document.createElement("span");
        detail.textContent = `Order #${invoice.orderId} · ${orderDateLabel(invoice.invoiceDate)}`;
        information.append(title, detail);
        const amount = document.createElement("strong");
        amount.textContent = currencyFormatter.format(Number(invoice.finalAmount));
        const open = document.createElement("button");
        open.type = "button";
        open.className = "secondary-button order-action-button";
        open.textContent = "View invoice";
        open.addEventListener("click", () => renderInvoice(invoice));
        row.append(information, amount, open);
        return row;
    }

    function appendInvoiceSection(titleText, className, rows) {
        const section = document.createElement("section");
        section.className = className;
        const title = document.createElement("h3");
        title.textContent = titleText;
        section.append(title);
        const content = document.createElement("div");
        content.className = "invoice-section-content";
        section.append(content);
        rows(content);
        return section;
    }

    function invoiceValue(label, value, emphasized = false) {
        const row = document.createElement("div");
        row.className = emphasized ? "invoice-total-row final" : "invoice-total-row";
        const name = document.createElement("span");
        name.textContent = label;
        const amount = document.createElement("strong");
        amount.textContent = currencyFormatter.format(Number(value));
        row.append(name, amount);
        return row;
    }

    function renderInvoice(invoice) {
        document.querySelector("#invoice-title").textContent = invoice.invoiceNumber;
        document.querySelector("#invoice-subtitle").textContent =
            `Invoice ID ${invoice.invoiceId} · ${orderDateLabel(invoice.invoiceDate)} · Order #${invoice.orderId}`;
        invoiceContent.replaceChildren();

        invoiceContent.append(appendInvoiceSection("Billed to", "invoice-customer-section", (target) => {
            const name = document.createElement("strong");
            name.className = "invoice-customer-name";
            name.textContent = invoice.customerName;
            const details = document.createElement("p");
            details.textContent = `Customer ID ${invoice.customerId} · ${invoice.customerNic} · ${invoice.customerContact} · ${invoice.customerEmail}`;
            const address = document.createElement("p");
            address.textContent = invoice.deliveryAddress;
            target.append(name, details, address);
        }));

        invoiceContent.append(appendInvoiceSection("Products", "invoice-lines-section", (target) => {
            const wrapper = document.createElement("div");
            wrapper.className = "invoice-table-wrap";
            const table = document.createElement("table");
            table.className = "invoice-table";
            const head = document.createElement("thead");
            const header = document.createElement("tr");
            ["Product ID", "Product", "Category", "Unit price", "Qty", "Subtotal"].forEach((text) => {
                const cell = document.createElement("th");
                cell.scope = "col";
                cell.textContent = text;
                header.append(cell);
            });
            head.append(header);
            const body = document.createElement("tbody");
            invoice.items.forEach((item) => {
                const row = document.createElement("tr");
                [item.productId, item.productName, categoryNames[item.category] || item.category,
                    currencyFormatter.format(Number(item.unitPrice)), String(item.quantity),
                    currencyFormatter.format(Number(item.productSubtotal))].forEach((text) => {
                    const cell = document.createElement("td");
                    cell.textContent = text;
                    row.append(cell);
                });
                body.append(row);
            });
            table.append(head, body);
            wrapper.append(table);
            target.append(wrapper);
        }));

        invoiceContent.append(appendInvoiceSection("Category pricing", "invoice-category-section", (target) => {
            const table = document.createElement("table");
            table.className = "invoice-category-table";
            const head = document.createElement("thead");
            const header = document.createElement("tr");
            ["Category", "Products", "Discount", "Tax"].forEach((text) => {
                const cell = document.createElement("th");
                cell.textContent = text;
                header.append(cell);
            });
            head.append(header);
            const body = document.createElement("tbody");
            invoice.categoryAmounts.forEach((category) => {
                const row = document.createElement("tr");
                [categoryNames[category.category] || category.category,
                    currencyFormatter.format(Number(category.productTotal)),
                    currencyFormatter.format(Number(category.discountAmount)),
                    currencyFormatter.format(Number(category.taxAmount))].forEach((text) => {
                    const cell = document.createElement("td");
                    cell.textContent = text;
                    row.append(cell);
                });
                body.append(row);
            });
            table.append(head, body);
            target.append(table);
        }));

        invoiceContent.append(appendInvoiceSection("Amount due", "invoice-totals-section", (target) => {
            target.append(
                invoiceValue("Product subtotal", invoice.productTotal),
                invoiceValue("Discount", invoice.discountAmount),
                invoiceValue("Delivery fee", invoice.deliveryFee),
                invoiceValue("Tax", invoice.taxAmount),
                invoiceValue("Final payable", invoice.finalAmount, true)
            );
        }));
        invoiceDialog.showModal();
    }

    document.querySelectorAll("[data-close-invoice]").forEach((button) => {
        button.addEventListener("click", () => invoiceDialog.close());
    });
    document.querySelector("#print-invoice-button").addEventListener("click", () => window.print());

    function renderHistoryOrder(view) {
        const order = view.order;
        const card = document.createElement("article");
        card.className = "history-order-card";
        const heading = document.createElement("div");
        heading.className = "history-order-heading";
        const title = document.createElement("strong");
        title.textContent = `Order #${order.orderId}`;
        heading.append(title, orderStatusBadge(order.status));
        const dates = document.createElement("p");
        dates.textContent = `Placed ${orderDateLabel(order.orderDate)} · Delivery ${order.deliveryDate}, ${order.deliveryTimeSlot}`;
        const items = document.createElement("p");
        items.textContent = orderProductSummary(order);
        const actions = document.createElement("div");
        actions.className = "history-order-actions";
        const details = document.createElement("button");
        details.type = "button";
        details.className = "secondary-button order-action-button";
        details.textContent = "View details";
        details.addEventListener("click", () => renderOrderDetails(view));
        actions.append(details);
        if (order.status === "PLACED") {
            const cancel = document.createElement("button");
            cancel.type = "button";
            cancel.className = "secondary-button cancel-order-button";
            cancel.textContent = "Cancel order";
            cancel.addEventListener("click", async () => {
                if (!window.confirm(`Cancel order #${order.orderId}?`)) return;
                cancel.disabled = true;
                try {
                    await productApi(`/api/orders/${encodeURIComponent(order.orderId)}/cancel`, {
                        method: "POST",
                        body: JSON.stringify({ customerId: historyCustomer.customerId })
                    });
                    showToast(`Order #${order.orderId} cancelled.`);
                    setNotificationCustomerContext(historyCustomer.customerId);
                    await loadCustomerHistory();
                    await loadOrders();
                    await loadNotificationsForCustomer(historyCustomer.customerId);
                    refreshDashboardIfVisible();
                } catch (error) {
                    setHistoryFeedback(error.message, "error");
                } finally {
                    cancel.disabled = false;
                }
            });
            actions.append(cancel);
        }
        card.append(heading, dates, items, actions);
        return card;
    }

    document.querySelectorAll("[data-close-customer-history]").forEach((button) => {
        button.addEventListener("click", () => customerHistoryDialog.close());
    });

    const initialView = window.location.hash.slice(1);
    selectView(views[initialView] ? initialView : "dashboard");
})();
