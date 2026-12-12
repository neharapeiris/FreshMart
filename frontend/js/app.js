(() => {
    "use strict";

    const pageTitle = document.querySelector("#page-title");
    const pageDescription = document.querySelector("#page-description");
    const dashboardView = document.querySelector('[data-page="dashboard"]');
    const productsView = document.querySelector('[data-page="products"]');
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
        customers: {
            title: "Customers",
            description: "Customer records will appear when customer data is available."
        },
        orders: {
            title: "Orders",
            description: "Order activity will appear when order data is available."
        },
        inventory: {
            title: "Inventory",
            description: "Stock information will appear when inventory data is available."
        },
        notifications: {
            title: "Notifications",
            description: "Customer notifications will appear when notification data is available."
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
        placeholderView.hidden = viewName === "dashboard" || viewName === "products";

        if (viewName !== "dashboard" && viewName !== "products") {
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
        if (viewName === "products") loadProducts();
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
    document.querySelector("[data-refresh-products]").addEventListener("click", loadProducts);

    const initialView = window.location.hash.slice(1);
    selectView(views[initialView] ? initialView : "dashboard");
})();
