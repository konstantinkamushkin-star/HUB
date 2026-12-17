package com.divehub.app.ui.trips

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** Mirrors iOS `Trip.PriceDetails.RoomPrice`. */
data class TripRoomPriceRow(
    val id: String,
    val roomType: String,
    val roomCount: Int,
    val divingPrice: Double,
    val nonDivingPrice: Double,
)

/** Mirrors iOS `Trip.PriceDetails.YachtPrice`. */
data class TripCabinPriceRow(
    val id: String,
    val cabinType: String,
    val cabinCount: Int,
    val divingPrice: Double,
    val nonDivingPrice: Double,
)

fun parseRoomPrices(pd: JsonObject?): List<TripRoomPriceRow> {
    val arr = pd?.getAsJsonArray("roomPrices") ?: return emptyList()
    val out = ArrayList<TripRoomPriceRow>(arr.size())
    for (i in 0 until arr.size()) {
        val el = arr.get(i)
        if (!el.isJsonObject) continue
        val o = el.asJsonObject
        val id = o.get("id")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
        if (id.isEmpty()) continue
        out.add(
            TripRoomPriceRow(
                id = id,
                roomType = o.get("roomType")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty(),
                roomCount = o.get("roomCount")?.takeUnless { it.isJsonNull }?.asInt ?: 1,
                divingPrice = o.get("divingPrice")?.takeUnless { it.isJsonNull }?.asDouble ?: 0.0,
                nonDivingPrice = o.get("nonDivingPrice")?.takeUnless { it.isJsonNull }?.asDouble ?: 0.0,
            ),
        )
    }
    return out
}

fun parseCabinPrices(pd: JsonObject?): List<TripCabinPriceRow> {
    val arr = pd?.getAsJsonArray("yachtPrices") ?: return emptyList()
    val out = ArrayList<TripCabinPriceRow>(arr.size())
    for (i in 0 until arr.size()) {
        val el = arr.get(i)
        if (!el.isJsonObject) continue
        val o = el.asJsonObject
        val id = o.get("id")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
        if (id.isEmpty()) continue
        out.add(
            TripCabinPriceRow(
                id = id,
                cabinType = o.get("cabinType")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty(),
                cabinCount = o.get("cabinCount")?.takeUnless { it.isJsonNull }?.asInt ?: 1,
                divingPrice = o.get("divingPrice")?.takeUnless { it.isJsonNull }?.asDouble ?: 0.0,
                nonDivingPrice = o.get("nonDivingPrice")?.takeUnless { it.isJsonNull }?.asDouble ?: 0.0,
            ),
        )
    }
    return out
}

fun priceDetailsCurrency(pd: JsonObject?): String =
    pd?.get("currency")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty().ifBlank { "—" }

fun parseTripAdditionalExpenseRows(arr: JsonArray?): List<TripExpenseDisplayRow> {
    if (arr == null || arr.size() == 0) return emptyList()
    val out = ArrayList<TripExpenseDisplayRow>(arr.size())
    for (i in 0 until arr.size()) {
        val el = arr.get(i)
        if (!el.isJsonObject) continue
        val o = el.asJsonObject
        val description = o.get("description")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
        val type = o.get("expenseType")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
        val costPrim = o.get("cost")
        val cost = when {
            costPrim == null || costPrim.isJsonNull -> null
            costPrim.isJsonPrimitive && costPrim.asJsonPrimitive.isNumber -> costPrim.asDouble
            costPrim.isJsonPrimitive && costPrim.asJsonPrimitive.isString ->
                costPrim.asString.trim().toDoubleOrNull()
            else -> null
        }
        val currency = o.get("currency")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
        if (description.isEmpty() && cost == null && type.isEmpty()) continue
        out.add(TripExpenseDisplayRow(description = description, expenseType = type, cost = cost, currency = currency))
    }
    return out
}

data class TripExpenseDisplayRow(
    val description: String,
    val expenseType: String,
    val cost: Double?,
    val currency: String,
)

fun JsonObject?.rootDivingPrice(): Double? {
    val o = this ?: return null
    val p = o.get("divingPrice") ?: return null
    if (p.isJsonNull) return null
    return when {
        p.isJsonPrimitive && p.asJsonPrimitive.isNumber -> p.asDouble
        p.isJsonPrimitive && p.asJsonPrimitive.isString -> p.asString.trim().toDoubleOrNull()
        else -> null
    }
}

fun JsonObject?.rootNonDivingPrice(): Double? {
    val o = this ?: return null
    val p = o.get("nonDivingPrice") ?: return null
    if (p.isJsonNull) return null
    return when {
        p.isJsonPrimitive && p.asJsonPrimitive.isNumber -> p.asDouble
        p.isJsonPrimitive && p.asJsonPrimitive.isString -> p.asString.trim().toDoubleOrNull()
        else -> null
    }
}

/** Mirrors backend `tripHasPositiveCatalogPrice` — catalog units only. */
fun JsonObject?.tripHasPositivePrice(): Boolean {
    val pd = this ?: return false
    fun positive(n: Double?): Boolean = n != null && n > 0.0
    if (positive(pd.rootDivingPrice()) || positive(pd.rootNonDivingPrice())) return true
    for (row in parseRoomPrices(pd)) {
        if (row.divingPrice > 0.0 || row.nonDivingPrice > 0.0) return true
    }
    for (row in parseCabinPrices(pd)) {
        if (row.divingPrice > 0.0 || row.nonDivingPrice > 0.0) return true
    }
    return false
}

/** True when additional_expenses includes a positive cost. */
fun JsonArray?.hasPositiveAdditionalExpenses(): Boolean {
    if (this == null || size() == 0) return false
    for (i in 0 until size()) {
        val el = get(i)
        if (!el.isJsonObject) continue
        val costPrim = el.asJsonObject.get("cost") ?: continue
        if (costPrim.isJsonNull) continue
        val cost = when {
            costPrim.isJsonPrimitive && costPrim.asJsonPrimitive.isNumber -> costPrim.asDouble
            costPrim.isJsonPrimitive && costPrim.asJsonPrimitive.isString ->
                costPrim.asString.trim().toDoubleOrNull()
            else -> null
        }
        if (cost != null && cost > 0.0) return true
    }
    return false
}

/** Mirrors backend `tripRequiresPayment` — free trips use join, priced use book. */
fun tripRequiresPayment(priceDetails: JsonObject?, additionalExpenses: JsonArray?): Boolean =
    priceDetails.tripHasPositivePrice() || additionalExpenses.hasPositiveAdditionalExpenses()

/** True when room/yacht catalog has positive prices (selection required to quote). */
fun JsonObject?.requiresPriceOptionSelection(): Boolean {
    val pd = this ?: return false
    return parseRoomPrices(pd).any { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 } ||
        parseCabinPrices(pd).any { it.divingPrice > 0.0 || it.nonDivingPrice > 0.0 }
}

/**
 * Room/yacht catalog without a selected option cannot be quoted honestly.
 * When [selectedOptionId] is set, the option row supplies unit prices.
 */
fun JsonObject?.hasUnquotableRoomYachtPrices(selectedOptionId: String? = null): Boolean {
    val pd = this ?: return false
    if (!pd.requiresPriceOptionSelection()) return false
    if (!selectedOptionId.isNullOrBlank()) {
        val rooms = parseRoomPrices(pd)
        val cabins = parseCabinPrices(pd)
        val opt =
            rooms.find { it.id == selectedOptionId }
                ?: cabins.find { it.id == selectedOptionId }
        return opt == null
    }
    return true
}

/** Diving / non-diving units from selected cabin/room option, or root prices. */
fun JsonObject?.guestUnitPrices(selectedOptionId: String?): Pair<Double, Double>? {
    val pd = this ?: return null
    if (pd.requiresPriceOptionSelection()) {
        val id = selectedOptionId?.trim().orEmpty()
        if (id.isEmpty()) return null
        parseRoomPrices(pd).find { it.id == id }?.let {
            return it.divingPrice to it.nonDivingPrice
        }
        parseCabinPrices(pd).find { it.id == id }?.let {
            return it.divingPrice to it.nonDivingPrice
        }
        return null
    }
    val dive = pd.rootDivingPrice()
    val non = pd.rootNonDivingPrice()
    // Both root units absent → $0 catalog (expense-only). Partial null = on request.
    if (dive == null && non == null) return 0.0 to 0.0
    if (dive == null || non == null) return null
    return dive to non
}
