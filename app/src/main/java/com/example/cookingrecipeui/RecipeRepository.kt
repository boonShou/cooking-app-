package com.example.cookingrecipeui

import android.content.Context
import com.example.cookingrecipeui.data.local.AppDatabase
import com.example.cookingrecipeui.data.local.CategoryDao
import com.example.cookingrecipeui.data.local.CategoryEntity
import com.example.cookingrecipeui.data.local.RecipeDao
import com.example.cookingrecipeui.data.local.RecipeEntity
import com.example.cookingrecipeui.data.local.SyncStatus
import com.example.cookingrecipeui.data.local.toEntity
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class Recipe(
    val id: String,
    val title: String,
    val category: String,
    val prepTime: String,
    val calories: String,
    val rating: String = "4.8",
    val chefName: String = "Guest Chef",
    val description: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val imageUri: String? = null,       // Local file path or remote URL
    val drawableResId: Int? = null,     // Fallback built-in XML drawable (e.g. R.drawable.img_pasta)
    var isSaved: Boolean = false,
    val country: String = "🌍 International", // Specific Country / Cuisine Origin
    val authorUid: String = "",
    val authorRole: String = "",
    val authorAvatarBase64: String = "",
    val photoBase64: String = "",
    val likesCount: Int = 0,
    val librarySource: String = "",     // "", "CHEF_LIBRARY", "COMMUNITY_LIBRARY"
    val isFeatured: Boolean = false
)

object RecipeRepository {
    private const val PREFS_NAME = "cooking_app_prefs"
    private const val KEY_RECIPES = "saved_recipes_json"
    private const val KEY_RECIPES_MIGRATED_TO_ROOM = "recipes_migrated_to_room_v1"
    private const val KEY_CATEGORIES_MIGRATED_TO_ROOM = "categories_migrated_to_room_v2"
    private const val KEY_CUSTOM_CATEGORIES = "custom_categories_json"
    private const val KEY_GLOBAL_CATEGORIES = "global_categories_json"
    private const val KEY_CATEGORY_ORDER = "category_order_json"
    private const val KEY_CATEGORY_META = "category_meta_json"
    private const val KEY_HIDDEN_DEFAULT_CATEGORIES = "hidden_default_categories_json"
    private const val KEY_COOKED_COUNT = "cooked_count"
    private const val KEY_USER_NAME = "user_name"
    private const val KEY_USER_EMAIL = "user_email"
    private const val KEY_IS_LOGGED_IN = "is_logged_in"
    const val TRASH_RETENTION_DAYS = 30
    private val gson = Gson()

    val DEFAULT_CATEGORIES: List<String> = listOf(
        "Western", "Asian", "Dessert", "Pizza", "Burger", "Coffee", "Healthy", "Breakfast"
    )

    private fun categoryDao(context: Context): CategoryDao {
        return AppDatabase.getInstance(context).categoryDao()
    }

    /**
     * One-time automatic migration of legacy category SharedPreferences JSON
     * (global, custom, order, visual metadata, hidden defaults) into the Room SQLite `categories` table.
     */
    @Synchronized
    fun ensureCategoriesMigrated(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dao = categoryDao(context)
        if (!prefs.getBoolean(KEY_CATEGORIES_MIGRATED_TO_ROOM, false)) {
            val legacyGlobal = readLegacyStringList(prefs, KEY_GLOBAL_CATEGORIES)
                .mapNotNull { normalizeCategoryLabel(it) }
                .distinctBy { it.lowercase() }
                .ifEmpty { DEFAULT_CATEGORIES }
            val legacyCustom = readLegacyStringList(prefs, KEY_CUSTOM_CATEGORIES)
                .map { it.trim() }
                .filter { it.isNotBlank() }
            val legacyOrder = readLegacyStringList(prefs, KEY_CATEGORY_ORDER)
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            val legacyHidden = readLegacyStringList(prefs, KEY_HIDDEN_DEFAULT_CATEGORIES)
                .map { it.trim().lowercase() }
                .filter { it.isNotBlank() }
                .toSet()
            val legacyMeta: Map<String, CategoryVisualMeta> = try {
                val json = prefs.getString(KEY_CATEGORY_META, null)
                if (json.isNullOrBlank()) emptyMap()
                else {
                    val type = object : TypeToken<Map<String, CategoryVisualMeta>>() {}.type
                    gson.fromJson<Map<String, CategoryVisualMeta>>(json, type) ?: emptyMap()
                }
            } catch (_: Throwable) {
                emptyMap()
            }

            val now = System.currentTimeMillis()
            val orderIndexMap = legacyOrder.withIndex().associate { it.value.lowercase() to it.index }
            val combined = LinkedHashMap<String, CategoryEntity>()
            var fallbackSort = legacyOrder.size

            legacyGlobal.forEach { name ->
                val id = CategoryEntity.normalizeId(name)
                val meta = legacyMeta[id]
                combined[id] = CategoryEntity(
                    id = id,
                    name = name,
                    sortOrder = orderIndexMap[id] ?: fallbackSort++,
                    isGlobal = true,
                    isHidden = id in legacyHidden,
                    iconMetaJson = CategoryEntity.encodeMeta(meta),
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = now
                )
            }
            legacyCustom.forEach { name ->
                val id = CategoryEntity.normalizeId(name)
                if (!combined.containsKey(id)) {
                    val meta = legacyMeta[id]
                    combined[id] = CategoryEntity(
                        id = id,
                        name = name,
                        sortOrder = orderIndexMap[id] ?: fallbackSort++,
                        isGlobal = false,
                        isHidden = id in legacyHidden,
                        iconMetaJson = CategoryEntity.encodeMeta(meta),
                        syncStatus = SyncStatus.PENDING_UPLOAD,
                        updatedAt = now
                    )
                }
            }
            legacyMeta.forEach { (rawKey, meta) ->
                val id = rawKey.trim().lowercase()
                if (id.isNotBlank() && !combined.containsKey(id)) {
                    combined[id] = CategoryEntity(
                        id = id,
                        name = meta.name.ifBlank { id.replaceFirstChar { it.uppercaseChar() } },
                        sortOrder = orderIndexMap[id] ?: fallbackSort++,
                        isGlobal = DEFAULT_CATEGORIES.any { it.equals(meta.name, ignoreCase = true) },
                        isHidden = id in legacyHidden,
                        iconMetaJson = CategoryEntity.encodeMeta(meta),
                        syncStatus = SyncStatus.PENDING_UPLOAD,
                        updatedAt = now
                    )
                }
            }
            legacyHidden.forEach { hiddenId ->
                if (hiddenId.isNotBlank() && !combined.containsKey(hiddenId)) {
                    val defName = DEFAULT_CATEGORIES.firstOrNull { it.equals(hiddenId, ignoreCase = true) }
                        ?: hiddenId.replaceFirstChar { it.uppercaseChar() }
                    combined[hiddenId] = CategoryEntity(
                        id = hiddenId,
                        name = defName,
                        sortOrder = fallbackSort++,
                        isGlobal = true,
                        isHidden = true,
                        iconMetaJson = "",
                        syncStatus = SyncStatus.PENDING_UPLOAD,
                        updatedAt = now
                    )
                }
            }

            if (combined.isNotEmpty()) {
                dao.upsertCategoriesSync(combined.values.toList())
            }
            prefs.edit()
                .putBoolean(KEY_CATEGORIES_MIGRATED_TO_ROOM, true)
                .remove(KEY_GLOBAL_CATEGORIES)
                .remove(KEY_CUSTOM_CATEGORIES)
                .remove(KEY_CATEGORY_ORDER)
                .remove(KEY_CATEGORY_META)
                .remove(KEY_HIDDEN_DEFAULT_CATEGORIES)
                .apply()
        } else if (dao.countCategoriesSync() == 0) {
            val now = System.currentTimeMillis()
            val defaults = DEFAULT_CATEGORIES.mapIndexed { idx, name ->
                CategoryEntity(
                    id = CategoryEntity.normalizeId(name),
                    name = name,
                    sortOrder = idx,
                    isGlobal = true,
                    isHidden = false,
                    iconMetaJson = "",
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = now
                )
            }
            dao.upsertCategoriesSync(defaults)
        }
    }

    private fun readLegacyStringList(prefs: android.content.SharedPreferences, key: String): List<String> {
        val json = prefs.getString(key, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<String>>() {}.type
            gson.fromJson<List<String>>(json, type) ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun getGlobalCategories(context: Context): List<String> {
        ensureCategoriesMigrated(context)
        val globals = categoryDao(context).getAllCategoriesSync()
            .filter { it.isGlobal }
            .mapNotNull { normalizeCategoryLabel(it.name) }
            .distinctBy { it.lowercase() }
        return if (globals.isNotEmpty()) globals else DEFAULT_CATEGORIES
    }

    fun saveGlobalCategories(context: Context, categories: List<String>): List<String> {
        ensureCategoriesMigrated(context)
        val cleaned = mergeGlobalCategories(categories)
        val dao = categoryDao(context)
        val existingById = dao.getAllCategoriesIncludingDeletedSync().associateBy { it.id }
        val now = System.currentTimeMillis()
        val updated = cleaned.mapIndexed { idx, name ->
            val id = CategoryEntity.normalizeId(name)
            val prev = existingById[id]
            CategoryEntity(
                id = id,
                name = name,
                sortOrder = prev?.sortOrder ?: idx,
                isGlobal = true,
                isHidden = prev?.isHidden ?: false,
                iconMetaJson = prev?.iconMetaJson.orEmpty(),
                syncStatus = prev?.syncStatus ?: SyncStatus.SYNCED,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        dao.upsertCategoriesSync(updated)
        return cleaned
    }

    fun mergeGlobalCategories(rawCategories: List<String>): List<String> {
        val deduped = LinkedHashMap<String, String>()
        rawCategories.forEach { raw ->
            val clean = normalizeCategoryLabel(raw) ?: return@forEach
            val key = clean.lowercase()
            if (!deduped.containsKey(key)) deduped[key] = clean
        }
        return if (deduped.isNotEmpty()) deduped.values.toList() else DEFAULT_CATEGORIES
    }

    fun getCustomCategories(context: Context): MutableList<String> {
        ensureCategoriesMigrated(context)
        return categoryDao(context).getAllCategoriesSync()
            .filter { !it.isGlobal && !it.isHidden }
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .toMutableList()
    }

    private fun getHiddenDefaultCategories(context: Context): MutableSet<String> {
        ensureCategoriesMigrated(context)
        return categoryDao(context).getAllCategoriesSync()
            .filter { it.isHidden }
            .map { it.id.lowercase() }
            .toMutableSet()
    }

    private fun saveHiddenDefaultCategories(context: Context, hidden: Set<String>) {
        ensureCategoriesMigrated(context)
        val dao = categoryDao(context)
        val existing = dao.getAllCategoriesIncludingDeletedSync().associateBy { it.id }.toMutableMap()
        val now = System.currentTimeMillis()
        val normalizedHidden = hidden.map { it.trim().lowercase() }.filter { it.isNotBlank() }.toSet()

        val toUpsert = mutableListOf<CategoryEntity>()
        existing.values.forEach { row ->
            val shouldHide = row.id in normalizedHidden
            if (row.isHidden != shouldHide) {
                toUpsert.add(
                    row.copy(
                        isHidden = shouldHide,
                        updatedAt = now,
                        syncStatus = SyncStatus.PENDING_UPLOAD
                    )
                )
            }
        }
        normalizedHidden.forEach { hiddenId ->
            if (!existing.containsKey(hiddenId)) {
                val displayName = DEFAULT_CATEGORIES.firstOrNull { it.equals(hiddenId, ignoreCase = true) }
                    ?: hiddenId.replaceFirstChar { it.uppercaseChar() }
                toUpsert.add(
                    CategoryEntity(
                        id = hiddenId,
                        name = displayName,
                        sortOrder = existing.size + toUpsert.size,
                        isGlobal = true,
                        isHidden = true,
                        iconMetaJson = "",
                        syncStatus = SyncStatus.PENDING_UPLOAD,
                        updatedAt = now
                    )
                )
            }
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertCategoriesSync(toUpsert)
        }
    }

    fun getCategoryOrder(context: Context): MutableList<String> {
        ensureCategoriesMigrated(context)
        return categoryDao(context).getAllCategoriesSync()
            .filter { !it.isHidden }
            .sortedWith(compareBy<CategoryEntity> { it.sortOrder }.thenBy { it.name })
            .map { it.name.trim() }
            .filter { it.isNotBlank() && !it.equals("All", ignoreCase = true) }
            .toMutableList()
    }

    fun getHiddenDefaultCategoriesSnapshot(context: Context): List<String> {
        return getHiddenDefaultCategories(context).toList()
    }

    fun getAllCategoryVisualMetaMap(context: Context): Map<String, CategoryVisualMeta> {
        return getCategoryMetaMap(context).toMap()
    }

    fun saveCategoryOrder(context: Context, orderedCategories: List<String>) {
        ensureCategoriesMigrated(context)
        val deduped = LinkedHashMap<String, String>()
        orderedCategories.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isNotBlank() && !trimmed.equals("All", ignoreCase = true)) {
                val key = trimmed.lowercase()
                if (!deduped.containsKey(key)) deduped[key] = trimmed
            }
        }
        val dao = categoryDao(context)
        val existingById = dao.getAllCategoriesIncludingDeletedSync().associateBy { it.id }
        val now = System.currentTimeMillis()
        val toUpsert = deduped.entries.mapIndexed { idx, (id, name) ->
            val prev = existingById[id]
            CategoryEntity(
                id = id,
                name = prev?.name?.ifBlank { name } ?: name,
                sortOrder = idx,
                isGlobal = prev?.isGlobal ?: DEFAULT_CATEGORIES.any { it.equals(name, ignoreCase = true) },
                isHidden = false,
                iconMetaJson = prev?.iconMetaJson.orEmpty(),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertCategoriesSync(toUpsert)
        }
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    private fun getCategoryMetaMap(context: Context): MutableMap<String, CategoryVisualMeta> {
        ensureCategoriesMigrated(context)
        val map = LinkedHashMap<String, CategoryVisualMeta>()
        categoryDao(context).getAllCategoriesSync().forEach { row ->
            val meta = row.toVisualMetaOrNull()
            if (meta != null) {
                map[row.id] = meta
            }
        }
        return map
    }

    private fun saveCategoryMetaMap(context: Context, map: Map<String, CategoryVisualMeta>) {
        ensureCategoriesMigrated(context)
        val dao = categoryDao(context)
        val existing = dao.getAllCategoriesIncludingDeletedSync().associateBy { it.id }
        val now = System.currentTimeMillis()
        val toUpsert = map.entries.mapIndexed { idx, (rawKey, meta) ->
            val id = rawKey.trim().lowercase()
            val prev = existing[id]
            CategoryEntity(
                id = id,
                name = meta.name.ifBlank { prev?.name ?: id.replaceFirstChar { it.uppercaseChar() } },
                sortOrder = prev?.sortOrder ?: (existing.size + idx),
                isGlobal = prev?.isGlobal ?: DEFAULT_CATEGORIES.any { it.equals(meta.name, ignoreCase = true) },
                isHidden = prev?.isHidden ?: false,
                iconMetaJson = CategoryEntity.encodeMeta(meta),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        if (toUpsert.isNotEmpty()) {
            dao.upsertCategoriesSync(toUpsert)
        }
    }

    fun getCategoryVisualMeta(context: Context, categoryName: String): CategoryVisualMeta {
        val clean = categoryName.trim()
        if (clean.equals("All", ignoreCase = true)) {
            return CategoryAiDesigner.resolveOffline("All")
        }
        ensureCategoriesMigrated(context)
        val saved = categoryDao(context).getCategoryByIdSync(clean.lowercase())?.toVisualMetaOrNull()
        return saved ?: CategoryAiDesigner.resolveOffline(clean)
    }

    fun saveCategoryVisualMeta(context: Context, meta: CategoryVisualMeta) {
        val key = meta.name.trim().lowercase()
        if (key.isBlank() || key == "all") return
        ensureCategoriesMigrated(context)
        val dao = categoryDao(context)
        val existing = dao.getCategoryByIdSync(key)
        val now = System.currentTimeMillis()
        val nextSort = existing?.sortOrder ?: dao.countCategoriesSync()
        dao.upsertCategorySync(
            CategoryEntity(
                id = key,
                name = meta.name.trim(),
                sortOrder = nextSort,
                isGlobal = existing?.isGlobal ?: DEFAULT_CATEGORIES.any { it.equals(meta.name.trim(), ignoreCase = true) },
                isHidden = existing?.isHidden ?: false,
                iconMetaJson = CategoryEntity.encodeMeta(meta),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        )
        FirebaseCloudSyncManager.pushCategoryMetaAsync(meta)
    }

    /**
     * Pure helper for drag-and-drop list reordering (keeps index 0 pinned when [pinFirst] is true).
     */
    fun <T> reorderList(items: List<T>, fromIndex: Int, toIndex: Int, pinFirst: Boolean = false): List<T> {
        val minIdx = if (pinFirst) 1 else 0
        if (fromIndex < minIdx || toIndex < minIdx || fromIndex >= items.size || toIndex >= items.size || fromIndex == toIndex) {
            return items
        }
        val mutable = items.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }

    /**
     * Adds a new category (or updates its AI-designed logo metadata if it already exists),
     * persists its visual metadata, and places it in the user's ordered category list.
     * Returns the canonical saved category name.
     */
    fun addOrUpdateCategory(
        context: Context,
        meta: CategoryVisualMeta,
        insertAtTop: Boolean = false
    ): Pair<String, Boolean> {
        ensureCategoriesMigrated(context)
        val normalized = normalizeCategoryLabel(meta.name) ?: CategoryAiDesigner.formatDisplayName(meta.name)
        val hidden = getHiddenDefaultCategories(context)
        if (hidden.remove(normalized.lowercase())) {
            saveHiddenDefaultCategories(context, hidden)
        }

        val allExisting = getAllCategories(context)
        val existingMatch = findExistingCategory(allExisting, normalized)
        val finalName = existingMatch ?: normalized
        val finalMeta = meta.copy(name = finalName)
        saveCategoryVisualMeta(context, finalMeta)

        val isNew = existingMatch == null
        if (isNew) {
            val currentOrder = getAllCategories(context).toMutableList()
            currentOrder.removeAll { it.equals(finalName, ignoreCase = true) }
            if (insertAtTop) {
                currentOrder.add(0, finalName)
            } else {
                currentOrder.add(finalName)
            }
            saveCategoryOrder(context, currentOrder)
        }
        return finalName to isNew
    }

    /**
     * Renames an existing category (built-in or custom), updates its AI-matched logo metadata,
     * preserves its exact position in the user's category order, and migrates all recipes
     * belonging to [oldName] into the renamed category.
     */
    fun renameCategory(
        context: Context,
        oldName: String,
        newMeta: CategoryVisualMeta
    ): String {
        ensureCategoriesMigrated(context)
        val cleanOld = oldName.trim()
        val newName = normalizeCategoryLabel(newMeta.name) ?: CategoryAiDesigner.formatDisplayName(newMeta.name)
        if (cleanOld.isBlank() || cleanOld.equals("All", ignoreCase = true)) return newName

        val currentOrder = getAllCategories(context).toMutableList()
        val oldIndex = currentOrder.indexOfFirst { it.equals(cleanOld, ignoreCase = true) }
        val sameName = cleanOld.equals(newName, ignoreCase = true)

        if (!sameName) {
            val now = System.currentTimeMillis()
            val dao = categoryDao(context)
            val oldId = CategoryEntity.normalizeId(cleanOld)
            val isDefaultOld = DEFAULT_CATEGORIES.any { it.equals(cleanOld, ignoreCase = true) }

            if (isDefaultOld) {
                val hidden = getHiddenDefaultCategories(context)
                hidden.add(oldId)
                hidden.remove(newName.lowercase())
                saveHiddenDefaultCategories(context, hidden)
            } else {
                dao.softDeleteCategorySync(oldId, now, now, SyncStatus.PENDING_DELETE)
            }

            currentOrder.removeAll { it.equals(newName, ignoreCase = true) && !it.equals(cleanOld, ignoreCase = true) }
            val replaceIdx = currentOrder.indexOfFirst { it.equals(cleanOld, ignoreCase = true) }
            if (replaceIdx >= 0) {
                currentOrder[replaceIdx] = newName
            } else if (oldIndex >= 0 && oldIndex <= currentOrder.size) {
                currentOrder.add(oldIndex, newName)
            } else {
                currentOrder.add(newName)
            }

            val finalMeta = newMeta.copy(name = newName)
            saveCategoryVisualMeta(context, finalMeta)
            saveCategoryOrder(context, currentOrder)

            // Migrate all recipes from old category to new category
            val recipes = getAllRecipes(context)
            var recipesChanged = false
            val migrated = recipes.map { recipe ->
                if (recipe.category.equals(cleanOld, ignoreCase = true)) {
                    recipesChanged = true
                    recipe.copy(category = newName)
                } else {
                    recipe
                }
            }
            if (recipesChanged) {
                saveAllRecipes(context, migrated)
            }

            FirebaseCloudSyncManager.deleteCategoryMetaAsync(cleanOld)
            FirebaseCloudSyncManager.pushCategoryMetaAsync(finalMeta)
            FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
        } else {
            saveCategoryVisualMeta(context, newMeta.copy(name = newName))
        }
        return newName
    }

    /**
     * Deletes a category and safely reassigns any recipes inside it to [fallbackCategory]
     * (or the first remaining category) so no recipes are ever lost.
     */
    fun deleteCategory(
        context: Context,
        categoryName: String,
        fallbackCategory: String? = null
    ): Boolean {
        ensureCategoriesMigrated(context)
        val clean = categoryName.trim()
        if (clean.isBlank() || clean.equals("All", ignoreCase = true)) return false

        val remaining = getAllCategories(context).filterNot { it.equals(clean, ignoreCase = true) }
        if (remaining.isEmpty()) return false // Never delete the very last category

        val targetFallback = fallbackCategory
            ?.takeIf { fb -> remaining.any { it.equals(fb, ignoreCase = true) } }
            ?: remaining.first()

        val now = System.currentTimeMillis()
        val id = CategoryEntity.normalizeId(clean)
        if (DEFAULT_CATEGORIES.any { it.equals(clean, ignoreCase = true) }) {
            val hidden = getHiddenDefaultCategories(context)
            hidden.add(id)
            saveHiddenDefaultCategories(context, hidden)
        } else {
            categoryDao(context).softDeleteCategorySync(id, now, now, SyncStatus.PENDING_DELETE)
        }

        saveCategoryOrder(context, remaining)
        FirebaseCloudSyncManager.deleteCategoryMetaAsync(clean)
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)

        // Reassign any recipes in the deleted category
        val recipes = getAllRecipes(context)
        var changed = false
        val updated = recipes.map { recipe ->
            if (recipe.category.equals(clean, ignoreCase = true)) {
                changed = true
                recipe.copy(category = targetFallback)
            } else {
                recipe
            }
        }
        if (changed) {
            saveAllRecipes(context, updated)
        }
        return true
    }

    /**
     * Restores the default built-in categories and clears custom sort ordering (keeps user recipes intact).
     */
    fun resetCategoriesToDefault(context: Context) {
        ensureCategoriesMigrated(context)
        val dao = categoryDao(context)
        val now = System.currentTimeMillis()
        val existing = dao.getAllCategoriesIncludingDeletedSync().associateBy { it.id }
        val restored = DEFAULT_CATEGORIES.mapIndexed { idx, name ->
            val id = CategoryEntity.normalizeId(name)
            val prev = existing[id]
            CategoryEntity(
                id = id,
                name = name,
                sortOrder = idx,
                isGlobal = true,
                isHidden = false,
                iconMetaJson = prev?.iconMetaJson.orEmpty(),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        dao.upsertCategoriesSync(restored)
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    /**
     * Checks whether [rawCategory] already exists in [existingCategories] using case-insensitive
     * and singular/plural normalization (e.g., "Dumpling" matches "Dumplings") so duplicate
     * categories are never created.
     */
    fun findExistingCategory(
        existingCategories: List<String>,
        rawCategory: String
    ): String? {
        val normalized = normalizeCategoryLabel(rawCategory) ?: return null
        val direct = existingCategories.firstOrNull { it.equals(normalized, ignoreCase = true) }
        if (direct != null) return direct

        val targetStem = singularizeCategoryKey(normalized)
        return existingCategories.firstOrNull { singularizeCategoryKey(it) == targetStem }
    }

    private fun singularizeCategoryKey(label: String): String {
        val lower = label.trim().lowercase()
        return when {
            lower.endsWith("ies") && lower.length > 4 -> lower.dropLast(3) + "y"
            lower.endsWith("es") && lower.length > 4 &&
                (lower.endsWith("ches") || lower.endsWith("shes") || lower.endsWith("xes")) ->
                lower.dropLast(2)
            lower.endsWith("s") && lower.length > 3 && !lower.endsWith("ss") ->
                lower.dropLast(1)
            else -> lower
        }
    }

    /**
     * Checks all existing built-in and custom categories first, and ONLY creates/registers a new
     * category if it does not already exist. Returns `true` if a brand-new category was created.
     */
    fun ensureCategoryRegistered(context: Context, rawCategory: String): Boolean {
        ensureCategoriesMigrated(context)
        val normalized = normalizeCategoryLabel(rawCategory) ?: return false
        val allExisting = getAllCategories(context)
        if (findExistingCategory(allExisting, normalized) != null) {
            return false
        }
        val hidden = getHiddenDefaultCategories(context)
        if (hidden.remove(normalized.lowercase())) {
            saveHiddenDefaultCategories(context, hidden)
        }
        // Auto-generate and store matching logo metadata immediately in Room SQLite
        saveCategoryVisualMeta(context, CategoryAiDesigner.resolveOffline(normalized))
        val savedOrder = getCategoryOrder(context)
        if (savedOrder.isNotEmpty() && savedOrder.none { it.equals(normalized, ignoreCase = true) }) {
            savedOrder.add(normalized)
            saveCategoryOrder(context, savedOrder)
        }
        return true
    }

    /**
     * Checks whether a dish matching [dishTitle] (and optional [desiredCountry]) is already saved
     * in the user's menu, returning that saved [Recipe] (with its existing category) if found.
     */
    fun findMatchingSavedRecipe(
        context: Context,
        dishTitle: String,
        desiredCountry: String? = null
    ): Recipe? {
        return findMatchingSavedRecipe(
            recipes = getAllRecipes(context),
            dishTitle = dishTitle,
            desiredCountry = desiredCountry
        )
    }

    fun findMatchingSavedRecipe(
        recipes: List<Recipe>,
        dishTitle: String,
        desiredCountry: String? = null
    ): Recipe? {
        val cleanTarget = normalizeDishNameForMatch(dishTitle)
        if (cleanTarget.length < 3) return null
        val targetTokens = cleanTarget.split(" ").filter { it.length >= 3 }.toSet()
        val savedOnly = recipes.filter { it.isSaved }
        if (savedOnly.isEmpty()) return null

        val countryFilter = desiredCountry?.trim().orEmpty()
        val enforceCountry = countryFilter.isNotBlank() && !countryFilter.equals("All", ignoreCase = true)

        var bestMatch: Recipe? = null
        var bestScore = 0.0

        for (recipe in savedOnly) {
            if (enforceCountry && !ExploreApiRepository.countryMatches(recipe.country, countryFilter)) {
                continue
            }
            val candidateTitle = normalizeDishNameForMatch(recipe.title)
            if (candidateTitle == cleanTarget) {
                return recipe
            }
            val candidateTokens = candidateTitle.split(" ").filter { it.length >= 3 }.toSet()
            if (targetTokens.isEmpty() || candidateTokens.isEmpty()) continue
            val overlap = targetTokens.intersect(candidateTokens).size
            val minSize = minOf(targetTokens.size, candidateTokens.size)
            val maxSize = maxOf(targetTokens.size, candidateTokens.size)
            val ratio = overlap.toDouble() / maxSize.toDouble()
            if (overlap >= 2 && (ratio >= 0.72 || (overlap == minSize && maxSize <= minSize + 1))) {
                if (ratio > bestScore) {
                    bestScore = ratio
                    bestMatch = recipe
                }
            }
        }
        return bestMatch
    }

    private fun normalizeDishNameForMatch(title: String): String {
        val stopWords = setOf("the", "and", "with", "style", "homemade", "classic", "traditional", "recipe", "easy", "quick")
        return title.lowercase()
            .replace(Regex("[^a-z0-9 ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in stopWords }
            .joinToString(" ")
    }

    /**
     * Returns all visible built-in and custom categories in the user's rearranged order.
     */
    fun getAllCategories(context: Context): List<String> {
        val hidden = getHiddenDefaultCategories(context)
        val available = LinkedHashMap<String, String>()
        getGlobalCategories(context).forEach { cat ->
            if (cat.lowercase() !in hidden) {
                available[cat.lowercase()] = cat
            }
        }
        getCustomCategories(context).forEach { cat ->
            val key = cat.lowercase()
            if (!available.containsKey(key)) available[key] = cat
        }
        getAllRecipesRaw(context).forEach { recipe ->
            val clean = normalizeCategoryLabel(recipe.category) ?: return@forEach
            val key = clean.lowercase()
            if (key !in hidden && !available.containsKey(key)) available[key] = clean
        }

        val savedOrder = getCategoryOrder(context)
        if (savedOrder.isEmpty()) {
            return available.values.toList()
        }

        val ordered = LinkedHashMap<String, String>()
        savedOrder.forEach { name ->
            val key = name.lowercase()
            val resolved = available[key]
            if (resolved != null) {
                ordered[key] = resolved
            }
        }
        available.forEach { (key, value) ->
            if (!ordered.containsKey(key)) ordered[key] = value
        }
        return ordered.values.toList()
    }

    fun normalizeCategoryLabel(rawCategory: String): String? {
        val cleaned = rawCategory
            .replace(Regex("[^A-Za-z0-9 &\\-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.length !in 2..28) return null
        val lower = cleaned.lowercase()
        val blocked = setOf(
            "all", "other", "misc", "miscellaneous", "unknown", "none", "n/a",
            "food", "dish", "meal", "recipe", "general", "title", "category"
        )
        if (lower in blocked) return null
        val builtIn = DEFAULT_CATEGORIES.firstOrNull { it.equals(cleaned, ignoreCase = true) }
        if (builtIn != null) return builtIn
        val upperSpecials = setOf("bbq")
        return cleaned.split(" ").joinToString(" ") { word ->
            val w = word.lowercase()
            if (w in upperSpecials) w.uppercase() else w.replaceFirstChar { ch -> ch.uppercaseChar() }
        }
    }

    fun getCategoryIconRes(category: String): Int {
        val meta = CategoryAiDesigner.resolveOffline(category)
        return CategoryAiDesigner.drawableForIconKey(meta.iconKey)
    }

    private fun recipeDao(context: Context): RecipeDao {
        return AppDatabase.getInstance(context).recipeDao()
    }

    /**
     * One-time automatic migration from legacy SharedPreferences JSON (`saved_recipes_json`)
     * into the Week 10 Jetpack Room SQLite `recipes` table, plus initial starter seeding.
     */
    @Synchronized
    private fun ensureRecipesMigratedAndSeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val dao = recipeDao(context)
        if (!prefs.getBoolean(KEY_RECIPES_MIGRATED_TO_ROOM, false)) {
            val legacyJson = prefs.getString(KEY_RECIPES, null)
            val legacyList: List<Recipe> = if (!legacyJson.isNullOrBlank()) {
                try {
                    val type = object : TypeToken<List<Recipe>>() {}.type
                    gson.fromJson<List<Recipe>>(legacyJson, type) ?: emptyList()
                } catch (_: Throwable) {
                    emptyList()
                }
            } else {
                emptyList()
            }
            if (legacyList.isNotEmpty()) {
                val sanitized = legacyList.mapIndexed { idx, r ->
                    sanitizeLegacyRecipeFields(r).toEntity(displayOrder = idx.toLong())
                }
                dao.replaceAllRecipesSync(sanitized)
            } else if (dao.countRecipesSync() == 0) {
                val defaults = getDefaultRecipes()
                dao.replaceAllRecipesSync(defaults.mapIndexed { idx, r -> r.toEntity(displayOrder = idx.toLong()) })
            }
            prefs.edit()
                .putBoolean(KEY_RECIPES_MIGRATED_TO_ROOM, true)
                .remove(KEY_RECIPES)
                .apply()
        } else if (dao.countRecipesSync() == 0) {
            val defaults = getDefaultRecipes()
            dao.replaceAllRecipesSync(defaults.mapIndexed { idx, r -> r.toEntity(displayOrder = idx.toLong()) })
        }
    }

    private fun sanitizeLegacyRecipeFields(recipe: Recipe): Recipe {
        val safeAuthorUid = (recipe.authorUid as String?).orEmpty()
        val safeAuthorRole = (recipe.authorRole as String?).orEmpty()
        val safeAuthorAvatar = (recipe.authorAvatarBase64 as String?).orEmpty()
        val safePhotoBase64 = (recipe.photoBase64 as String?).orEmpty()
        val safeLibrarySource = (recipe.librarySource as String?).orEmpty()
        val safeCountry = (recipe.country as String?).takeUnless { it.isNullOrBlank() } ?: "🌍 International"
        return recipe.copy(
            country = safeCountry,
            authorUid = safeAuthorUid,
            authorRole = safeAuthorRole,
            authorAvatarBase64 = safeAuthorAvatar,
            photoBase64 = safePhotoBase64,
            librarySource = safeLibrarySource
        )
    }

    private fun normalizeLoadedRecipe(recipe: Recipe, customCatsLower: Set<String>): Recipe {
        val country = when (recipe.id) {
            "default_1" -> "🇳🇴 Norway"
            "default_2" -> "🇮🇹 Italy"
            "default_3" -> "🇺🇸 USA"
            "default_4" -> "🇯🇵 Japan"
            "default_5" -> "🇬🇷 Greece"
            "default_6" -> "🇺🇸 USA"
            "default_7" -> "🇮🇹 Italy"
            "default_8" -> "🇺🇸 USA"
            "default_9" -> "🇮🇹 Italy"
            else -> if (recipe.country.isNullOrBlank()) "🌍 International" else recipe.country
        }
        val rWithCountry = sanitizeLegacyRecipeFields(recipe).copy(country = country)
        val rWithCategory = if (
            rWithCountry.id.startsWith("mealdb_") &&
            rWithCountry.category !in SmartCategoryClassifier.supportedCategories &&
            rWithCountry.category.lowercase() !in customCatsLower
        ) {
            val mapped = ExploreApiRepository.resolveAppCategory(
                title = rWithCountry.title,
                rawCategory = rWithCountry.category,
                area = rWithCountry.chefName
            )
            rWithCountry.copy(category = mapped)
        } else {
            rWithCountry
        }
        return when (rWithCategory.id) {
            "default_1" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_salmon) else rWithCategory
            "default_2" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pasta) else rWithCategory
            "default_3" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_berry) else rWithCategory
            "default_4" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_chicken) else rWithCategory
            "default_5" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_salad) else rWithCategory
            "default_6" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pancakes) else rWithCategory
            "default_7" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_pizza) else rWithCategory
            "default_8" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_burger) else rWithCategory
            "default_9" -> if (rWithCategory.imageUri == null) rWithCategory.copy(drawableResId = R.drawable.photo_coffee) else rWithCategory
            else -> rWithCategory
        }
    }

    private fun getAllRecipesRaw(context: Context): List<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        return recipeDao(context).getAllRecipesSync().map { it.toRecipe() }
    }

    fun getAllRecipes(context: Context): MutableList<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        val dao = recipeDao(context)
        val loadedEntities = dao.getAllRecipesSync()
        val loaded = loadedEntities.map { it.toRecipe() }.toMutableList()
        val allKnownIds = dao.getAllRecipesIncludingDeletedSync().map { it.id }.toSet()
        var nextOrder = (loadedEntities.maxOfOrNull { it.displayOrder } ?: -1L) + 1L
        val missingDefaults = mutableListOf<RecipeEntity>()
        getDefaultRecipes().forEach { def ->
            if (!allKnownIds.contains(def.id)) {
                loaded.add(def)
                missingDefaults.add(def.toEntity(displayOrder = nextOrder++, syncStatus = SyncStatus.SYNCED))
            }
        }
        if (missingDefaults.isNotEmpty()) {
            dao.upsertRecipesSync(missingDefaults)
        }
        val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
        return loaded.map { normalizeLoadedRecipe(it, customCats) }.toMutableList()
    }

    /**
     * Returns non-default recipes created or saved locally (used to detect Guest Mode menus
     * before signing into a cloud account so they can be merged instead of lost).
     */
    fun getNonDefaultLocalRecipes(context: Context): List<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        return recipeDao(context).getAllRecipesSync()
            .filter { !it.id.startsWith("default_") }
            .map { it.toRecipe() }
    }

    /**
     * Direct Room SQLite search across title, ingredients, category, and country.
     */
    fun searchRecipesLocal(context: Context, query: String): List<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        val clean = query.trim()
        val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
        val results = if (clean.isBlank()) {
            recipeDao(context).getAllRecipesSync()
        } else {
            recipeDao(context).searchRecipesSync(clean)
        }
        return results.map { normalizeLoadedRecipe(it.toRecipe(), customCats) }
    }

    /**
     * Direct Room SQLite query for saved/bookmarked recipes.
     */
    fun getSavedRecipesLocal(context: Context): List<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
        return recipeDao(context).getSavedRecipesSync()
            .map { normalizeLoadedRecipe(it.toRecipe(), customCats) }
    }

    /**
     * Direct Room SQLite query for recipes matching a specific category.
     */
    fun getRecipesByCategoryLocal(context: Context, category: String): List<Recipe> {
        ensureRecipesMigratedAndSeeded(context)
        val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
        return recipeDao(context).getRecipesByCategorySync(category.trim())
            .map { normalizeLoadedRecipe(it.toRecipe(), customCats) }
    }

    fun saveAllRecipes(context: Context, recipes: List<Recipe>) {
        val dao = recipeDao(context)
        val now = System.currentTimeMillis()
        val preservedDeleted = dao.getDeletedRecipesSync()
        val activeEntities = recipes.mapIndexed { index, recipe ->
            sanitizeLegacyRecipeFields(recipe).toEntity(
                displayOrder = index.toLong(),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        val activeIds = activeEntities.map { it.id }.toSet()
        val combined = activeEntities + preservedDeleted.filter { it.id !in activeIds }
        dao.replaceAllRecipesSync(combined)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_RECIPES_MIGRATED_TO_ROOM, true)
            .remove(KEY_RECIPES)
            .apply()
        FirebaseCloudSyncManager.pushRecipesBatchAsync(recipes)
    }

    fun addOrUpdateRecipe(context: Context, recipe: Recipe) {
        ensureCategoryRegistered(context, recipe.category)
        ensureRecipesMigratedAndSeeded(context)
        val dao = recipeDao(context)
        val existing = dao.getRecipeByIdIncludingDeletedSync(recipe.id)
        val order = existing?.displayOrder ?: ((dao.getMinDisplayOrderSync() ?: 0L) - 1L)
        val now = System.currentTimeMillis()
        dao.upsertRecipeSync(
            sanitizeLegacyRecipeFields(recipe).toEntity(
                displayOrder = order,
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        )
        FirebaseCloudSyncManager.pushRecipeAsync(recipe)
    }

    /**
     * Soft-deletes a recipe into local Trash (`isDeleted = true`, retained for 30 days)
     * and marks it `PENDING_UPLOAD` for cloud sync.
     */
    fun deleteRecipe(context: Context, recipeId: String): Boolean {
        ensureRecipesMigratedAndSeeded(context)
        val now = System.currentTimeMillis()
        val updatedRows = recipeDao(context).softDeleteRecipeSync(
            id = recipeId,
            deletedAt = now,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        if (updatedRows > 0) {
            FirebaseCloudSyncManager.deleteRecipeAsync(recipeId)
            return true
        }
        return false
    }

    /**
     * Restores a soft-deleted recipe from Recently Deleted (Trash) back to the active menu.
     */
    fun restoreRecipe(context: Context, recipeId: String): Boolean {
        ensureRecipesMigratedAndSeeded(context)
        val dao = recipeDao(context)
        val now = System.currentTimeMillis()
        val restoredRows = dao.restoreRecipeSync(
            id = recipeId,
            updatedAt = now,
            syncStatus = SyncStatus.PENDING_UPLOAD
        )
        if (restoredRows > 0) {
            dao.getRecipeByIdSync(recipeId)?.toRecipe()?.let { restored ->
                FirebaseCloudSyncManager.pushRecipeAsync(restored)
            }
            return true
        }
        return false
    }

    /**
     * Permanently removes a recipe from Room SQLite Trash and requests cloud deletion.
     */
    fun permanentlyDeleteRecipe(context: Context, recipeId: String): Boolean {
        ensureRecipesMigratedAndSeeded(context)
        val deletedRows = recipeDao(context).deleteRecipeByIdSync(recipeId)
        if (deletedRows > 0) {
            FirebaseCloudSyncManager.deleteRecipeAsync(recipeId)
            return true
        }
        return false
    }

    /**
     * Lists soft-deleted recipes currently in Trash, ordered newest deletion first.
     */
    fun getDeletedRecipes(context: Context): List<RecipeEntity> {
        ensureRecipesMigratedAndSeeded(context)
        return recipeDao(context).getDeletedRecipesSync()
    }

    /**
     * Permanently purges soft-deleted recipes older than [retentionDays] (default 30 days).
     */
    fun purgeExpiredTrash(
        context: Context,
        nowMillis: Long = System.currentTimeMillis(),
        retentionDays: Int = TRASH_RETENTION_DAYS
    ): Int {
        ensureRecipesMigratedAndSeeded(context)
        val cutoff = nowMillis - retentionDays.toLong() * 24L * 60L * 60L * 1000L
        return recipeDao(context).purgeExpiredDeletedRecipesSync(cutoff)
    }

    fun addRecipes(context: Context, newRecipes: List<Recipe>) {
        if (newRecipes.isEmpty()) return
        val list = getAllRecipes(context)
        list.removeAll { !it.id.startsWith("default_") && it.title.startsWith("Cookbook Dish (Page ") }
        val touched = mutableListOf<Recipe>()
        for (recipe in newRecipes.reversed()) {
            val index = list.indexOfFirst {
                it.id == recipe.id ||
                    (!it.id.startsWith("default_") && it.title.equals(recipe.title, ignoreCase = true))
            }
            if (index != -1) {
                val existing = list[index]
                val merged = recipe.copy(
                    id = existing.id,
                    isSaved = existing.isSaved || recipe.isSaved
                )
                list[index] = merged
                touched.add(merged)
            } else {
                list.add(0, recipe)
                touched.add(recipe)
            }
        }
        val now = System.currentTimeMillis()
        val dao = recipeDao(context)
        val preservedDeleted = dao.getDeletedRecipesSync()
        val entities = list.mapIndexed { idx, r ->
            sanitizeLegacyRecipeFields(r).toEntity(
                displayOrder = idx.toLong(),
                syncStatus = SyncStatus.PENDING_UPLOAD,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        val activeIds = entities.map { it.id }.toSet()
        dao.replaceAllRecipesSync(entities + preservedDeleted.filter { it.id !in activeIds })
        FirebaseCloudSyncManager.pushRecipesBatchAsync(touched)
    }

    fun toggleFavorite(context: Context, recipeId: String): Boolean {
        ensureRecipesMigratedAndSeeded(context)
        val dao = recipeDao(context)
        val existing = dao.getRecipeByIdSync(recipeId) ?: return false
        val nextSaved = !existing.isSaved
        val now = System.currentTimeMillis()
        dao.setSavedStatusWithSync(recipeId, nextSaved, now, SyncStatus.PENDING_UPLOAD)
        val updated = existing.toRecipe().copy(isSaved = nextSaved)
        FirebaseCloudSyncManager.pushRecipeAsync(updated)
        return nextSaved
    }

    fun getRecipeById(context: Context, recipeId: String?): Recipe? {
        if (recipeId.isNullOrBlank()) return null
        ensureRecipesMigratedAndSeeded(context)
        val entity = recipeDao(context).getRecipeByIdSync(recipeId) ?: return null
        val customCats = getCustomCategories(context).map { it.lowercase() }.toSet()
        return normalizeLoadedRecipe(entity.toRecipe(), customCats)
    }

    fun getCookedCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_COOKED_COUNT, 48)
    }

    fun incrementCookedCount(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val next = getCookedCount(context) + 1
        prefs.edit().putInt(KEY_COOKED_COUNT, next).apply()
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
        return next
    }

    fun saveUserSession(context: Context, name: String, email: String) {
        saveUserSessionLocalOnly(context, name, email)
        FirebaseCloudSyncManager.pushProfileAndPrefsAsync(context)
    }

    fun saveUserSessionLocalOnly(context: Context, name: String, email: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_USER_NAME, name)
            .putString(KEY_USER_EMAIL, email)
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .apply()
    }

    /**
     * Replaces local Room SQLite recipe & category tables with strictly the signed-in user's cloud data.
     */
    fun applyCloudSnapshot(
        context: Context,
        userName: String,
        userEmail: String,
        cookedCount: Int,
        recipes: List<Recipe>,
        customCategories: List<String>,
        categoryOrder: List<String>,
        categoryMetaMap: Map<String, CategoryVisualMeta>,
        hiddenDefaultCategories: Set<String>
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val finalRecipes = if (recipes.isNotEmpty()) recipes else getDefaultRecipes()
        val entities = finalRecipes.mapIndexed { idx, r ->
            sanitizeLegacyRecipeFields(r).toEntity(
                displayOrder = idx.toLong(),
                syncStatus = SyncStatus.SYNCED,
                updatedAt = now,
                isDeleted = false,
                deletedAt = null
            )
        }
        recipeDao(context).replaceAllRecipesSync(entities)

        // Rebuild Room `categories` table from cloud snapshot
        val orderIdx = categoryOrder.withIndex().associate { it.value.lowercase() to it.index }
        val hiddenLower = hiddenDefaultCategories.map { it.lowercase() }.toSet()
        val catMap = LinkedHashMap<String, CategoryEntity>()
        var nextSort = categoryOrder.size
        DEFAULT_CATEGORIES.forEach { defName ->
            val id = CategoryEntity.normalizeId(defName)
            catMap[id] = CategoryEntity(
                id = id,
                name = defName,
                sortOrder = orderIdx[id] ?: nextSort++,
                isGlobal = true,
                isHidden = id in hiddenLower,
                iconMetaJson = CategoryEntity.encodeMeta(categoryMetaMap[id]),
                syncStatus = SyncStatus.SYNCED,
                updatedAt = now
            )
        }
        customCategories.forEach { catName ->
            val id = CategoryEntity.normalizeId(catName)
            if (id.isNotBlank() && !catMap.containsKey(id)) {
                catMap[id] = CategoryEntity(
                    id = id,
                    name = catName,
                    sortOrder = orderIdx[id] ?: nextSort++,
                    isGlobal = false,
                    isHidden = id in hiddenLower,
                    iconMetaJson = CategoryEntity.encodeMeta(categoryMetaMap[id]),
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = now
                )
            }
        }
        categoryMetaMap.forEach { (rawId, meta) ->
            val id = rawId.trim().lowercase()
            if (id.isNotBlank() && !catMap.containsKey(id)) {
                catMap[id] = CategoryEntity(
                    id = id,
                    name = meta.name.ifBlank { id.replaceFirstChar { it.uppercaseChar() } },
                    sortOrder = orderIdx[id] ?: nextSort++,
                    isGlobal = DEFAULT_CATEGORIES.any { it.equals(meta.name, ignoreCase = true) },
                    isHidden = id in hiddenLower,
                    iconMetaJson = CategoryEntity.encodeMeta(meta),
                    syncStatus = SyncStatus.SYNCED,
                    updatedAt = now
                )
            }
        }
        categoryDao(context).replaceAllCategoriesSync(catMap.values.toList())

        prefs.edit()
            .putString(KEY_USER_NAME, userName)
            .putString(KEY_USER_EMAIL, userEmail)
            .putBoolean(KEY_IS_LOGGED_IN, true)
            .putInt(KEY_COOKED_COUNT, cookedCount)
            .putBoolean(KEY_RECIPES_MIGRATED_TO_ROOM, true)
            .putBoolean(KEY_CATEGORIES_MIGRATED_TO_ROOM, true)
            .remove(KEY_RECIPES)
            .remove(KEY_CUSTOM_CATEGORIES)
            .remove(KEY_CATEGORY_ORDER)
            .remove(KEY_CATEGORY_META)
            .remove(KEY_HIDDEN_DEFAULT_CATEGORIES)
            .apply()
    }

    /**
     * Clears all user-specific local Room SQLite recipes, categories, and session data back to clean
     * Guest Chef defaults so another user never sees the previous user's data.
     */
    fun resetAllUserDataForLogout(context: Context) {
        recipeDao(context).deleteAllRecipesSync()
        categoryDao(context).deleteAllCategoriesSync()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .putBoolean(KEY_RECIPES_MIGRATED_TO_ROOM, true)
            .putBoolean(KEY_CATEGORIES_MIGRATED_TO_ROOM, true)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .remove(KEY_RECIPES)
            .remove(KEY_GLOBAL_CATEGORIES)
            .remove(KEY_CUSTOM_CATEGORIES)
            .remove(KEY_CATEGORY_ORDER)
            .remove(KEY_CATEGORY_META)
            .remove(KEY_HIDDEN_DEFAULT_CATEGORIES)
            .remove(KEY_COOKED_COUNT)
            .apply()
    }

    fun getUserName(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
            return "Guest Chef"
        }
        return prefs.getString(KEY_USER_NAME, "Guest Chef")?.takeIf { it.isNotBlank() } ?: "Guest Chef"
    }

    fun getUserEmail(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_IS_LOGGED_IN, false)) {
            return "Log in or sign up to sync recipes"
        }
        return prefs.getString(KEY_USER_EMAIL, "")?.takeIf { it.isNotBlank() }
            ?: "Log in or sign up to sync recipes"
    }

    fun isLoggedIn(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_IS_LOGGED_IN, false)
    }

    fun logout(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(KEY_IS_LOGGED_IN, false)
            .remove(KEY_USER_NAME)
            .remove(KEY_USER_EMAIL)
            .apply()
    }

    fun getFallbackDrawable(category: String): Int {
        return when (category.lowercase()) {
            "dessert" -> R.drawable.photo_berry
            "healthy" -> R.drawable.photo_salad
            "breakfast" -> R.drawable.photo_pancakes
            "pizza" -> R.drawable.photo_pizza
            "burger" -> R.drawable.photo_burger
            "coffee", "drinks", "drink", "beverage", "tea", "smoothie", "juice", "shake", "mocktail", "cocktail", "cocoa" -> R.drawable.photo_coffee
            "asian", "dumplings", "dim sum", "chinese", "japanese", "korean", "thai", "indian", "noodles" ->
                R.drawable.photo_chicken
            "western", "pasta", "italian" -> R.drawable.photo_pasta
            else -> R.drawable.photo_salmon
        }
    }

    /**
     * Picks the closest local food photo drawable based on the dish title first, then category,
     * so offline fallback images still make visual sense (e.g. never showing a salad for dumplings).
     */
    fun getFallbackDrawableForRecipe(title: String, category: String): Int {
        val t = title.lowercase()
        return when {
            listOf("burger", "sandwich", "panini", "slider", "big mac", "filet-o-fish").any { t.contains(it) } ->
                R.drawable.photo_burger
            listOf("pizza", "calzone", "margherita", "flatbread").any { t.contains(it) } ->
                R.drawable.photo_pizza
            listOf("coffee", "espresso", "latte", "cappuccino", "matcha", "mocha", "chai", "tea", "lemonade", "juice", "shake", "milkshake", "mocktail", "cocktail", "cocoa", "boba", "drink").any { t.contains(it) } ->
                R.drawable.photo_coffee
            listOf("pancake", "waffle", "omelette", "omelet", "french toast", "breakfast", "egg").any { t.contains(it) } ->
                R.drawable.photo_pancakes
            listOf("cake", "brownie", "cookie", "tart", "pudding", "ice cream", "tiramisu", "smoothie", "berry", "pie").any { t.contains(it) } &&
                listOf("fish cake", "rice cake", "fish pie", "meat pie", "pot pie").none { t.contains(it) } ->
                R.drawable.photo_berry
            listOf("pasta", "spaghetti", "penne", "fettuccine", "linguine", "lasagna", "macaroni", "alfredo").any { t.contains(it) } ->
                R.drawable.photo_pasta
            listOf("salmon", "fish", "cod", "tuna", "trout", "shrimp", "prawn", "seafood").any { t.contains(it) } ->
                R.drawable.photo_salmon
            listOf("salad", "quinoa", "avocado bowl", "buddha bowl", "greens").any { t.contains(it) } ->
                R.drawable.photo_salad
            listOf("chicken", "dumpling", "gyoza", "wonton", "bao", "dim sum", "ramen", "noodle", "curry", "fried rice", "teriyaki", "stir-fry", "stir fry", "beef", "pork", "tofu").any { t.contains(it) } ->
                R.drawable.photo_chicken
            else -> getFallbackDrawable(category)
        }
    }

    private fun getDefaultRecipes(): MutableList<Recipe> = mutableListOf(
        Recipe(
            id = "default_1",
            title = "Pan-Seared Salmon with Garlic Butter Vegetables & Rice",
            category = "Western",
            country = "🇳🇴 Norway",
            prepTime = "25-30 min",
            calories = "520 kcal",
            rating = "4.8",
            chefName = "Dianne Russell",
            description = "Crispy skin Atlantic salmon seared in herb garlic butter served alongside roasted seasonal vegetables and steamed jasmine rice.",
            ingredients = listOf("2 Salmon fillets", "2 tbsp Garlic butter", "1 cup Jasmine rice", "1 cup Mixed vegetables", "Salt & black pepper"),
            steps = listOf("Season salmon with salt and pepper.", "Sear skin-side down for 5 minutes until crispy.", "Baste with garlic butter and serve with rice."),
            drawableResId = R.drawable.photo_salmon,
            isSaved = true
        ),
        Recipe(
            id = "default_2",
            title = "Creamy Tomato Pasta",
            category = "Western",
            country = "🇮🇹 Italy",
            prepTime = "20 min",
            calories = "460 kcal",
            rating = "4.6",
            chefName = "Dianne Russell",
            description = "Al dente penne tossed in a rich roasted tomato, basil, and parmesan cream sauce.",
            ingredients = listOf("250g Penne pasta", "1 cup Crushed tomatoes", "1/2 cup Heavy cream", "3 cloves Garlic", "Fresh basil & Parmesan"),
            steps = listOf("Boil pasta until al dente.", "Simmer garlic, crushed tomatoes, and cream.", "Toss pasta in sauce and top with parmesan."),
            drawableResId = R.drawable.photo_pasta,
            isSaved = false
        ),
        Recipe(
            id = "default_3",
            title = "Berry Crunch Smoothie Bowl",
            category = "Dessert",
            country = "🇺🇸 USA",
            prepTime = "10 min",
            calories = "310 kcal",
            rating = "4.9",
            chefName = "Dianne Russell",
            description = "Thick blended mixed-berry smoothie base topped with toasted granola, chia seeds, and fresh strawberries.",
            ingredients = listOf("1 cup Frozen mixed berries", "1 Frozen banana", "1/2 cup Greek yogurt", "1/4 cup Granola", "1 tbsp Chia seeds"),
            steps = listOf("Blend berries, banana, and yogurt until smooth.", "Pour into a chilled bowl and top with granola and chia seeds."),
            drawableResId = R.drawable.photo_berry,
            isSaved = true
        ),
        Recipe(
            id = "default_4",
            title = "Teriyaki Chicken Rice Bowl",
            category = "Asian",
            country = "🇯🇵 Japan",
            prepTime = "25 min",
            calories = "480 kcal",
            rating = "4.8",
            chefName = "Kenji Sato",
            description = "Tender grilled chicken glazed in sweet savory teriyaki sauce with steamed broccoli and warm jasmine rice.",
            ingredients = listOf("300g Chicken thighs", "3 tbsp Teriyaki glaze", "1 cup Jasmine rice", "1 cup Steamed broccoli", "1 tsp Toasted sesame seeds"),
            steps = listOf("Sear chicken thighs on skillet until golden.", "Add teriyaki sauce and simmer until sticky and glossy.", "Serve over warm rice and garnish with sesame."),
            drawableResId = R.drawable.photo_chicken,
            isSaved = false
        ),
        Recipe(
            id = "default_5",
            title = "Mediterranean Avocado Power Salad",
            category = "Healthy",
            country = "🇬🇷 Greece",
            prepTime = "15 min",
            calories = "340 kcal",
            rating = "4.7",
            chefName = "Elena Costa",
            description = "Crisp greens tossed with sliced ripe avocado, cherry tomatoes, cucumbers, feta, and a zesty lemon herb dressing.",
            ingredients = listOf("2 cups Mixed salad greens", "1 Ripe avocado", "1/2 cup Cherry tomatoes", "1/4 cup Crumbled feta", "2 tbsp Lemon vinaigrette"),
            steps = listOf("Chop avocado, cherry tomatoes, and cucumbers.", "Toss salad greens with lemon herb dressing.", "Top with avocado slices and crumbled feta."),
            drawableResId = R.drawable.photo_salad,
            isSaved = false
        ),
        Recipe(
            id = "default_6",
            title = "Fluffy Buttermilk Pancakes with Maple Glaze",
            category = "Breakfast",
            country = "🇺🇸 USA",
            prepTime = "20 min",
            calories = "410 kcal",
            rating = "4.9",
            chefName = "Marcus Cole",
            description = "Golden fluffy stacked buttermilk pancakes served with melted whipped butter and warm pure maple syrup.",
            ingredients = listOf("1 1/2 cups Flour", "1 cup Buttermilk", "1 Egg", "2 tbsp Melted butter", "Pure maple syrup"),
            steps = listOf("Whisk dry ingredients with buttermilk and egg into smooth batter.", "Pour onto hot griddle until bubbles form, then flip.", "Stack high and drizzle with warm butter and maple syrup."),
            drawableResId = R.drawable.photo_pancakes,
            isSaved = false
        ),
        Recipe(
            id = "default_7",
            title = "Artisan Margherita Sourdough Pizza",
            category = "Pizza",
            country = "🇮🇹 Italy",
            prepTime = "25 min",
            calories = "560 kcal",
            rating = "4.7",
            chefName = "Marco Bellini",
            description = "Crispy sourdough crust topped with San Marzano tomato sauce, fresh buffalo mozzarella, and aromatic basil leaves.",
            ingredients = listOf("1 Sourdough pizza crust", "1/2 cup San Marzano sauce", "150g Fresh mozzarella", "Fresh basil leaves", "1 tbsp Extra virgin olive oil"),
            steps = listOf("Spread seasoned tomato sauce evenly over dough.", "Tear fresh mozzarella balls over top.", "Bake at 250°C until crust is blistered and cheese is melted."),
            drawableResId = R.drawable.photo_pizza,
            isSaved = false
        ),
        Recipe(
            id = "default_8",
            title = "Classic Angus Cheeseburger",
            category = "Burger",
            country = "🇺🇸 USA",
            prepTime = "18 min",
            calories = "590 kcal",
            rating = "4.8",
            chefName = "Jack Ryan",
            description = "Juicy Angus beef patty with melted cheddar, crisp lettuce, tomato, and secret burger relish on a toasted brioche bun.",
            ingredients = listOf("1 Angus beef patty (180g)", "1 Brioche bun", "1 slice Aged cheddar", "Crisp lettuce & tomato", "2 tbsp House burger relish"),
            steps = listOf("Sear seasoned beef patty on cast iron for 3-4 minutes per side.", "Melt cheddar cheese directly over hot patty.", "Assemble in toasted brioche bun with relish, lettuce, and tomato."),
            drawableResId = R.drawable.photo_burger,
            isSaved = false
        ),
        Recipe(
            id = "default_9",
            title = "Caramel Macchiato & Espresso Blend",
            category = "Coffee",
            country = "🇮🇹 Italy",
            prepTime = "5 min",
            calories = "180 kcal",
            rating = "4.9",
            chefName = "Dianne Russell",
            description = "Freshly pulled rich espresso poured through velvety steamed milk foam, finished with a buttery caramel drizzle.",
            ingredients = listOf("2 shots Espresso", "3/4 cup Steamed milk", "1 tbsp Vanilla syrup", "1 tbsp Caramel drizzle"),
            steps = listOf("Add vanilla syrup to bottom of serving glass.", "Steam milk until velvety microfoam forms and pour into glass.", "Gently pour espresso through foam and lattice with caramel drizzle."),
            drawableResId = R.drawable.photo_coffee,
            isSaved = false
        )
    )
}
