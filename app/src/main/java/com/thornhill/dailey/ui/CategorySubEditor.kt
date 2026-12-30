package com.thornhill.dailey.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.thornhill.dailey.data.*
import java.util.UUID

@Composable
fun CategoryEditorDialogV2(
    existing: CategoryItem?,
    initialType: String,
    initialParentId: String?,
    allCategories: List<CategoryItem>,
    onDismiss: () -> Unit,
    onSave: (CategoryItem) -> Unit,
    onDelete: ((CategoryItem) -> Unit)? = null
) {
    val context = LocalContext.current
    val catType = existing?.type ?: initialType
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var parentId by remember { mutableStateOf(existing?.parentId ?: initialParentId) }
    var parentMenuOpen by remember { mutableStateOf(false) }

    val parentOptions = remember(allCategories, catType, existing) {
        allCategories.filter { !it.isDeleted && it.type == catType && it.parentId == null && it.id != existing?.id }
    }
    val initialSubs = remember(existing, allCategories) {
        if (existing == null) emptyList()
        else allCategories.filter { !it.isDeleted && it.parentId == existing.id }
    }
    val subItems = remember(existing) { mutableStateListOf<CategoryItem>().apply { addAll(initialSubs) } }
    val deletedSubs = remember(existing) { mutableStateListOf<CategoryItem>() }
    var subInput by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    val targetId = remember(existing) { existing?.id ?: UUID.randomUUID().toString() }

    fun addSubItem() {
        val clean = subInput.trim()
        if (clean.isEmpty()) return
        if (subItems.none { it.name.equals(clean, ignoreCase = true) }) {
            subItems.add(
                CategoryItem(
                    id = UUID.randomUUID().toString(),
                    slug = "custom-$catType-${UUID.randomUUID().toString().take(8)}",
                    parentId = targetId,
                    type = catType,
                    name = clean,
                    sortOrder = (subItems.maxOfOrNull { it.sortOrder } ?: 0) + 1,
                    updatedAt = nowIso(),
                    isDirty = true
                )
            )
        }
        subInput = ""
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add Category" else "Edit Category", fontWeight = FontWeight.Bold)
                if (existing != null && onDelete != null) {
                    IconButton(onClick = { onDelete(existing) }) {
                        Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errMsg = null },
                    label = { Text("Category Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box(Modifier.fillMaxWidth()) {
                    val parentLabel = parentOptions.firstOrNull { it.id == parentId }?.name ?: "Top-level (Main category)"
                    OutlinedButton(onClick = { parentMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Parent: $parentLabel", modifier = Modifier.weight(1f))
                        Icon(Icons.Default.KeyboardArrowDown, null)
                    }
                    DropdownMenu(expanded = parentMenuOpen, onDismissRequest = { parentMenuOpen = false }) {
                        DropdownMenuItem(text = { Text("Top-level (Main category)") }, onClick = { parentId = null; parentMenuOpen = false })
                        parentOptions.forEach { p ->
                            DropdownMenuItem(text = { Text(p.name) }, onClick = { parentId = p.id; parentMenuOpen = false })
                        }
                    }
                }
                if (parentId == null) {
                    HorizontalDivider()
                    Text("Subcategories (optional)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedTextField(
                            value = subInput,
                            onValueChange = { subInput = it },
                            placeholder = { Text("e.g. Chitty, Gold, FD") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { addSubItem() }),
                            modifier = Modifier.weight(1f)
                        )
                        FilledTonalIconButton(onClick = { addSubItem() }) { Icon(Icons.Default.Add, "Add subcategory") }
                    }
                    if (subItems.isEmpty()) {
                        Text("Type a subcategory and tap + to add multiple.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        subItems.forEach { sub ->
                            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(sub.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                    IconButton(onClick = {
                                        subItems.remove(sub)
                                        if (initialSubs.any { it.id == sub.id }) deletedSubs.add(sub)
                                    }, modifier = Modifier.size(32.dp)) {
                                        Icon(Icons.Default.Close, "Remove", Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (errMsg != null) Text(errMsg!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
            }
        },
        confirmButton = {
            Button(onClick = {
                val cleanName = name.trim()
                if (cleanName.isEmpty()) { errMsg = "Enter a category name"; return@Button }
                if (parentId == null) addSubItem()
                val parentCat = CategoryItem(
                    id = targetId,
                    slug = existing?.slug ?: "custom-$catType-${UUID.randomUUID().toString().take(8)}",
                    parentId = parentId,
                    type = catType,
                    name = cleanName,
                    iconKey = existing?.iconKey ?: "tag",
                    sortOrder = existing?.sortOrder ?: ((allCategories.maxOfOrNull { it.sortOrder } ?: 0) + 1),
                    isDeleted = false,
                    updatedAt = nowIso(),
                    isDirty = true
                )
                if (parentId == null && (subItems.isNotEmpty() || deletedSubs.isNotEmpty())) {
                    val db = DaileyDb(context)
                    db.upsertCategory(parentCat, markDirty = true)
                    deletedSubs.forEach { d -> db.upsertCategory(d.copy(isDeleted = true, updatedAt = nowIso(), isDirty = true), markDirty = true) }
                    subItems.forEach { s -> db.upsertCategory(s.copy(parentId = targetId, type = catType, isDirty = true), markDirty = true) }
                }
                onSave(parentCat)
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
