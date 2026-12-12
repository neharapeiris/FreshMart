package com.freshmart.server;

import com.freshmart.model.K2703107Order;
import com.freshmart.service.K2703107PricingService;
import com.freshmart.strategy.K2703107PricingBreakdown;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonPrimitive;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** JSON view of a stored order plus the reusable Strategy-based pricing breakdown. */
public record K2703107OrderApiResponse(
        K2703107Order order,
        K2703107PricingBreakdown pricing) {

    static final Gson GSON = new GsonBuilder()
            .registerTypeAdapter(LocalDate.class,
                    (com.google.gson.JsonSerializer<LocalDate>) (value, type, context) ->
                            new JsonPrimitive(value.toString()))
            .registerTypeAdapter(LocalDateTime.class,
                    (com.google.gson.JsonSerializer<LocalDateTime>) (value, type, context) ->
                            new JsonPrimitive(value.toString()))
            .create();

    public static K2703107OrderApiResponse from(K2703107Order order) {
        return new K2703107OrderApiResponse(order, new K2703107PricingService().calculate(order));
    }
}
