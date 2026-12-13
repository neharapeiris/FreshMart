const assert = require("node:assert/strict");
const test = require("node:test");
const K2703107Cart = require("./K2703107Cart.js");

function product(id, price, quantity, status = "IN_STOCK") {
    return { productId: id, unitPrice: price, stockQuantity: quantity, stockStatus: status };
}

test("adds only available products and keeps cart quantity within stock", () => {
    const cart = new K2703107Cart();
    assert.equal(cart.add(product("P-1", 125.50, 2)), 1);
    assert.equal(cart.add(product("P-1", 125.50, 2)), 2);
    assert.throws(() => cart.add(product("P-1", 125.50, 2)), /exceed available stock/);
    assert.throws(() => cart.add(product("P-2", 20, 0, "OUT_OF_STOCK")), /not available/);
    assert.equal(cart.get("P-1").quantity, 2);
});

test("validates cart quantity as a positive whole number within stock", () => {
    const cart = new K2703107Cart();
    cart.add(product("P-1", 12, 5));

    assert.equal(cart.setQuantity("P-1", 4), 4);
    assert.throws(() => cart.setQuantity("P-1", 0), /positive whole number/);
    assert.throws(() => cart.setQuantity("P-1", -1), /positive whole number/);
    assert.throws(() => cart.setQuantity("P-1", 1.5), /positive whole number/);
    assert.throws(() => cart.setQuantity("P-1", 6), /exceed available stock/);
    assert.equal(cart.get("P-1").quantity, 4);
});

test("decrements, removes and calculates the cart subtotal", () => {
    const cart = new K2703107Cart();
    cart.add(product("P-1", 125.50, 4));
    cart.increment("P-1");

    assert.equal(cart.getSubtotalCents(), 25100);
    assert.equal(cart.decrement("P-1"), 1);
    assert.equal(cart.decrement("P-1"), 0);
    assert.equal(cart.items().length, 0);
    assert.equal(cart.getSubtotalCents(), 0);
});

test("calculates cart cents without floating-point rounding", () => {
    const cart = new K2703107Cart();
    cart.add(product("P-1", "0.10", 3));
    cart.setQuantity("P-1", 3);
    cart.add(product("P-2", "0.20", 2));

    assert.equal(cart.getSubtotalCents(), 50);
    const invalidPrecisionCart = new K2703107Cart();
    invalidPrecisionCart.add(product("P-3", "0.005", 1));
    assert.throws(() => invalidPrecisionCart.getSubtotalCents(), /at most two decimals/);
});

test("reconciles cart contents when catalogue stock changes", () => {
    const cart = new K2703107Cart();
    cart.add(product("P-1", 10, 5));
    cart.setQuantity("P-1", 4);
    cart.syncProduct(product("P-1", 10, 2));
    assert.equal(cart.get("P-1").quantity, 2);

    cart.syncProduct(product("P-1", 10, 0, "OUT_OF_STOCK"));
    assert.equal(cart.get("P-1"), undefined);
});

test("clears cart after successful order placement", () => {
    const cart = new K2703107Cart();
    cart.add(product("P-1", 10, 3));
    cart.clear();
    assert.equal(cart.items().length, 0);
    assert.equal(cart.getSubtotalCents(), 0);
});
