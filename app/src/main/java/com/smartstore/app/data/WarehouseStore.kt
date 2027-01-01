package com.smartstore.app.data

import android.content.Context

data class WarehouseState(
    val warehouses: List<Warehouse> = listOf(Warehouse(id = 1L, name = "المخزن الرئيسي", isDefault = true)),
    val stocks: List<WarehouseStock> = emptyList(),
    val transfers: List<StockTransferRecord> = emptyList()
)

/**
 * تخزين محلي خفيف لتعدد المخازن (مخصص لنسخة Enterprise دون تغيير مخطط Room في Standard).
 * يضم دالتي ترميز/فك ترميز نصي نقي لا تعتمدان على Android لتمكين اختبار الوحدة على JVM.
 */
object WarehouseStore {
    private const val PREFS_NAME = "smartstore_enterprise_warehouses"
    private const val KEY_STATE = "warehouse_state_v1"
    private const val MAX_TRANSFERS = 120

    private fun enc(s: String): String =
        s.replace("\\", "\\\\")
            .replace("\t", "\\t")
            .replace("\n", "\\n")
            .replace("\r", "\\r")

    private fun dec(s: String): String {
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    '\\' -> sb.append('\\')
                    't' -> sb.append('\t')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    else -> sb.append(s[i + 1])
                }
                i += 2
            } else {
                sb.append(c)
                i += 1
            }
        }
        return sb.toString()
    }

    fun encodeState(state: WarehouseState): String {
        val sb = StringBuilder()
        state.warehouses.forEach { w ->
            sb.append("W\t").append(w.id).append('\t').append(enc(w.name)).append('\t').append(if (w.isDefault) 1 else 0).append('\n')
        }
        state.stocks.forEach { s ->
            sb.append("S\t").append(s.warehouseId).append('\t').append(s.productId).append('\t')
                .append(s.qty).append('\t').append(s.minQty).append('\t').append(s.maxQty).append('\n')
        }
        state.transfers.takeLast(MAX_TRANSFERS).forEach { t ->
            sb.append("T\t").append(t.fromWarehouseId).append('\t').append(t.toWarehouseId).append('\t')
                .append(t.productId).append('\t').append(t.qty).append('\t').append(t.date).append('\t')
                .append(enc(t.note)).append('\n')
        }
        return sb.toString()
    }

    fun decodeState(raw: String): WarehouseState {
        if (raw.isBlank()) return WarehouseState()
        val warehouses = mutableListOf<Warehouse>()
        val stocks = mutableListOf<WarehouseStock>()
        val transfers = mutableListOf<StockTransferRecord>()

        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            val p = line.split('\t')
            when (p.firstOrNull()) {
                "W" -> if (p.size >= 4) {
                    val id = p[1].toLongOrNull() ?: return@forEach
                    warehouses += Warehouse(id = id, name = dec(p[2]), isDefault = p[3] == "1")
                }
                "S" -> if (p.size >= 6) {
                    val wId = p[1].toLongOrNull() ?: return@forEach
                    val pId = p[2].toLongOrNull() ?: return@forEach
                    val qty = p[3].toIntOrNull() ?: return@forEach
                    val minQ = p[4].toIntOrNull() ?: 5
                    val maxQ = p[5].toIntOrNull() ?: 100
                    stocks += WarehouseStock(wId, pId, qty, minQ, maxQ)
                }
                "T" -> if (p.size >= 7) {
                    val fromId = p[1].toLongOrNull() ?: return@forEach
                    val toId = p[2].toLongOrNull() ?: return@forEach
                    val pId = p[3].toLongOrNull() ?: return@forEach
                    val qty = p[4].toIntOrNull() ?: return@forEach
                    val date = p[5].toLongOrNull() ?: 0L
                    transfers += StockTransferRecord(fromId, toId, pId, qty, date, dec(p[6]))
                }
            }
        }

        val safeWarehouses = if (warehouses.isEmpty()) {
            listOf(Warehouse(id = 1L, name = "المخزن الرئيسي", isDefault = true))
        } else {
            warehouses
        }
        return WarehouseState(safeWarehouses, stocks, transfers)
    }

    /**
     * يضمن وجود كل منتج من قاعدة البيانات في المخزن الافتراضي دون الكتابة فوق توزيع المخازن الحالي.
     */
    fun syncFromProducts(state: WarehouseState, products: List<Product>): WarehouseState {
        val defaultWh = state.warehouses.firstOrNull { it.isDefault } ?: state.warehouses.first()
        val trackedProductIds = state.stocks.map { it.productId }.toSet()
        val missing = products.filter { it.id !in trackedProductIds }.map { p ->
            WarehouseStock(
                warehouseId = defaultWh.id,
                productId = p.id,
                qty = p.qty.coerceAtLeast(0),
                minQty = p.minQty.coerceAtLeast(1),
                maxQty = (p.qty.coerceAtLeast(20) * 3).coerceAtLeast(20)
            )
        }
        if (missing.isEmpty()) return state
        return state.copy(stocks = state.stocks + missing)
    }

    fun addWarehouse(state: WarehouseState, name: String): WarehouseState {
        val clean = name.trim()
        require(clean.isNotEmpty()) { "اسم المخزن مطلوب" }
        require(state.warehouses.none { it.name.equals(clean, ignoreCase = true) }) { "يوجد مخزن بنفس الاسم" }
        val nextId = (state.warehouses.maxOfOrNull { it.id } ?: 0L) + 1L
        return state.copy(warehouses = state.warehouses + Warehouse(id = nextId, name = clean, isDefault = false))
    }

    fun updateLimits(
        state: WarehouseState,
        warehouseId: Long,
        productId: Long,
        minQty: Int,
        maxQty: Int
    ): WarehouseState {
        require(minQty >= 0) { "الحد الأدنى لا يمكن أن يكون سالباً" }
        require(maxQty >= minQty) { "الحد الأقصى يجب أن يكون أكبر أو يساوي الحد الأدنى" }
        val updated = state.stocks.map { s ->
            if (s.warehouseId == warehouseId && s.productId == productId) {
                s.copy(minQty = minQty, maxQty = maxQty)
            } else {
                s
            }
        }
        return state.copy(stocks = updated)
    }

    fun performTransfer(
        state: WarehouseState,
        fromWarehouseId: Long,
        toWarehouseId: Long,
        productId: Long,
        qty: Int,
        note: String = "",
        now: Long = System.currentTimeMillis()
    ): WarehouseState {
        val res = WarehouseEngine.transferStock(
            stocks = state.stocks,
            fromWarehouseId = fromWarehouseId,
            toWarehouseId = toWarehouseId,
            productId = productId,
            qty = qty,
            now = now,
            note = note.trim()
        )
        return state.copy(
            stocks = res.updatedStocks,
            transfers = (state.transfers + res.record).takeLast(MAX_TRANSFERS)
        )
    }

    fun load(context: Context, products: List<Product>): WarehouseState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_STATE, "") ?: ""
        val synced = syncFromProducts(decodeState(raw), products)
        if (raw.isBlank() || synced != decodeState(raw)) {
            save(context, synced)
        }
        return synced
    }

    fun save(context: Context, state: WarehouseState) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_STATE, encodeState(state)).apply()
    }
}
