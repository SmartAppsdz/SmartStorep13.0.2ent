package com.smartstore.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class WarehouseEngineTest {

    @Test
    fun transferConservesTotalStockAcrossWarehouses() {
        val initial = listOf(
            WarehouseStock(warehouseId = 1L, productId = 10L, qty = 20),
            WarehouseStock(warehouseId = 2L, productId = 10L, qty = 5)
        )
        val result = WarehouseEngine.transferStock(initial, fromWarehouseId = 1L, toWarehouseId = 2L, productId = 10L, qty = 8, now = 1000L)

        assertEquals(12, result.updatedStocks.first { it.warehouseId == 1L }.qty)
        assertEquals(13, result.updatedStocks.first { it.warehouseId == 2L }.qty)
        assertEquals(25, result.updatedStocks.sumOf { it.qty })
        assertEquals(8, result.record.qty)
    }

    @Test
    fun transferCreatesDestinationEntryIfMissing() {
        val initial = listOf(WarehouseStock(warehouseId = 1L, productId = 10L, qty = 10))
        val result = WarehouseEngine.transferStock(initial, fromWarehouseId = 1L, toWarehouseId = 3L, productId = 10L, qty = 4)

        assertEquals(6, result.updatedStocks.first { it.warehouseId == 1L }.qty)
        assertEquals(4, result.updatedStocks.first { it.warehouseId == 3L }.qty)
    }

    @Test
    fun transferRejectsInsufficientSourceStock() {
        val initial = listOf(WarehouseStock(warehouseId = 1L, productId = 10L, qty = 3))
        val error = runCatching {
            WarehouseEngine.transferStock(initial, fromWarehouseId = 1L, toWarehouseId = 2L, productId = 10L, qty = 5)
        }.exceptionOrNull()
        assertNotNull(error)
    }

    @Test
    fun transferRejectsSameWarehouse() {
        val initial = listOf(WarehouseStock(warehouseId = 1L, productId = 10L, qty = 10))
        val error = runCatching {
            WarehouseEngine.transferStock(initial, fromWarehouseId = 1L, toWarehouseId = 1L, productId = 10L, qty = 2)
        }.exceptionOrNull()
        assertNotNull(error)
    }

    @Test
    fun computesValuationAndMinMaxAlerts() {
        val products = listOf(Product(id = 10L, name = "قهوة", cost = 50.0, price = 90.0, qty = 10))
        val stocks = listOf(
            WarehouseStock(1L, 10L, qty = 2, minQty = 5, maxQty = 20),
            WarehouseStock(2L, 10L, qty = 25, minQty = 5, maxQty = 20),
            WarehouseStock(3L, 10L, qty = 10, minQty = 5, maxQty = 20)
        )
        assertEquals(100.0, WarehouseEngine.valuationAtCost(1L, stocks, products), 0.001)
        assertEquals(StockLevelAlert.LOW, WarehouseEngine.levelAlert(stocks[0]))
        assertEquals(StockLevelAlert.OVERSTOCK, WarehouseEngine.levelAlert(stocks[1]))
        assertEquals(StockLevelAlert.OPTIMAL, WarehouseEngine.levelAlert(stocks[2]))
    }

    @Test
    fun summarizeAllAggregatesCountsAndValuationPerWarehouse() {
        val warehouses = listOf(
            Warehouse(1L, "الرئيسي", isDefault = true),
            Warehouse(2L, "الفرع", isDefault = false)
        )
        val products = listOf(
            Product(id = 1L, name = "A", cost = 10.0, price = 20.0, qty = 10),
            Product(id = 2L, name = "B", cost = 25.0, price = 40.0, qty = 5)
        )
        val stocks = listOf(
            WarehouseStock(1L, 1L, qty = 3, minQty = 5, maxQty = 20),
            WarehouseStock(1L, 2L, qty = 10, minQty = 2, maxQty = 8),
            WarehouseStock(2L, 1L, qty = 4, minQty = 2, maxQty = 10)
        )
        val summaries = WarehouseEngine.summarizeAll(warehouses, stocks, products)
        assertEquals(2, summaries.size)
        val main = summaries[0]
        assertEquals(2, main.skuCount)
        assertEquals(13, main.totalUnits)
        assertEquals(1, main.lowCount)
        assertEquals(1, main.overstockCount)
        assertEquals(280.0, main.costValue, 0.001)
        val branch = summaries[1]
        assertEquals(1, branch.skuCount)
        assertEquals(4, branch.totalUnits)
        assertEquals(40.0, branch.costValue, 0.001)
    }
}
