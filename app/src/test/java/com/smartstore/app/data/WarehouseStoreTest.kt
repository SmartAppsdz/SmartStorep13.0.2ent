package com.smartstore.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WarehouseStoreTest {

    @Test
    fun encodeDecodeRoundTripPreservesArabicAndSpecialChars() {
        val original = WarehouseState(
            warehouses = listOf(
                Warehouse(1L, "المخزن الرئيسي", isDefault = true),
                Warehouse(2L, "فرع\tالوسط\\شمال", isDefault = false)
            ),
            stocks = listOf(
                WarehouseStock(1L, 10L, qty = 15, minQty = 4, maxQty = 50),
                WarehouseStock(2L, 10L, qty = 7, minQty = 2, maxQty = 30)
            ),
            transfers = listOf(
                StockTransferRecord(1L, 2L, 10L, qty = 3, date = 123456L, note = "نقل\nعاجل")
            )
        )
        val encoded = WarehouseStore.encodeState(original)
        val decoded = WarehouseStore.decodeState(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun syncFromProductsAddsOnlyMissingProductsToDefaultWarehouse() {
        val initial = WarehouseState(
            warehouses = listOf(
                Warehouse(1L, "الرئيسي", isDefault = true),
                Warehouse(2L, "الثانوي", isDefault = false)
            ),
            stocks = listOf(WarehouseStock(2L, 1L, qty = 5, minQty = 2, maxQty = 20))
        )
        val products = listOf(
            Product(id = 1L, name = "منتج موجود بالثانوي", cost = 10.0, price = 20.0, qty = 5),
            Product(id = 2L, name = "منتج جديد", cost = 50.0, price = 80.0, qty = 12, minQty = 3)
        )
        val synced = WarehouseStore.syncFromProducts(initial, products)
        assertEquals(2, synced.stocks.size)
        assertTrue(synced.stocks.any { it.warehouseId == 2L && it.productId == 1L && it.qty == 5 })
        assertTrue(synced.stocks.any { it.warehouseId == 1L && it.productId == 2L && it.qty == 12 && it.minQty == 3 })
    }

    @Test
    fun addWarehouseAndPerformTransferUpdatesStateSafely() {
        val initial = WarehouseState(
            warehouses = listOf(Warehouse(1L, "الرئيسي", isDefault = true)),
            stocks = listOf(WarehouseStock(1L, 10L, qty = 20, minQty = 5, maxQty = 40))
        )
        val withBranch = WarehouseStore.addWarehouse(initial, "فرع الجنوب")
        assertEquals(2, withBranch.warehouses.size)
        val duplicateErr = runCatching { WarehouseStore.addWarehouse(withBranch, "فرع الجنوب") }.exceptionOrNull()
        assertNotNull(duplicateErr)

        val branchId = withBranch.warehouses.last().id
        val transferred = WarehouseStore.performTransfer(withBranch, 1L, branchId, 10L, qty = 6, note = "تزويد", now = 999L)
        assertEquals(14, transferred.stocks.first { it.warehouseId == 1L && it.productId == 10L }.qty)
        assertEquals(6, transferred.stocks.first { it.warehouseId == branchId && it.productId == 10L }.qty)
        assertEquals(1, transferred.transfers.size)

        val updatedLimits = WarehouseStore.updateLimits(transferred, branchId, 10L, minQty = 4, maxQty = 25)
        val dst = updatedLimits.stocks.first { it.warehouseId == branchId && it.productId == 10L }
        assertEquals(4, dst.minQty)
        assertEquals(25, dst.maxQty)
    }
}
