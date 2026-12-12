package com.freshmart.patterns.decorator;

import java.math.BigDecimal;

/** Component for assembling the amount payable from Strategy-calculated components. */
public interface K2703107InvoiceCalculation {
    BigDecimal amountPayable();
}
