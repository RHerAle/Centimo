package com.rherale.centimo.data

import com.rherale.centimo.domain.BackupMergeResult
import com.rherale.centimo.domain.BackupReceiptEntry
import com.rherale.centimo.domain.BudgetEntry
import com.rherale.centimo.domain.CategoryRule
import com.rherale.centimo.domain.CentimoBackupSnapshot
import com.rherale.centimo.domain.GeocodedStoreLocation
import com.rherale.centimo.domain.ProductNutrition
import com.rherale.centimo.domain.Receipt
import com.rherale.centimo.domain.ShoppingListItem
import com.rherale.centimo.domain.SyncEntityType
import com.rherale.centimo.domain.SyncTombstone
import kotlinx.serialization.json.Json

/**
 * Motor determinista de fusión bidireccional (Last-Write-Wins + tombstones)
 * para sincronizar Google Drive y copias .zip entre múltiples dispositivos sin duplicar tickets.
 */
object BackupMergeEngine {

    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encodeSnapshot(snapshot: CentimoBackupSnapshot): String =
        json.encodeToString(CentimoBackupSnapshot.serializer(), snapshot)

    fun decodeSnapshot(raw: String): CentimoBackupSnapshot =
        json.decodeFromString(CentimoBackupSnapshot.serializer(), raw)

    fun merge(
        local: CentimoBackupSnapshot,
        remote: CentimoBackupSnapshot
    ): BackupMergeResult {
        val maxTombstones = linkedMapOf<Pair<SyncEntityType, String>, SyncTombstone>()
        (local.tombstones + remote.tombstones).forEach { t ->
            val key = t.entityType to t.entityKey
            val prev = maxTombstones[key]
            if (prev == null || t.deletedAt > prev.deletedAt) {
                maxTombstones[key] = t
            }
        }
        val activeTombstones = linkedMapOf<Pair<SyncEntityType, String>, SyncTombstone>()

        // 1) Facturas por resolvedSyncUid
        val localReceiptsByUid = linkedMapOf<String, BackupReceiptEntry>()
        local.receipts.forEach { entry ->
            val uid = entry.receipt.resolvedSyncUid
            val prev = localReceiptsByUid[uid]
            if (prev == null || entry.receipt.updatedAt >= prev.receipt.updatedAt) {
                localReceiptsByUid[uid] = entry.copy(receipt = entry.receipt.copy(syncUid = uid))
            }
        }

        val remoteReceiptsByUid = linkedMapOf<String, BackupReceiptEntry>()
        remote.receipts.forEach { entry ->
            val uid = entry.receipt.resolvedSyncUid
            val prev = remoteReceiptsByUid[uid]
            if (prev == null || entry.receipt.updatedAt >= prev.receipt.updatedAt) {
                remoteReceiptsByUid[uid] = entry.copy(receipt = entry.receipt.copy(syncUid = uid))
            }
        }

        val mergedReceipts = mutableListOf<Receipt>()
        val backupPhotoByUid = linkedMapOf<String, String>()
        var receiptsAdded = 0
        var receiptsUpdated = 0
        var receiptsDeleted = 0

        val allReceiptUids = (localReceiptsByUid.keys + remoteReceiptsByUid.keys)
        for (uid in allReceiptUids) {
            val locEntry = localReceiptsByUid[uid]
            val remEntry = remoteReceiptsByUid[uid]
            val loc = locEntry?.receipt
            val rem = remEntry?.receipt

            val tomb = maxTombstones[SyncEntityType.RECEIPT to uid]
            val latestUpdate = maxOf(loc?.updatedAt ?: 0L, rem?.updatedAt ?: 0L)

            if (tomb != null && tomb.deletedAt >= latestUpdate) {
                activeTombstones[SyncEntityType.RECEIPT to uid] = tomb
                if (loc != null) receiptsDeleted++
                continue
            }

            val photoFileName = remEntry?.backupPhotoFileName?.takeIf { it.isNotBlank() }
                ?: locEntry?.backupPhotoFileName?.takeIf { it.isNotBlank() }
            if (photoFileName != null) {
                backupPhotoByUid[uid] = photoFileName
            }

            val winner: Receipt = when {
                loc == null && rem != null -> {
                    receiptsAdded++
                    rem.copy(id = 0L, imagePath = "", syncUid = uid)
                }
                rem == null && loc != null -> {
                    loc.copy(syncUid = uid)
                }
                loc != null && rem != null -> {
                    val chosen = if (rem.updatedAt > loc.updatedAt) {
                        receiptsUpdated++
                        rem.copy(
                            id = loc.id,
                            imagePath = loc.imagePath,
                            syncUid = uid,
                            drivePhotoFileId = rem.drivePhotoFileId ?: loc.drivePhotoFileId,
                            drivePhotoLink = rem.drivePhotoLink ?: loc.drivePhotoLink
                        )
                    } else {
                        loc.copy(
                            syncUid = uid,
                            drivePhotoFileId = loc.drivePhotoFileId ?: rem.drivePhotoFileId,
                            drivePhotoLink = loc.drivePhotoLink ?: rem.drivePhotoLink
                        )
                    }
                    chosen
                }
                else -> continue
            }

            mergedReceipts += winner
        }

        // Conservar también tombstones de facturas que ya no están en ninguno de los dos snapshots
        maxTombstones.values
            .filter { it.entityType == SyncEntityType.RECEIPT && it.entityKey !in allReceiptUids }
            .forEach { activeTombstones[it.entityType to it.entityKey] = it }

        val sortedReceipts = mergedReceipts.sortedWith(
            compareByDescending<Receipt> { it.dateIso }
                .thenByDescending { it.timeStr }
                .thenByDescending { it.createdAt }
        )

        // 2) Reglas de categoría (LWW por normalizedPattern en mayúsculas)
        val mergedRules = linkedMapOf<String, CategoryRule>()
        (local.categoryRules + remote.categoryRules).forEach { r ->
            val key = r.normalizedPattern.trim().uppercase()
            if (key.isNotEmpty()) {
                val prev = mergedRules[key]
                if (prev == null || r.updatedAt > prev.updatedAt) {
                    mergedRules[key] = r.copy(normalizedPattern = key)
                }
            }
        }

        // 3) Presupuestos (LWW + tombstones)
        val rawBudgets = linkedMapOf<String, BudgetEntry>()
        (local.budgets + remote.budgets).forEach { b ->
            val prev = rawBudgets[b.budgetKey]
            if (prev == null || b.updatedAt > prev.updatedAt) {
                rawBudgets[b.budgetKey] = b
            }
        }
        val mergedBudgets = mutableListOf<BudgetEntry>()
        for ((key, b) in rawBudgets) {
            val tomb = maxTombstones[SyncEntityType.BUDGET to key]
            if (tomb != null && tomb.deletedAt >= b.updatedAt) {
                activeTombstones[SyncEntityType.BUDGET to key] = tomb
            } else {
                mergedBudgets += b
            }
        }
        maxTombstones.values
            .filter { it.entityType == SyncEntityType.BUDGET && it.entityKey !in rawBudgets }
            .forEach { activeTombstones[it.entityType to it.entityKey] = it }

        // 4) Lista de la compra (LWW + tombstones)
        val rawShopping = linkedMapOf<String, ShoppingListItem>()
        (local.shoppingList + remote.shoppingList).forEach { item ->
            val key = item.normalizedKey
            if (key.isNotBlank()) {
                val prev = rawShopping[key]
                if (prev == null || item.updatedAt > prev.updatedAt) {
                    rawShopping[key] = item.copy(id = prev?.id?.takeIf { it > 0L } ?: item.id)
                } else if (prev.id == 0L && item.id > 0L) {
                    rawShopping[key] = prev.copy(id = item.id)
                }
            }
        }
        val mergedShopping = mutableListOf<ShoppingListItem>()
        for ((key, item) in rawShopping) {
            val tomb = maxTombstones[SyncEntityType.SHOPPING_ITEM to key]
            if (tomb != null && tomb.deletedAt >= item.updatedAt) {
                activeTombstones[SyncEntityType.SHOPPING_ITEM to key] = tomb
            } else {
                mergedShopping += item
            }
        }
        maxTombstones.values
            .filter { it.entityType == SyncEntityType.SHOPPING_ITEM && it.entityKey !in rawShopping }
            .forEach { activeTombstones[it.entityType to it.entityKey] = it }

        val sortedShopping = mergedShopping.sortedWith(
            compareBy<ShoppingListItem> { it.isChecked }
                .thenByDescending { it.createdAt }
        )

        // 5) Caché nutricional (LWW por matchKey)
        val mergedNutrition = linkedMapOf<String, ProductNutrition>()
        (local.nutritionCache + remote.nutritionCache).forEach { n ->
            val prev = mergedNutrition[n.matchKey]
            if (prev == null || n.updatedAt > prev.updatedAt) {
                mergedNutrition[n.matchKey] = n
            }
        }

        // 6) Ubicaciones geocodificadas (LWW por locationKey)
        val mergedLocations = linkedMapOf<String, GeocodedStoreLocation>()
        (local.storeLocations + remote.storeLocations).forEach { loc ->
            val prev = mergedLocations[loc.locationKey]
            if (prev == null || loc.updatedAt > prev.updatedAt) {
                mergedLocations[loc.locationKey] = loc
            }
        }

        return BackupMergeResult(
            receipts = sortedReceipts,
            categoryRules = mergedRules.values.sortedByDescending { it.updatedAt },
            budgets = mergedBudgets,
            shoppingList = sortedShopping,
            nutritionCache = mergedNutrition,
            storeLocations = mergedLocations,
            tombstones = activeTombstones.values.toList(),
            receiptsAdded = receiptsAdded,
            receiptsUpdated = receiptsUpdated,
            receiptsDeleted = receiptsDeleted,
            backupPhotoByUid = backupPhotoByUid
        )
    }
}
