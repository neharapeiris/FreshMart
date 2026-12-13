((root, createCart) => {
    const K2703107Cart = createCart();
    if (typeof module === "object" && module.exports) {
        module.exports = K2703107Cart;
    } else {
        root.K2703107Cart = K2703107Cart;
    }
})(globalThis, () => {
    "use strict";

    /** Client-side cart preparation. It does not submit orders or apply billing rules. */
    return class K2703107Cart {
        #items = new Map();

        add(product) {
            this.#requireAvailable(product);
            const item = this.#items.get(product.productId);
            const nextQuantity = (item?.quantity || 0) + 1;
            if (nextQuantity > product.stockQuantity) {
                throw new RangeError("Cart quantity cannot exceed available stock.");
            }
            this.#items.set(product.productId, { product, quantity: nextQuantity });
            return nextQuantity;
        }

        increment(productId) {
            const item = this.#requireItem(productId);
            this.#requireAvailable(item.product);
            if (item.quantity >= item.product.stockQuantity) {
                throw new RangeError("Cart quantity cannot exceed available stock.");
            }
            item.quantity += 1;
            return item.quantity;
        }

        decrement(productId) {
            const item = this.#requireItem(productId);
            item.quantity -= 1;
            if (item.quantity <= 0) {
                this.#items.delete(productId);
                return 0;
            }
            return item.quantity;
        }

        setQuantity(productId, quantity) {
            const item = this.#requireItem(productId);
            this.#requireAvailable(item.product);
            if (!Number.isSafeInteger(quantity) || quantity <= 0) {
                throw new RangeError("Cart quantity must be a positive whole number.");
            }
            if (quantity > item.product.stockQuantity) {
                throw new RangeError("Cart quantity cannot exceed available stock.");
            }
            item.quantity = quantity;
            return quantity;
        }

        remove(productId) {
            return this.#items.delete(productId);
        }

        clear() {
            this.#items.clear();
        }

        syncProduct(product) {
            const item = this.#items.get(product.productId);
            if (!item) return;
            if (!this.#isAvailable(product)) {
                this.#items.delete(product.productId);
                return;
            }
            item.product = product;
            if (item.quantity > product.stockQuantity) {
                item.quantity = product.stockQuantity;
            }
        }

        get(productId) {
            const item = this.#items.get(productId);
            return item ? { ...item } : undefined;
        }

        items() {
            return Array.from(this.#items.values(), (item) => ({ ...item }));
        }

        getSubtotalCents() {
            return this.items().reduce((subtotal, item) => {
                const price = String(item.product.unitPrice);
                const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(price);
                if (!match) throw new RangeError("Product price must use at most two decimals.");
                const cents = BigInt(match[1]) * 100n
                    + BigInt((match[2] || "").padEnd(2, "0"));
                const lineTotal = cents * BigInt(item.quantity);
                const total = BigInt(subtotal) + lineTotal;
                if (total > BigInt(Number.MAX_SAFE_INTEGER)) {
                    throw new RangeError("Cart subtotal is outside the supported display range.");
                }
                return Number(total);
            }, 0);
        }

        #requireItem(productId) {
            const item = this.#items.get(productId);
            if (!item) throw new RangeError("Product is not in the cart.");
            return item;
        }

        #requireAvailable(product) {
            if (!product || !product.productId || !this.#isAvailable(product)) {
                throw new RangeError("This product is not available to add to the cart.");
            }
        }

        #isAvailable(product) {
            return product.stockStatus === "IN_STOCK"
                && Number.isSafeInteger(product.stockQuantity)
                && product.stockQuantity > 0;
        }
    };
});
