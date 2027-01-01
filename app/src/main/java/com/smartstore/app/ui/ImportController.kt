package com.smartstore.app.ui

import com.smartstore.app.data.ContactImportEngine
import com.smartstore.app.data.Customer
import com.smartstore.app.data.Product
import com.smartstore.app.data.ProductImportEngine
import com.smartstore.app.data.SplitStoreRepository
import com.smartstore.app.data.Supplier

/**
 * وحدة مساعدة لاستيراد المنتجات والزبائن والموردين من جداول البيانات إلى القاعدة المنفصلة.
 * تفصل منطق التحويل والمطابقة عن `MainViewModel` دون تغيير أي واجهة برمجية عامة.
 */
internal object ImportController {

    suspend fun importProducts(
        splitStore: SplitStoreRepository,
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: ProductImportEngine.Mapping,
        onDuplicate: String = "update"
    ): String {
        val existing = splitStore.products()
        val byName = existing.associateBy { it.name.trim().lowercase() }
        val bySku = existing.filter { it.sku.isNotBlank() }.associateBy { it.sku.trim().lowercase() }

        val toWrite = mutableListOf<Product>()
        val result = ProductImportEngine.commit(
            headers, dataRows, mapping, byName, bySku, onDuplicate
        ) { product ->
            toWrite.add(product)
        }
        if (toWrite.isNotEmpty()) {
            splitStore.importProductsBatch(toWrite)
        }
        return buildString {
            append("تم الاستيراد: ")
            append("${result.inserted} جديد")
            append("، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
            if (result.issues.isNotEmpty()) append(" — ${result.issues.size} تنبيه")
        }
    }

    suspend fun importCustomers(
        splitStore: SplitStoreRepository,
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: ContactImportEngine.Mapping,
        onDuplicate: String = "update"
    ): String {
        val existing = splitStore.customers()
        val byName = existing.associate { it.name.trim().lowercase() to (it.id to it.debt) }
        val toWrite = mutableListOf<Customer>()
        val result = ContactImportEngine.commit(headers, dataRows, mapping, byName, onDuplicate) { id, name, phone, address, taxId, notes, debt ->
            toWrite.add(
                Customer(
                    id = id,
                    name = name,
                    phone = phone,
                    address = address,
                    taxId = taxId,
                    notes = notes,
                    debt = debt
                )
            )
        }
        if (toWrite.isNotEmpty()) splitStore.importCustomersBatch(toWrite)
        return buildString {
            append("زبائن: ")
            append("${result.inserted} جديد، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
        }
    }

    suspend fun importSuppliers(
        splitStore: SplitStoreRepository,
        headers: List<String>,
        dataRows: List<List<String>>,
        mapping: ContactImportEngine.Mapping,
        onDuplicate: String = "update"
    ): String {
        val existing = splitStore.suppliers()
        val byName = existing.associate { it.name.trim().lowercase() to (it.id to it.debt) }
        val toWrite = mutableListOf<Supplier>()
        val result = ContactImportEngine.commit(headers, dataRows, mapping, byName, onDuplicate) { id, name, phone, address, taxId, notes, debt ->
            toWrite.add(
                Supplier(
                    id = id,
                    name = name,
                    phone = phone,
                    address = address,
                    taxId = taxId,
                    notes = notes,
                    debt = debt
                )
            )
        }
        if (toWrite.isNotEmpty()) splitStore.importSuppliersBatch(toWrite)
        return buildString {
            append("موردون: ")
            append("${result.inserted} جديد، ${result.updated} محدّث")
            if (result.skipped > 0) append("، ${result.skipped} متجاوز")
        }
    }
}
