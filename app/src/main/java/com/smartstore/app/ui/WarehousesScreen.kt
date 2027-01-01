package com.smartstore.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartstore.app.data.Product
import com.smartstore.app.data.StockLevelAlert
import com.smartstore.app.data.Warehouse
import com.smartstore.app.data.WarehouseEngine
import com.smartstore.app.data.WarehouseState
import com.smartstore.app.data.WarehouseStock
import com.smartstore.app.data.WarehouseStore

@Composable
fun WarehousesScreen(
    products: List<Product>
) {
    val context = LocalContext.current
    val sc = LocalSmartStoreColors.current
    var state by remember { mutableStateOf(WarehouseStore.load(context, products)) }

    LaunchedEffect(products) {
        val synced = WarehouseStore.syncFromProducts(state, products)
        if (synced != state) {
            state = synced
            WarehouseStore.save(context, synced)
        }
    }

    var selectedWarehouseId by remember { mutableStateOf(state.warehouses.first().id) }
    var showAddWarehouse by remember { mutableStateOf(false) }
    var transferTarget by remember { mutableStateOf<WarehouseStock?>(null) }
    var editLimitsTarget by remember { mutableStateOf<WarehouseStock?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var onlyLow by remember { mutableStateOf(false) }

    val activeWarehouse = state.warehouses.firstOrNull { it.id == selectedWarehouseId }
        ?: state.warehouses.first()
    val productsById = remember(products) { products.associateBy { it.id } }
    val allWarehouseStocks = remember(state.stocks, activeWarehouse.id) {
        state.stocks.filter { it.warehouseId == activeWarehouse.id }
            .sortedBy { productsById[it.productId]?.name ?: "" }
    }
    val activeStocks = remember(allWarehouseStocks, productsById, query, onlyLow) {
        val q = query.trim().lowercase()
        allWarehouseStocks.filter { st ->
            val matchAlert = !onlyLow || WarehouseEngine.levelAlert(st) == StockLevelAlert.LOW
            val pName = productsById[st.productId]?.name?.lowercase() ?: ""
            val matchQuery = q.isEmpty() || pName.contains(q)
            matchAlert && matchQuery
        }
    }
    val totalValuation = remember(state.warehouses, state.stocks, products) {
        state.warehouses.sumOf { WarehouseEngine.valuationAtCost(it.id, state.stocks, products) }
    }
    val selectedValuation = remember(activeWarehouse.id, state.stocks, products) {
        WarehouseEngine.valuationAtCost(activeWarehouse.id, state.stocks, products)
    }
    val lowCount = remember(allWarehouseStocks) {
        allWarehouseStocks.count { WarehouseEngine.levelAlert(it) == StockLevelAlert.LOW }
    }

    fun updateState(next: WarehouseState) {
        state = next
        WarehouseStore.save(context, next)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(WarehouseStore.encodeState(state).toByteArray(Charsets.UTF_8))
                } ?: error("تعذّر إنشاء الملف")
            }.onSuccess {
                feedback = tr("تم تصدير نسخة المخازن")
            }.onFailure {
                feedback = it.message ?: tr("فشل التصدير")
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val raw = context.contentResolver.openInputStream(uri)?.use { inp ->
                    inp.readBytes().toString(Charsets.UTF_8)
                } ?: error("تعذّرت قراءة الملف")
                val restored = WarehouseStore.syncFromProducts(WarehouseStore.decodeState(raw), products)
                updateState(restored)
                selectedWarehouseId = restored.warehouses.first().id
            }.onSuccess {
                feedback = tr("تمت استعادة نسخة المخازن")
            }.onFailure {
                feedback = it.message ?: tr("فشلت الاستعادة")
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Hero Summary Card (Slate & Royal Blue Fintech Theme)
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(BrandHeroBrush)
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("إدارة المخازن"),
                                color = Color.White,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("تكلفة الكل: {0}", money(totalValuation)),
                                color = Color.White.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            color = CyanAccent.copy(alpha = 0.18f),
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(1.dp, CyanAccent.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "Enterprise",
                                color = CyanAccent,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HeroWhStat(
                            label = tr("المخازن"),
                            value = state.warehouses.size.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        HeroWhStat(
                            label = tr("قيمة المخزن"),
                            value = money(selectedValuation),
                            modifier = Modifier.weight(1.3f)
                        )
                        HeroWhStat(
                            label = tr("تنبيهات النقص"),
                            value = lowCount.toString(),
                            accent = if (lowCount > 0) AmberWarn else EmeraldProfit,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Feedback Banner
        feedback?.let { msg ->
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = sc.successBg,
                    border = BorderStroke(1.dp, sc.successFg.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            msg,
                            color = sc.successFg,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { feedback = null }) {
                            Text(tr("إخفاء"), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }

        // Warehouse Selector Row + Add Button
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.warehouses.forEach { w ->
                    val selected = w.id == activeWarehouse.id
                    FilterChip(
                        selected = selected,
                        onClick = { selectedWarehouseId = w.id },
                        label = {
                            Text(
                                w.name,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
                FilledTonalButton(
                    onClick = { showAddWarehouse = true },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(SmartIcons.Add, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(tr("مخزن جديد"), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { exportLauncher.launch("smartstore-warehouses.sswh") },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(tr("تصدير"), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("*/*")) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(tr("استعادة"), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        // Compact Search + Low-Stock Filter
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(tr("بحث عن منتج..."), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(SmartIcons.Search, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = onlyLow,
                    onClick = { onlyLow = !onlyLow },
                    label = {
                        Text(
                            tr("النواقص"),
                            maxLines = 1,
                            softWrap = false,
                            fontWeight = if (onlyLow) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                )
            }
        }

        // Stock Items in Active Warehouse
        if (activeStocks.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = sc.elevatedSurface),
                    border = BorderStroke(1.dp, sc.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            tr("لا توجد منتجات في هذا المخزن"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            tr("يمكنك تحويل بضاعة من مخزن آخر لتعبئته."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(activeStocks, key = { "${it.warehouseId}_${it.productId}" }) { stock ->
                val product = productsById[stock.productId]
                val alert = WarehouseEngine.levelAlert(stock)
                val (badgeLabel, badgeBg, badgeFg) = when (alert) {
                    StockLevelAlert.LOW -> Triple(tr("منخفض"), sc.dangerBg, sc.dangerFg)
                    StockLevelAlert.OVERSTOCK -> Triple(tr("فائض"), sc.warnBg, sc.warnFg)
                    StockLevelAlert.OPTIMAL -> Triple(tr("متوازن"), sc.successBg, sc.successFg)
                }
                val unitCost = (product?.cost ?: 0.0).coerceAtLeast(0.0)
                val lineValue = stock.qty * unitCost

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = sc.elevatedSurface),
                    border = BorderStroke(1.dp, sc.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    product?.name ?: tr("منتج #{0}", stock.productId),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    tr("الحد: {0} - {1}", stock.minQty, stock.maxQty),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            SmartStatusPill(
                                text = badgeLabel,
                                containerColor = badgeBg,
                                contentColor = badgeFg,
                                leadingDot = true
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                tr("الكمية: {0}", stock.qty),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                            Text(
                                money(lineValue),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { editLimitsTarget = stock },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(tr("الحدود"), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            }
                            Button(
                                onClick = { transferTarget = stock },
                                enabled = state.warehouses.size >= 2 && stock.qty > 0,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                            ) {
                                Text(tr("تحويل"), maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }

        // Recent Transfers Card
        if (state.transfers.isNotEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = sc.elevatedSurface),
                    border = BorderStroke(1.dp, sc.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            tr("آخر التحويلات"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                        val whNames = state.warehouses.associate { it.id to it.name }
                        state.transfers.takeLast(8).asReversed().forEach { rec ->
                            val pName = productsById[rec.productId]?.name ?: "#${rec.productId}"
                            val fromName = whNames[rec.fromWarehouseId] ?: "#${rec.fromWarehouseId}"
                            val toName = whNames[rec.toWarehouseId] ?: "#${rec.toWarehouseId}"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "$pName × ${rec.qty}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "$fromName → $toName",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    dateText(rec.date),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddWarehouse) {
        var name by remember { mutableStateOf("") }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showAddWarehouse = false },
            title = { Text(tr("إضافة مخزن جديد"), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it; err = null },
                        label = { Text(tr("اسم المخزن")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    err?.let { Text(it, color = RoseAlert, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val res = runCatching { WarehouseStore.addWarehouse(state, name) }
                    res.onSuccess { next ->
                        updateState(next)
                        selectedWarehouseId = next.warehouses.last().id
                        feedback = tr("تمت إضافة المخزن بنجاح")
                        showAddWarehouse = false
                    }.onFailure { err = it.message }
                }) { Text(tr("حفظ")) }
            },
            dismissButton = { TextButton(onClick = { showAddWarehouse = false }) { Text(tr("إلغاء")) } }
        )
    }

    transferTarget?.let { src ->
        val destinations = state.warehouses.filter { it.id != src.warehouseId }
        if (destinations.isNotEmpty()) {
            var toId by remember(src) { mutableStateOf(destinations.first().id) }
            var qtyText by remember(src) { mutableStateOf("1") }
            var note by remember(src) { mutableStateOf("") }
            var err by remember(src) { mutableStateOf<String?>(null) }
            val pName = productsById[src.productId]?.name ?: "#${src.productId}"

            AlertDialog(
                onDismissRequest = { transferTarget = null },
                title = { Text(tr("تحويل: {0}", pName), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            tr("المتاح: {0}", src.qty),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            destinations.forEach { d ->
                                FilterChip(
                                    selected = toId == d.id,
                                    onClick = { toId = d.id },
                                    label = { Text(d.name, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = qtyText,
                            onValueChange = { qtyText = it.filter { ch -> ch.isDigit() }; err = null },
                            label = { Text(tr("الكمية")) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text(tr("ملاحظة (اختياري)")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        err?.let { Text(it, color = RoseAlert, style = MaterialTheme.typography.bodySmall) }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val qty = qtyText.toIntOrNull() ?: 0
                        val res = runCatching {
                            WarehouseStore.performTransfer(state, src.warehouseId, toId, src.productId, qty, note)
                        }
                        res.onSuccess { next ->
                            updateState(next)
                            feedback = tr("تم تحويل {0} بنجاح", qty)
                            transferTarget = null
                        }.onFailure { err = it.message }
                    }) { Text(tr("تأكيد")) }
                },
                dismissButton = { TextButton(onClick = { transferTarget = null }) { Text(tr("إلغاء")) } }
            )
        }
    }

    editLimitsTarget?.let { st ->
        var minText by remember(st) { mutableStateOf(st.minQty.toString()) }
        var maxText by remember(st) { mutableStateOf(st.maxQty.toString()) }
        var err by remember(st) { mutableStateOf<String?>(null) }
        val pName = productsById[st.productId]?.name ?: "#${st.productId}"

        AlertDialog(
            onDismissRequest = { editLimitsTarget = null },
            title = { Text(tr("حدود المخزون: {0}", pName), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minText,
                        onValueChange = { minText = it.filter { ch -> ch.isDigit() }; err = null },
                        label = { Text(tr("الحد الأدنى")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = maxText,
                        onValueChange = { maxText = it.filter { ch -> ch.isDigit() }; err = null },
                        label = { Text(tr("الحد الأقصى")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    err?.let { Text(it, color = RoseAlert, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val minQ = minText.toIntOrNull() ?: 0
                    val maxQ = maxText.toIntOrNull() ?: 0
                    val res = runCatching {
                        WarehouseStore.updateLimits(state, st.warehouseId, st.productId, minQ, maxQ)
                    }
                    res.onSuccess { next ->
                        updateState(next)
                        feedback = tr("تم تحديث حدود المخزون")
                        editLimitsTarget = null
                    }.onFailure { err = it.message }
                }) { Text(tr("حفظ")) }
            },
            dismissButton = { TextButton(onClick = { editLimitsTarget = null }) { Text(tr("إلغاء")) } }
        )
    }
}

@Composable
private fun HeroWhStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.White
) {
    Surface(
        modifier = modifier,
        color = Color.White.copy(alpha = 0.09f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                color = accent,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
